"""Authoritative room manager, WebSocket hub, reconnection, and DB persistence."""

from __future__ import annotations

import asyncio
import json
import logging
import secrets
import time
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from typing import Any

from fastapi import WebSocket
from sqlalchemy import delete, select

from app.config import get_settings
from app.db import get_session_factory
from app.ludo_engine import COLOR_ORDER, LudoEngine, PlayerColor, RuleError
from app.models import GameRoom, GuestUser, MatchRecord, MatchResult, RoomMember
from app.rate_limit import SlidingWindowRateLimiter
from app.redis_store import RedisCoordinator
from app.schemas import ALLOWED_EMOJIS, PRESET_MESSAGES, MessageType

logger = logging.getLogger(__name__)

ROOM_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

OPPOSITE_COLOR: dict[PlayerColor, PlayerColor] = {
    PlayerColor.RED: PlayerColor.YELLOW,
    PlayerColor.YELLOW: PlayerColor.RED,
    PlayerColor.GREEN: PlayerColor.BLUE,
    PlayerColor.BLUE: PlayerColor.GREEN,
}


def generate_room_code() -> str:
    return "".join(secrets.choice(ROOM_CODE_ALPHABET) for _ in range(6))


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _ts_ms() -> int:
    return int(time.time() * 1000)


@dataclass
class ConnectedMember:
    player_id: str
    nickname: str
    avatar_id: int
    color: PlayerColor
    is_ready: bool = False
    is_connected: bool = False
    disconnected_at: float | None = None
    last_pong: float = field(default_factory=time.monotonic)
    rematch_requested: bool = False

    def to_dict(self, host_player_id: str) -> dict[str, Any]:
        return {
            "player_id": self.player_id,
            "nickname": self.nickname,
            "avatar_id": self.avatar_id,
            "color": self.color.value,
            "is_host": self.player_id == host_player_id,
            "is_ready": self.is_ready,
            "is_connected": self.is_connected,
            "rematch_requested": self.rematch_requested,
        }


@dataclass
class ChatEntry:
    message_id: str
    player_id: str
    nickname: str
    color: str
    text: str
    is_preset: bool
    timestamp_ms: int

    def to_dict(self) -> dict[str, Any]:
        return {
            "message_id": self.message_id,
            "player_id": self.player_id,
            "nickname": self.nickname,
            "color": self.color,
            "text": self.text,
            "is_preset": self.is_preset,
            "timestamp_ms": self.timestamp_ms,
        }


@dataclass
class RoomSession:
    code: str
    host_player_id: str
    max_players: int = 4
    forfeit_on_three_sixes: bool = True
    status: str = "LOBBY"  # LOBBY | PLAYING | FINISHED
    members: dict[str, ConnectedMember] = field(default_factory=dict)
    connections: dict[str, WebSocket] = field(default_factory=dict)
    engine: LudoEngine | None = None
    chat_history: list[ChatEntry] = field(default_factory=list)
    seen_request_ids: dict[str, float] = field(default_factory=dict)
    match_started_at: datetime | None = None
    created_at: datetime = field(default_factory=utcnow)
    updated_at: datetime = field(default_factory=utcnow)
    match_persisted: bool = False
    lock: asyncio.Lock = field(default_factory=asyncio.Lock)

    def available_colors(self) -> list[PlayerColor]:
        taken = {m.color for m in self.members.values()}
        return [c for c in COLOR_ORDER if c not in taken]

    def pick_color(self, preferred: str | None) -> PlayerColor:
        avail = self.available_colors()
        if not avail:
            raise RuleError("Room is full.")
        if preferred and preferred.upper() != "RANDOM":
            try:
                pref_enum = PlayerColor(preferred.upper())
                if pref_enum in avail:
                    return pref_enum
            except ValueError:
                pass
        # For 2-player rooms, place the second player on the exact opposite corner for fair play.
        if self.max_players == 2 and len(self.members) == 1:
            first_color = next(iter(self.members.values())).color
            opposite = OPPOSITE_COLOR.get(first_color)
            if opposite is not None and opposite in avail:
                return opposite
        # Otherwise pick a random available color (avoids collisions when two players tap the same color).
        return secrets.choice(avail)

    def record_request_id(self, request_id: str | None) -> bool:
        """Return True if request_id is new (or absent); False if duplicate."""
        if not request_id:
            return True
        now = time.monotonic()
        # Prune older than 5 minutes
        if len(self.seen_request_ids) > 256:
            cutoff = now - 300
            self.seen_request_ids = {k: v for k, v in self.seen_request_ids.items() if v >= cutoff}
        if request_id in self.seen_request_ids:
            return False
        self.seen_request_ids[request_id] = now
        return True

    def room_snapshot(self, base_url: str) -> dict[str, Any]:
        ordered_members = sorted(
            self.members.values(), key=lambda m: COLOR_ORDER.index(m.color)
        )
        clean_base = base_url.rstrip("/")
        return {
            "room_code": self.code,
            "status": self.status,
            "host_player_id": self.host_player_id,
            "max_players": self.max_players,
            "forfeit_on_three_sixes": self.forfeit_on_three_sixes,
            "invite_url": f"{clean_base}/join/{self.code}",
            "qr_url": f"{clean_base}/api/rooms/{self.code}/qr",
            "available_colors": [c.value for c in self.available_colors()],
            "players": [m.to_dict(self.host_player_id) for m in ordered_members],
            "chat_history": [c.to_dict() for c in self.chat_history[-30:]],
            "server_time_ms": _ts_ms(),
        }


class RoomManager:
    """Manages all active rooms, WebSocket connections, and database sync."""

    def __init__(self, redis_coordinator: RedisCoordinator | None = None) -> None:
        self.instance_id = f"srv_{secrets.token_hex(4)}"
        self.rooms: dict[str, RoomSession] = {}
        self.rate_limiter = SlidingWindowRateLimiter()
        self.redis = redis_coordinator or RedisCoordinator("")
        self._cleanup_task: asyncio.Task | None = None
        self._dice_roller_override = None  # Used only in tests

    def start_background_tasks(self) -> None:
        if self._cleanup_task is None or self._cleanup_task.done():
            self._cleanup_task = asyncio.create_task(self._cleanup_loop())

    async def stop_background_tasks(self) -> None:
        if self._cleanup_task is not None:
            self._cleanup_task.cancel()
            try:
                await self._cleanup_task
            except asyncio.CancelledError:
                pass
            self._cleanup_task = None

    async def _cleanup_loop(self) -> None:
        while True:
            try:
                await asyncio.sleep(60)
                await self.cleanup_expired_rooms()
            except asyncio.CancelledError:
                raise
            except Exception as exc:
                logger.exception("Room cleanup error: %s", exc)

    async def cleanup_expired_rooms(self) -> int:
        settings = get_settings()
        now = utcnow()
        to_remove: list[str] = []
        for code, room in list(self.rooms.items()):
            ttl_min = (
                settings.finished_room_ttl_minutes
                if room.status == "FINISHED"
                else settings.room_ttl_minutes
            )
            if not room.connections and (now - room.updated_at) > timedelta(minutes=ttl_min):
                to_remove.append(code)
        for code in to_remove:
            self.rooms.pop(code, None)
            await self.redis.delete_room_owner(code)

        # Clean DB expired rows
        try:
            factory = get_session_factory()
            async with factory() as session:
                await session.execute(delete(GameRoom).where(GameRoom.expires_at < now))
                await session.commit()
        except Exception:
            pass
        return len(to_remove)

    async def create_room(
        self,
        *,
        player_id: str,
        nickname: str,
        avatar_id: int,
        preferred_color: str | None = "RED",
        max_players: int = 4,
        forfeit_on_three_sixes: bool = True,
    ) -> RoomSession:
        settings = get_settings()
        if len(self.rooms) >= settings.max_rooms:
            raise RuleError("Server room capacity reached. Please try again later.")

        for _ in range(25):
            code = generate_room_code()
            if code not in self.rooms:
                break
        else:
            raise RuleError("Could not allocate a unique room code.")

        room = RoomSession(
            code=code,
            host_player_id=player_id,
            max_players=max(2, min(4, max_players)),
            forfeit_on_three_sixes=forfeit_on_three_sixes,
        )
        chosen_color = room.pick_color(preferred_color)
        room.members[player_id] = ConnectedMember(
            player_id=player_id,
            nickname=nickname,
            avatar_id=avatar_id,
            color=chosen_color,
            is_ready=True,  # Host is implicitly ready
        )
        self.rooms[code] = room
        await self.redis.set_room_owner(code, self.instance_id)
        await self._persist_room(room)
        return room

    async def get_room(self, room_code: str) -> RoomSession | None:
        code = room_code.strip().upper()
        room = self.rooms.get(code)
        if room is not None:
            return room
        # Try hydrating from DB (e.g. after server restart)
        return await self._restore_room_from_db(code)

    async def join_room(
        self,
        room_code: str,
        *,
        player_id: str,
        nickname: str,
        avatar_id: int,
        preferred_color: str | None = None,
    ) -> RoomSession:
        room = await self.get_room(room_code)
        if room is None:
            raise RuleError(f"Room '{room_code.upper()}' not found or expired.")

        async with room.lock:
            existing = room.members.get(player_id)
            if existing is not None:
                # Re-joining existing member (e.g., reconnect)
                existing.nickname = nickname
                existing.avatar_id = avatar_id
                room.updated_at = utcnow()
                await self._persist_room(room)
                return room

            if room.status != "LOBBY":
                raise RuleError("This match has already started.")
            if len(room.members) >= room.max_players:
                raise RuleError("This room is already full.")

            chosen = room.pick_color(preferred_color)
            room.members[player_id] = ConnectedMember(
                player_id=player_id,
                nickname=nickname,
                avatar_id=avatar_id,
                color=chosen,
                is_ready=False,
            )
            room.updated_at = utcnow()
            await self._persist_room(room)
            return room

    async def _send(self, ws: WebSocket, msg_type: MessageType, payload: dict[str, Any]) -> bool:
        try:
            await ws.send_json({"type": msg_type.value, "payload": payload})
            return True
        except Exception:
            return False

    async def _broadcast(
        self,
        room: RoomSession,
        msg_type: MessageType,
        payload: dict[str, Any],
        *,
        exclude_player_id: str | None = None,
    ) -> None:
        dead: list[str] = []
        for pid, ws in list(room.connections.items()):
            if exclude_player_id and pid == exclude_player_id:
                continue
            ok = await self._send(ws, msg_type, payload)
            if not ok:
                dead.append(pid)
        for pid in dead:
            room.connections.pop(pid, None)
            if pid in room.members:
                room.members[pid].is_connected = False
                room.members[pid].disconnected_at = time.monotonic()

    async def broadcast_room_state(self, room: RoomSession) -> None:
        base_url = get_settings().public_base_url
        await self._broadcast(room, MessageType.ROOM_STATE, room.room_snapshot(base_url))

    async def broadcast_game_state(self, room: RoomSession) -> None:
        if room.engine is None:
            return
        snap = room.engine.snapshot()
        snap["room_code"] = room.code
        snap["server_time_ms"] = _ts_ms()
        await self._broadcast(room, MessageType.GAME_STATE, snap)

    async def connect_ws(
        self,
        room: RoomSession,
        ws: WebSocket,
        player_id: str,
        nickname: str,
        avatar_id: int,
    ) -> None:
        await ws.accept()
        async with room.lock:
            member = room.members.get(player_id)
            if member is None:
                if room.status != "LOBBY" or len(room.members) >= room.max_players:
                    await self._send(
                        ws,
                        MessageType.ERROR,
                        {"code": "NOT_MEMBER", "message": "Cannot join this room."},
                    )
                    await ws.close(code=4403)
                    return
                member = ConnectedMember(
                    player_id=player_id,
                    nickname=nickname,
                    avatar_id=avatar_id,
                    color=room.pick_color(None),
                    is_ready=(player_id == room.host_player_id),
                )
                room.members[player_id] = member
            was_disconnected = member.disconnected_at is not None
            member.nickname = nickname
            member.avatar_id = avatar_id
            member.is_connected = True
            member.disconnected_at = None
            member.last_pong = time.monotonic()

            # Replace any stale socket for the same player
            old_ws = room.connections.get(player_id)
            room.connections[player_id] = ws
            room.updated_at = utcnow()
            await self._persist_room(room)

        if old_ws is not None and old_ws is not ws:
            try:
                await old_ws.close(code=4001)
            except Exception:
                pass

        settings = get_settings()
        await self._send(
            ws,
            MessageType.WELCOME,
            {
                "player_id": player_id,
                "room_code": room.code,
                "reconnected": was_disconnected,
                "preset_messages": PRESET_MESSAGES,
                "allowed_emojis": ALLOWED_EMOJIS,
                "heartbeat_interval_seconds": settings.ws_heartbeat_interval_seconds,
            },
        )
        await self.broadcast_room_state(room)
        if room.engine is not None:
            snap = room.engine.snapshot()
            snap["room_code"] = room.code
            snap["server_time_ms"] = _ts_ms()
            await self._send(ws, MessageType.GAME_STATE, snap)
        if was_disconnected:
            await self._broadcast(
                room,
                MessageType.PLAYER_RECONNECTED,
                {"player_id": player_id, "nickname": member.nickname, "color": member.color.value},
                exclude_player_id=player_id,
            )

    async def disconnect_ws(self, room: RoomSession, player_id: str, ws: WebSocket) -> None:
        async with room.lock:
            # Only act if this is the active socket for the player
            if room.connections.get(player_id) is not ws:
                return
            room.connections.pop(player_id, None)
            member = room.members.get(player_id)
            if member is None:
                return
            member.is_connected = False
            member.disconnected_at = time.monotonic()
            room.updated_at = utcnow()
            info = {
                "player_id": player_id,
                "nickname": member.nickname,
                "color": member.color.value,
                "grace_seconds": get_settings().reconnect_grace_seconds,
            }
        await self._broadcast(room, MessageType.PLAYER_DISCONNECTED, info)
        await self.broadcast_room_state(room)

    async def handle_message(
        self,
        room: RoomSession,
        ws: WebSocket,
        player_id: str,
        msg_type: MessageType,
        payload: dict[str, Any],
        request_id: str | None = None,
    ) -> None:
        settings = get_settings()

        if msg_type == MessageType.PING:
            if player_id in room.members:
                room.members[player_id].last_pong = time.monotonic()
            await self._send(ws, MessageType.PONG, {"server_time_ms": _ts_ms()})
            return

        # Rate-limit mutating actions (chat has its own bucket).
        if msg_type in (MessageType.CHAT_MESSAGE, MessageType.EMOJI_REACTION):
            if not self.rate_limiter.allow(
                f"chat:{room.code}:{player_id}", settings.chat_rate_limit_per_10s, 10.0
            ):
                await self._send(
                    ws,
                    MessageType.ERROR,
                    {"code": "RATE_LIMITED", "message": "Slow down! Too many messages."},
                )
                return
        else:
            if not self.rate_limiter.allow(
                f"act:{room.code}:{player_id}", settings.action_rate_limit_per_2s, 2.0
            ):
                await self._send(
                    ws,
                    MessageType.ERROR,
                    {"code": "RATE_LIMITED", "message": "Too many actions, please wait."},
                )
                return

        if msg_type == MessageType.CHAT_MESSAGE:
            await self._handle_chat(room, ws, player_id, payload)
            return
        if msg_type == MessageType.EMOJI_REACTION:
            await self._handle_emoji(room, ws, player_id, payload)
            return

        async with room.lock:
            if not room.record_request_id(request_id):
                return  # Duplicate request safely ignored

            member = room.members.get(player_id)
            if member is None:
                await self._send(
                    ws,
                    MessageType.ERROR,
                    {"code": "NOT_IN_ROOM", "message": "You are not a member of this room."},
                )
                return

            try:
                if msg_type == MessageType.SELECT_COLOR:
                    if room.status != "LOBBY":
                        raise RuleError("Cannot change color after game starts.")
                    color_str = str(payload.get("color", "")).upper()
                    chosen = PlayerColor(color_str)
                    if chosen != member.color and any(m.color == chosen for m in room.members.values()):
                        raise RuleError(f"{chosen.value} is already taken.")
                    # In 2-player mode, keep both players strictly diagonally opposite for fairness.
                    if room.max_players == 2 and len(room.members) == 2:
                        other = next(m for m in room.members.values() if m.player_id != player_id)
                        required_opposite = OPPOSITE_COLOR.get(other.color)
                        if required_opposite is not None and chosen != required_opposite:
                            raise RuleError(
                                f"In 2-player mode you must use the diagonal corner ({required_opposite.value})."
                            )
                    member.color = chosen
                    room.updated_at = utcnow()
                    await self._persist_room(room)
                    await self.broadcast_room_state(room)

                elif msg_type == MessageType.PLAYER_READY:
                    if room.status != "LOBBY":
                        raise RuleError("Game is already in progress.")
                    member.is_ready = bool(payload.get("is_ready", not member.is_ready))
                    room.updated_at = utcnow()
                    await self._persist_room(room)
                    await self.broadcast_room_state(room)

                elif msg_type == MessageType.LEAVE_ROOM:
                    await self._remove_member_locked(room, player_id)
                    await self.broadcast_room_state(room)

                elif msg_type == MessageType.START_GAME:
                    if room.status != "LOBBY":
                        raise RuleError("Game already started.")
                    if player_id != room.host_player_id:
                        raise RuleError("Only the room host can start the game.")
                    if len(room.members) < 2:
                        raise RuleError("At least 2 players are required to start.")
                    self._start_engine_locked(room)
                    await self._persist_room(room)
                    await self.broadcast_room_state(room)
                    await self.broadcast_game_state(room)

                elif msg_type == MessageType.ROLL_DICE:
                    if room.status != "PLAYING" or room.engine is None:
                        raise RuleError("Game is not currently active.")
                    room.engine.roll_dice(player_id)
                    room.updated_at = utcnow()
                    await self._persist_room(room)
                    await self.broadcast_game_state(room)
                    # If only ONE token is legally movable, auto-move it after a short pause
                    # so all players clearly see the rolled dice number first.
                    if (
                        room.engine.phase.value == "WAITING_FOR_MOVE"
                        and len(room.engine.legal_token_ids) == 1
                    ):
                        only_token_id = room.engine.legal_token_ids[0]
                        expected_seq = room.engine.move_sequence
                        asyncio.create_task(
                            self._auto_move_single_token(room, player_id, only_token_id, expected_seq)
                        )

                elif msg_type == MessageType.MOVE_TOKEN:
                    if room.status != "PLAYING" or room.engine is None:
                        raise RuleError("Game is not currently active.")
                    if "token_id" not in payload:
                        raise RuleError("token_id is required.")
                    token_id = int(payload["token_id"])
                    room.engine.move_token(player_id, token_id)
                    room.updated_at = utcnow()

                    if room.engine.is_game_over:
                        room.status = "FINISHED"
                        if not room.match_persisted:
                            room.match_persisted = True
                            await self._persist_match_result(room)
                        await self._persist_room(room)
                        await self.broadcast_game_state(room)
                        await self.broadcast_room_state(room)
                        await self._broadcast(
                            room,
                            MessageType.GAME_FINISHED,
                            self._build_game_finished_payload(room),
                        )
                    else:
                        await self._persist_room(room)
                        await self.broadcast_game_state(room)

                elif msg_type == MessageType.REMATCH_REQUEST:
                    if room.status != "FINISHED":
                        raise RuleError("Rematch is only available after the match ends.")
                    member.rematch_requested = True
                    # Start rematch immediately when all connected players (>=2) agree,
                    # OR when the host requests and at least 2 players have requested.
                    connected = [m for m in room.members.values() if m.is_connected]
                    requested = [m for m in room.members.values() if m.rematch_requested]
                    all_connected_ready = len(connected) >= 2 and all(m.rematch_requested for m in connected)
                    if all_connected_ready and len(requested) >= 2:
                        for m in room.members.values():
                            m.rematch_requested = False
                        self._start_engine_locked(room)
                        await self._persist_room(room)
                        await self.broadcast_room_state(room)
                        await self.broadcast_game_state(room)
                    else:
                        await self.broadcast_room_state(room)

                elif msg_type == MessageType.RESTART_GAME:
                    if player_id != room.host_player_id:
                        raise RuleError("Only the room host can restart the match.")
                    if room.status not in ("PLAYING", "FINISHED"):
                        raise RuleError("No active or finished match to restart.")
                    if len(room.members) < 2:
                        raise RuleError("At least 2 players are required to start.")
                    for m in room.members.values():
                        m.rematch_requested = False
                    self._start_engine_locked(room)
                    await self._persist_room(room)
                    await self.broadcast_room_state(room)
                    await self.broadcast_game_state(room)

                else:
                    await self._send(
                        ws,
                        MessageType.ERROR,
                        {"code": "UNSUPPORTED_MESSAGE", "message": f"Unsupported action: {msg_type.value}"},
                    )
            except (RuleError, ValueError) as exc:
                await self._send(
                    ws,
                    MessageType.ERROR,
                    {"code": "RULE_ERROR", "message": str(exc)},
                )

    async def _auto_move_single_token(
        self, room: RoomSession, player_id: str, token_id: int, expected_seq: int
    ) -> None:
        await asyncio.sleep(0.55)
        async with room.lock:
            if room.status != "PLAYING" or room.engine is None:
                return
            # Safe guard: skip if player already moved manually, restarted, or turn changed.
            if room.engine.move_sequence != expected_seq:
                return
            if room.engine.phase.value != "WAITING_FOR_MOVE":
                return
            if room.engine.current_player.player_id != player_id:
                return
            if room.engine.legal_token_ids != [token_id]:
                return
            try:
                room.engine.move_token(player_id, token_id)
                room.updated_at = utcnow()
                if room.engine.is_game_over:
                    room.status = "FINISHED"
                    if not room.match_persisted:
                        room.match_persisted = True
                        await self._persist_match_result(room)
                    await self._persist_room(room)
                    await self.broadcast_game_state(room)
                    await self.broadcast_room_state(room)
                    await self._broadcast(
                        room,
                        MessageType.GAME_FINISHED,
                        self._build_game_finished_payload(room),
                    )
                else:
                    await self._persist_room(room)
                    await self.broadcast_game_state(room)
            except (RuleError, ValueError):
                pass

    def _start_engine_locked(self, room: RoomSession) -> None:
        player_pairs = [(m.player_id, m.color) for m in room.members.values()]
        room.engine = LudoEngine(
            player_pairs,
            forfeit_on_three_sixes=room.forfeit_on_three_sixes,
            dice_roller=self._dice_roller_override,
        )
        room.status = "PLAYING"
        room.match_started_at = utcnow()
        room.match_persisted = False
        room.updated_at = utcnow()

    async def _remove_member_locked(self, room: RoomSession, player_id: str) -> None:
        ws = room.connections.pop(player_id, None)
        if ws is not None:
            try:
                await ws.close(code=1000)
            except Exception:
                pass
        if room.status == "LOBBY":
            room.members.pop(player_id, None)
            if not room.members:
                self.rooms.pop(room.code, None)
                await self.redis.delete_room_owner(room.code)
                return
            if room.host_player_id == player_id:
                new_host = next(iter(room.members.values()))
                room.host_player_id = new_host.player_id
                new_host.is_ready = True
        else:
            member = room.members.get(player_id)
            if member is not None:
                member.is_connected = False
                member.disconnected_at = time.monotonic()
        room.updated_at = utcnow()
        await self._persist_room(room)

    async def _handle_chat(
        self, room: RoomSession, ws: WebSocket, player_id: str, payload: dict[str, Any]
    ) -> None:
        member = room.members.get(player_id)
        if member is None:
            return
        raw_text = str(payload.get("text", "")).strip()
        max_len = get_settings().max_chat_length
        if not raw_text:
            return
        if len(raw_text) > max_len:
            await self._send(
                ws,
                MessageType.ERROR,
                {"code": "MESSAGE_TOO_LONG", "message": f"Chat messages must be <= {max_len} characters."},
            )
            return
        entry = ChatEntry(
            message_id=uuid.uuid4().hex[:12],
            player_id=player_id,
            nickname=member.nickname,
            color=member.color.value,
            text=raw_text,
            is_preset=(raw_text in PRESET_MESSAGES),
            timestamp_ms=_ts_ms(),
        )
        room.chat_history.append(entry)
        if len(room.chat_history) > 100:
            room.chat_history = room.chat_history[-100:]
        await self._broadcast(room, MessageType.CHAT_MESSAGE, entry.to_dict())

    async def _handle_emoji(
        self, room: RoomSession, ws: WebSocket, player_id: str, payload: dict[str, Any]
    ) -> None:
        member = room.members.get(player_id)
        if member is None:
            return
        emoji = str(payload.get("emoji", "")).strip()
        if emoji not in ALLOWED_EMOJIS:
            await self._send(
                ws,
                MessageType.ERROR,
                {"code": "INVALID_EMOJI", "message": "Unsupported emoji reaction."},
            )
            return
        await self._broadcast(
            room,
            MessageType.EMOJI_REACTION,
            {
                "player_id": player_id,
                "nickname": member.nickname,
                "color": member.color.value,
                "emoji": emoji,
                "timestamp_ms": _ts_ms(),
            },
        )

    def _build_game_finished_payload(self, room: RoomSession) -> dict[str, Any]:
        assert room.engine is not None
        results = []
        for rank_idx, pid in enumerate(room.engine.rankings, start=1):
            p_state = room.engine.get_player(pid)
            member = room.members.get(pid)
            results.append(
                {
                    "rank": rank_idx,
                    "player_id": pid,
                    "nickname": member.nickname if member else pid,
                    "avatar_id": member.avatar_id if member else 0,
                    "color": p_state.color.value,
                    "captures_made": p_state.captures_made,
                    "sixes_rolled": p_state.sixes_rolled,
                    "finished_tokens": p_state.finished_count,
                }
            )
        return {
            "room_code": room.code,
            "winner_id": room.engine.winner_id,
            "turns_count": room.engine.turn_number,
            "results": results,
            "timestamp_ms": _ts_ms(),
        }

    async def _persist_room(self, room: RoomSession) -> None:
        settings = get_settings()
        ttl = (
            settings.finished_room_ttl_minutes
            if room.status == "FINISHED"
            else settings.room_ttl_minutes
        )
        expires_at = utcnow() + timedelta(minutes=ttl)
        state_json = json.dumps(room.engine.snapshot()) if room.engine is not None else None
        try:
            factory = get_session_factory()
            async with factory() as session:
                db_room = await session.get(GameRoom, room.code)
                if db_room is None:
                    db_room = GameRoom(
                        code=room.code,
                        host_player_id=room.host_player_id,
                        status=room.status,
                        max_players=room.max_players,
                        forfeit_on_three_sixes=1 if room.forfeit_on_three_sixes else 0,
                        state_json=state_json,
                        expires_at=expires_at,
                    )
                    session.add(db_room)
                else:
                    db_room.host_player_id = room.host_player_id
                    db_room.status = room.status
                    db_room.state_json = state_json
                    db_room.updated_at = utcnow()
                    db_room.expires_at = expires_at

                await session.execute(delete(RoomMember).where(RoomMember.room_code == room.code))
                for m in room.members.values():
                    session.add(
                        RoomMember(
                            room_code=room.code,
                            player_id=m.player_id,
                            nickname=m.nickname,
                            avatar_id=m.avatar_id,
                            color=m.color.value,
                            is_ready=1 if m.is_ready else 0,
                        )
                    )
                await session.commit()
        except Exception as exc:
            logger.warning("Failed to persist room %s: %s", room.code, exc)

    async def _restore_room_from_db(self, code: str) -> RoomSession | None:
        try:
            factory = get_session_factory()
            async with factory() as session:
                db_room = await session.get(GameRoom, code)
                if db_room is None or db_room.expires_at.replace(tzinfo=timezone.utc) < utcnow():
                    return None
                res = await session.execute(
                    select(RoomMember).where(RoomMember.room_code == code)
                )
                db_members = res.scalars().all()
                room = RoomSession(
                    code=db_room.code,
                    host_player_id=db_room.host_player_id,
                    max_players=db_room.max_players,
                    forfeit_on_three_sixes=bool(db_room.forfeit_on_three_sixes),
                    status=db_room.status,
                )
                for dm in db_members:
                    room.members[dm.player_id] = ConnectedMember(
                        player_id=dm.player_id,
                        nickname=dm.nickname,
                        avatar_id=dm.avatar_id,
                        color=PlayerColor(dm.color),
                        is_ready=bool(dm.is_ready),
                        is_connected=False,
                    )
                if db_room.state_json:
                    snap = json.loads(db_room.state_json)
                    room.engine = self._hydrate_engine_from_snapshot(snap, room.forfeit_on_three_sixes)
                self.rooms[code] = room
                return room
        except Exception as exc:
            logger.warning("Failed to hydrate room %s from DB: %s", code, exc)
            return None

    def _hydrate_engine_from_snapshot(
        self, snap: dict[str, Any], forfeit_on_three_sixes: bool
    ) -> LudoEngine:
        from app.ludo_engine import TurnPhase

        pairs = [(p["player_id"], PlayerColor(p["color"])) for p in snap["players"]]
        engine = LudoEngine(pairs, forfeit_on_three_sixes=forfeit_on_three_sixes)
        engine.phase = TurnPhase(snap["phase"])
        engine.last_dice = snap.get("last_dice")
        engine.consecutive_sixes = snap.get("consecutive_sixes", 0)
        engine.legal_token_ids = list(snap.get("legal_token_ids", []))
        engine.rankings = list(snap.get("rankings", []))
        engine.move_sequence = snap.get("move_sequence", 0)
        engine.turn_number = snap.get("turn_number", 1)
        cur_id = snap.get("current_turn_player_id")
        if cur_id:
            for idx, p in enumerate(engine.players):
                if p.player_id == cur_id:
                    engine.current_turn_index = idx
                    break
        for p_snap in snap["players"]:
            p_state = engine.get_player(p_snap["player_id"])
            p_state.captures_made = p_snap.get("captures_made", 0)
            p_state.times_captured = p_snap.get("times_captured", 0)
            p_state.sixes_rolled = p_snap.get("sixes_rolled", 0)
            p_state.turns_taken = p_snap.get("turns_taken", 0)
            p_state.finish_rank = p_snap.get("finish_rank")
            for t_snap in p_snap["tokens"]:
                p_state.tokens[t_snap["token_id"]].step = t_snap["step"]
        return engine

    async def _persist_match_result(self, room: RoomSession) -> None:
        if room.engine is None:
            return
        match_id = f"m_{uuid.uuid4().hex[:16]}"
        winner_id = room.engine.winner_id
        try:
            factory = get_session_factory()
            async with factory() as session:
                record = MatchRecord(
                    id=match_id,
                    room_code=room.code,
                    winner_player_id=winner_id,
                    player_count=len(room.engine.players),
                    turns_count=room.engine.turn_number,
                    started_at=room.match_started_at or utcnow(),
                    finished_at=utcnow(),
                )
                session.add(record)
                for rank_idx, pid in enumerate(room.engine.rankings, start=1):
                    p_state = room.engine.get_player(pid)
                    member = room.members.get(pid)
                    session.add(
                        MatchResult(
                            match_id=match_id,
                            player_id=pid,
                            nickname=member.nickname if member else pid,
                            color=p_state.color.value,
                            rank=rank_idx,
                            captures_made=p_state.captures_made,
                            sixes_rolled=p_state.sixes_rolled,
                            finished_tokens=p_state.finished_count,
                        )
                    )
                    user = await session.get(GuestUser, pid)
                    if user is not None:
                        user.total_matches += 1
                        if rank_idx == 1:
                            user.wins += 1
                        else:
                            user.losses += 1
                        user.tokens_captured += p_state.captures_made
                await session.commit()
        except Exception as exc:
            logger.warning("Failed to persist match %s: %s", match_id, exc)
