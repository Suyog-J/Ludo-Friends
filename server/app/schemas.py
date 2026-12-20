"""Pydantic schemas for REST endpoints and WebSocket protocol messages."""

from __future__ import annotations

from enum import Enum
from typing import Any

from pydantic import BaseModel, Field, field_validator


class MessageType(str, Enum):
    # Client -> Server
    CREATE_ROOM = "CREATE_ROOM"
    JOIN_ROOM = "JOIN_ROOM"
    LEAVE_ROOM = "LEAVE_ROOM"
    SELECT_COLOR = "SELECT_COLOR"
    PLAYER_READY = "PLAYER_READY"
    START_GAME = "START_GAME"
    ROLL_DICE = "ROLL_DICE"
    MOVE_TOKEN = "MOVE_TOKEN"
    CHAT_MESSAGE = "CHAT_MESSAGE"
    EMOJI_REACTION = "EMOJI_REACTION"
    REMATCH_REQUEST = "REMATCH_REQUEST"
    RESTART_GAME = "RESTART_GAME"
    PING = "PING"

    # Server -> Client
    WELCOME = "WELCOME"
    ROOM_STATE = "ROOM_STATE"
    GAME_STATE = "GAME_STATE"
    PLAYER_DISCONNECTED = "PLAYER_DISCONNECTED"
    PLAYER_RECONNECTED = "PLAYER_RECONNECTED"
    GAME_FINISHED = "GAME_FINISHED"
    ERROR = "ERROR"
    PONG = "PONG"


PRESET_MESSAGES: list[str] = [
    "Good game!",
    "Nice move!",
    "Your turn!",
    "Haha!",
    "Oops!",
    "Well played!",
    "Lucky six!",
    "So close!",
]

ALLOWED_EMOJIS: list[str] = ["🎉", "😂", "🔥", "👏", "😮", "😢", "😎", "🎲", "👑", "💥"]


def sanitize_nickname(name: str) -> str:
    cleaned = " ".join(name.strip().split())
    if not cleaned:
        raise ValueError("Nickname cannot be empty")
    return cleaned[:20]


class GuestAuthRequest(BaseModel):
    nickname: str = Field(min_length=1, max_length=32)
    avatar_id: int = Field(default=0, ge=0, le=11)
    existing_token: str | None = None

    @field_validator("nickname")
    @classmethod
    def check_nickname(cls, v: str) -> str:
        return sanitize_nickname(v)


class GuestAuthResponse(BaseModel):
    player_id: str
    nickname: str
    avatar_id: int
    session_token: str
    total_matches: int = 0
    wins: int = 0
    losses: int = 0
    tokens_captured: int = 0


class CreateRoomRequest(BaseModel):
    preferred_color: str | None = "RED"
    max_players: int = Field(default=4, ge=2, le=4)
    forfeit_on_three_sixes: bool = True


class JoinRoomRequest(BaseModel):
    preferred_color: str | None = None


class RoomInfoResponse(BaseModel):
    room_code: str
    status: str
    host_player_id: str
    max_players: int
    forfeit_on_three_sixes: bool
    invite_url: str
    qr_url: str
    players: list[dict[str, Any]]


class ClientWsEnvelope(BaseModel):
    type: MessageType
    request_id: str | None = Field(default=None, max_length=64)
    payload: dict[str, Any] = Field(default_factory=dict)
