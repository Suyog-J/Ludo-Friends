"""FastAPI application entrypoint for Ludo Friends Online."""

from __future__ import annotations

import io
import logging
from contextlib import asynccontextmanager
from typing import Any

import qrcode
from fastapi import Depends, FastAPI, Header, HTTPException, Query, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import HTMLResponse, JSONResponse, Response
from pydantic import ValidationError
from sqlalchemy import desc, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.auth import create_session_token, generate_player_id, hash_token, verify_session_token
from app.config import get_settings
from app.db import close_db, get_db, get_session_factory, init_db
from app.ludo_engine import RuleError
from app.models import GuestUser, MatchRecord, MatchResult
from app.redis_store import RedisCoordinator
from app.room_manager import RoomManager, utcnow
from app.schemas import (
    ALLOWED_EMOJIS,
    PRESET_MESSAGES,
    ClientWsEnvelope,
    CreateRoomRequest,
    GuestAuthRequest,
    GuestAuthResponse,
    JoinRoomRequest,
    MessageType,
    RoomInfoResponse,
)

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
)
logger = logging.getLogger(__name__)

settings = get_settings()
redis_coordinator = RedisCoordinator(settings.redis_url)
room_manager = RoomManager(redis_coordinator=redis_coordinator)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    logger.info("Starting Ludo Friends Online backend (env=%s)", settings.app_env)
    await init_db()
    await redis_coordinator.connect()
    room_manager.start_background_tasks()
    yield
    logger.info("Shutting down Ludo Friends Online backend")
    await room_manager.stop_background_tasks()
    await redis_coordinator.close()
    await close_db()


app = FastAPI(
    title="Ludo Friends Online API",
    version="1.0.0",
    description="Authoritative real-time multiplayer backend for Ludo Friends Online.",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.cors_origins,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


async def get_authenticated_user(
    authorization: str | None = Header(default=None),
    db: AsyncSession = Depends(get_db),
) -> GuestUser:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(status_code=401, detail="Missing or invalid Authorization header")
    raw_token = authorization.split(" ", 1)[1].strip()
    payload = verify_session_token(raw_token)
    if payload is None:
        raise HTTPException(status_code=401, detail="Invalid or expired session token")
    user = await db.get(GuestUser, str(payload["sub"]))
    if user is None:
        raise HTTPException(status_code=401, detail="Player identity not found")
    return user


@app.get("/health")
@app.get("/api/health")
async def health_check() -> dict[str, Any]:
    return {
        "status": "ok",
        "service": "ludo-friends-online",
        "env": settings.app_env,
        "active_rooms": len(room_manager.rooms),
        "redis_connected": redis_coordinator.enabled,
    }


@app.get("/api/config")
async def public_config() -> dict[str, Any]:
    return {
        "app_name": "Ludo Friends Online",
        "version": "1.0.0",
        "preset_messages": PRESET_MESSAGES,
        "allowed_emojis": ALLOWED_EMOJIS,
        "reconnect_grace_seconds": settings.reconnect_grace_seconds,
        "heartbeat_interval_seconds": settings.ws_heartbeat_interval_seconds,
    }


@app.post("/api/auth/guest", response_model=GuestAuthResponse)
async def guest_auth(
    body: GuestAuthRequest,
    db: AsyncSession = Depends(get_db),
) -> GuestAuthResponse:
    """Create or refresh a lightweight guest identity without mandatory registration."""
    user: GuestUser | None = None
    session_token: str | None = None

    if body.existing_token:
        payload = verify_session_token(body.existing_token)
        if payload is not None:
            existing_user = await db.get(GuestUser, str(payload["sub"]))
            if existing_user is not None:
                existing_user.nickname = body.nickname
                existing_user.avatar_id = body.avatar_id
                existing_user.last_seen_at = utcnow()
                session_token = create_session_token(existing_user.id)
                existing_user.token_hash = hash_token(session_token)
                await db.commit()
                await db.refresh(existing_user)
                user = existing_user

    if user is None:
        player_id = generate_player_id()
        session_token = create_session_token(player_id)
        user = GuestUser(
            id=player_id,
            nickname=body.nickname,
            avatar_id=body.avatar_id,
            token_hash=hash_token(session_token),
        )
        db.add(user)
        await db.commit()
        await db.refresh(user)

    assert session_token is not None
    return GuestAuthResponse(
        player_id=user.id,
        nickname=user.nickname,
        avatar_id=user.avatar_id,
        session_token=session_token,
        total_matches=user.total_matches,
        wins=user.wins,
        losses=user.losses,
        tokens_captured=user.tokens_captured,
    )


@app.get("/api/stats/me")
async def get_my_stats(
    user: GuestUser = Depends(get_authenticated_user),
    db: AsyncSession = Depends(get_db),
) -> dict[str, Any]:
    stmt = (
        select(MatchResult, MatchRecord)
        .join(MatchRecord, MatchResult.match_id == MatchRecord.id)
        .where(MatchResult.player_id == user.id)
        .order_by(desc(MatchRecord.finished_at))
        .limit(20)
    )
    rows = (await db.execute(stmt)).all()
    win_pct = round((user.wins / user.total_matches) * 100.0, 1) if user.total_matches else 0.0
    history = [
        {
            "match_id": rec.id,
            "room_code": rec.room_code,
            "rank": res.rank,
            "color": res.color,
            "captures_made": res.captures_made,
            "sixes_rolled": res.sixes_rolled,
            "finished_tokens": res.finished_tokens,
            "player_count": rec.player_count,
            "finished_at": rec.finished_at.isoformat() if rec.finished_at else None,
        }
        for res, rec in rows
    ]
    return {
        "player_id": user.id,
        "nickname": user.nickname,
        "total_matches": user.total_matches,
        "wins": user.wins,
        "losses": user.losses,
        "win_percentage": win_pct,
        "tokens_captured": user.tokens_captured,
        "recent_matches": history,
    }


@app.post("/api/rooms", response_model=RoomInfoResponse)
async def create_room(
    body: CreateRoomRequest,
    user: GuestUser = Depends(get_authenticated_user),
) -> RoomInfoResponse:
    try:
        room = await room_manager.create_room(
            player_id=user.id,
            nickname=user.nickname,
            avatar_id=user.avatar_id,
            preferred_color=body.preferred_color,
            max_players=body.max_players,
            forfeit_on_three_sixes=body.forfeit_on_three_sixes,
        )
    except RuleError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    snap = room.room_snapshot(settings.public_base_url)
    return RoomInfoResponse(
        room_code=snap["room_code"],
        status=snap["status"],
        host_player_id=snap["host_player_id"],
        max_players=snap["max_players"],
        forfeit_on_three_sixes=snap["forfeit_on_three_sixes"],
        invite_url=snap["invite_url"],
        qr_url=snap["qr_url"],
        players=snap["players"],
    )


@app.get("/api/rooms/{room_code}", response_model=RoomInfoResponse)
async def get_room(room_code: str) -> RoomInfoResponse:
    room = await room_manager.get_room(room_code)
    if room is None:
        raise HTTPException(status_code=404, detail="Room not found or expired")
    snap = room.room_snapshot(settings.public_base_url)
    return RoomInfoResponse(
        room_code=snap["room_code"],
        status=snap["status"],
        host_player_id=snap["host_player_id"],
        max_players=snap["max_players"],
        forfeit_on_three_sixes=snap["forfeit_on_three_sixes"],
        invite_url=snap["invite_url"],
        qr_url=snap["qr_url"],
        players=snap["players"],
    )


@app.post("/api/rooms/{room_code}/join", response_model=RoomInfoResponse)
async def join_room(
    room_code: str,
    body: JoinRoomRequest,
    user: GuestUser = Depends(get_authenticated_user),
) -> RoomInfoResponse:
    try:
        room = await room_manager.join_room(
            room_code,
            player_id=user.id,
            nickname=user.nickname,
            avatar_id=user.avatar_id,
            preferred_color=body.preferred_color,
        )
    except RuleError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    snap = room.room_snapshot(settings.public_base_url)
    return RoomInfoResponse(
        room_code=snap["room_code"],
        status=snap["status"],
        host_player_id=snap["host_player_id"],
        max_players=snap["max_players"],
        forfeit_on_three_sixes=snap["forfeit_on_three_sixes"],
        invite_url=snap["invite_url"],
        qr_url=snap["qr_url"],
        players=snap["players"],
    )


@app.get("/api/rooms/{room_code}/qr")
async def room_qr_code(room_code: str) -> Response:
    code = room_code.strip().upper()
    room = await room_manager.get_room(code)
    if room is None:
        raise HTTPException(status_code=404, detail="Room not found")
    invite_url = f"{settings.public_base_url.rstrip('/')}/join/{code}"
    img = qrcode.make(invite_url)
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return Response(content=buf.getvalue(), media_type="image/png")


@app.get("/join/{room_code}", response_class=HTMLResponse)
async def join_landing_page(room_code: str) -> HTMLResponse:
    """Deep-link landing page for friends opening invite links without/with the app."""
    code = "".join(ch for ch in room_code.upper() if ch.isalnum())[:8]
    deep_link = f"ludofriends://join/{code}"
    apk_html = ""
    if settings.android_apk_download_url:
        apk_html = (
            f'<a class="btn secondary" href="{settings.android_apk_download_url}">'
            "Download Android APK</a>"
        )
    html = f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Join Ludo Friends Online — Room {code}</title>
<style>
  body {{
    margin:0; font-family: system-ui, -apple-system, sans-serif;
    background: radial-gradient(circle at top, #1e293b, #0b1120 70%);
    color: #f8fafc; min-height: 100vh; display:flex; align-items:center; justify-content:center; padding:24px;
  }}
  .card {{
    max-width:420px; width:100%; background:#111827; border:1px solid #334155;
    border-radius:24px; padding:32px; text-align:center; box-shadow:0 20px 60px rgba(0,0,0,.45);
  }}
  .badge {{ display:inline-block; padding:6px 14px; border-radius:999px; background:#facc1522; color:#facc15; font-weight:700; font-size:12px; letter-spacing:.08em; }}
  h1 {{ margin:14px 0 6px; font-size:26px; }}
  .code {{
    font-size:38px; font-weight:900; letter-spacing:.18em; margin:18px 0;
    padding:14px; border-radius:16px; background:#0f172a; border:2px dashed #facc15; color:#facc15;
  }}
  .btn {{
    display:block; width:100%; box-sizing:border-box; padding:14px 18px; margin-top:12px;
    border-radius:14px; text-decoration:none; font-weight:800; font-size:16px;
    background: linear-gradient(135deg, #22c55e, #16a34a); color:#052e16;
  }}
  .btn.secondary {{ background:#1e293b; color:#e2e8f0; border:1px solid #475569; }}
  p {{ color:#cbd5e1; line-height:1.5; font-size:14px; }}
</style>
</head>
<body>
  <div class="card">
    <span class="badge">LUDO FRIENDS ONLINE</span>
    <h1>You're invited!</h1>
    <p>Join your friend's private multiplayer Ludo room using the code below.</p>
    <div class="code">{code}</div>
    <a class="btn" href="{deep_link}">Open in Ludo Friends App</a>
    {apk_html}
    <p style="margin-top:18px;font-size:12px;color:#94a3b8;">
      No ads • Unlimited free games • Play from anywhere
    </p>
  </div>
</body>
</html>"""
    return HTMLResponse(content=html)


@app.get("/.well-known/assetlinks.json")
async def asset_links() -> JSONResponse:
    """Placeholder Digital Asset Links descriptor for verified Android App Links."""
    return JSONResponse(
        content=[
            {
                "relation": ["delegate_permission/common.handle_all_urls"],
                "target": {
                    "namespace": "android_app",
                    "package_name": settings.android_app_package,
                    "sha256_cert_fingerprints": [],
                },
            }
        ]
    )


@app.websocket("/ws/rooms/{room_code}")
async def websocket_room_endpoint(
    websocket: WebSocket,
    room_code: str,
    token: str = Query(..., description="Session token issued by /api/auth/guest"),
) -> None:
    payload = verify_session_token(token)
    if payload is None:
        await websocket.close(code=4401)
        return

    player_id = str(payload["sub"])
    factory = get_session_factory()
    async with factory() as session:
        user = await session.get(GuestUser, player_id)
    if user is None:
        await websocket.close(code=4401)
        return

    room = await room_manager.get_room(room_code)
    if room is None:
        await websocket.close(code=4404)
        return

    await room_manager.connect_ws(
        room=room,
        ws=websocket,
        player_id=user.id,
        nickname=user.nickname,
        avatar_id=user.avatar_id,
    )

    try:
        while True:
            raw = await websocket.receive_json()
            try:
                envelope = ClientWsEnvelope.model_validate(raw)
            except ValidationError as exc:
                await websocket.send_json(
                    {
                        "type": MessageType.ERROR.value,
                        "payload": {
                            "code": "INVALID_MESSAGE",
                            "message": str(exc.errors()[0].get("msg", "Invalid message")),
                        },
                    }
                )
                continue

            await room_manager.handle_message(
                room=room,
                ws=websocket,
                player_id=user.id,
                msg_type=envelope.type,
                payload=envelope.payload,
                request_id=envelope.request_id,
            )
    except WebSocketDisconnect:
        await room_manager.disconnect_ws(room, user.id, websocket)
    except Exception as exc:
        logger.warning("WS error in room %s for %s: %s", room.code, user.id, exc)
        await room_manager.disconnect_ws(room, user.id, websocket)
