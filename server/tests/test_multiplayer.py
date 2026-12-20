"""Multiplayer REST + 4-client WebSocket integration tests."""

from __future__ import annotations

import os
import tempfile
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.config import get_settings
from app.db import close_db
from app.main import app, room_manager


@pytest.fixture
def client():
    import asyncio
    import shutil
    import uuid

    tmp_dir = Path(__file__).resolve().parent.parent / ".test_tmp" / uuid.uuid4().hex
    tmp_dir.mkdir(parents=True, exist_ok=True)
    asyncio.run(close_db())
    db_file = tmp_dir / "test_ludo.db"
    os.environ["DATABASE_URL"] = f"sqlite+aiosqlite:///{db_file.as_posix()}"
    os.environ["APP_ENV"] = "test"
    os.environ["JWT_SECRET"] = "test-secret-key-with-plenty-of-length-1234567890"
    get_settings.cache_clear()
    room_manager.rooms.clear()
    room_manager._dice_roller_override = None

    with TestClient(app) as c:
        yield c

    room_manager.rooms.clear()
    room_manager._dice_roller_override = None
    asyncio.run(close_db())
    get_settings.cache_clear()
    shutil.rmtree(tmp_dir, ignore_errors=True)


def _create_guest(client: TestClient, name: str, avatar_id: int = 0) -> dict:
    r = client.post("/api/auth/guest", json={"nickname": name, "avatar_id": avatar_id})
    assert r.status_code == 200
    return r.json()


def _auth_header(guest: dict) -> dict[str, str]:
    return {"Authorization": f"Bearer {guest['session_token']}"}


def _recv_until(ws, expected_type: str, max_msgs: int = 10) -> dict:
    for _ in range(max_msgs):
        msg = ws.receive_json()
        if msg["type"] == expected_type:
            return msg
    raise AssertionError(f"Did not receive {expected_type} within {max_msgs} messages")


def test_health_and_config(client: TestClient) -> None:
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"

    c = client.get("/api/config")
    assert c.status_code == 200
    assert "Good game!" in c.json()["preset_messages"]


def test_guest_auth_and_refresh(client: TestClient) -> None:
    g1 = _create_guest(client, "Aarav", avatar_id=2)
    assert g1["player_id"].startswith("p_")
    r2 = client.post(
        "/api/auth/guest",
        json={"nickname": "Aarav Pro", "avatar_id": 5, "existing_token": g1["session_token"]},
    )
    assert r2.status_code == 200
    assert r2.json()["player_id"] == g1["player_id"]
    assert r2.json()["nickname"] == "Aarav Pro"


def test_room_creation_qr_and_deep_link(client: TestClient) -> None:
    host = _create_guest(client, "Host")
    r = client.post(
        "/api/rooms",
        json={"preferred_color": "RED", "max_players": 4},
        headers=_auth_header(host),
    )
    assert r.status_code == 200
    code = r.json()["room_code"]
    assert len(code) == 6

    qr = client.get(f"/api/rooms/{code}/qr")
    assert qr.status_code == 200
    assert qr.headers["content-type"] == "image/png"
    assert len(qr.content) > 100

    page = client.get(f"/join/{code}")
    assert page.status_code == 200
    assert code in page.text
    assert f"ludofriends://join/{code}" in page.text


def test_unauthorized_room_creation_rejected(client: TestClient) -> None:
    r = client.post("/api/rooms", json={"preferred_color": "RED"})
    assert r.status_code == 401


def test_two_player_color_collision_assigns_opposite_and_blocks_duplicate(client: TestClient) -> None:
    p1 = _create_guest(client, "Player1")
    p2 = _create_guest(client, "Player2")
    r = client.post(
        "/api/rooms",
        json={"preferred_color": "RED", "max_players": 2},
        headers=_auth_header(p1),
    )
    assert r.status_code == 200
    code = r.json()["room_code"]

    # Second player also requests RED -> must NOT collide, gets opposite corner YELLOW!
    jr = client.post(
        f"/api/rooms/{code}/join",
        json={"preferred_color": "RED"},
        headers=_auth_header(p2),
    )
    assert jr.status_code == 200
    players_by_id = {p["player_id"]: p["color"] for p in jr.json()["players"]}
    assert players_by_id[p1["player_id"]] == "RED"
    assert players_by_id[p2["player_id"]] == "YELLOW"

    # Trying to switch to already-taken RED via WebSocket is rejected cleanly
    with client.websocket_connect(f"/ws/rooms/{code}?token={p2['session_token']}") as ws2:
        _recv_until(ws2, "WELCOME")
        _recv_until(ws2, "ROOM_STATE")
        ws2.send_json({"type": "SELECT_COLOR", "payload": {"color": "RED"}})
        err = _recv_until(ws2, "ERROR")
        assert err["payload"]["code"] == "RULE_ERROR"
        assert "already taken" in err["payload"]["message"].lower()

        # Trying to switch to non-diagonal GREEN in 2P mode is rejected cleanly
        ws2.send_json({"type": "SELECT_COLOR", "payload": {"color": "GREEN"}})
        err2 = _recv_until(ws2, "ERROR")
        assert err2["payload"]["code"] == "RULE_ERROR"
        assert "diagonal" in err2["payload"]["message"].lower()


def test_single_legal_token_auto_moves(client: TestClient) -> None:
    p1 = _create_guest(client, "AutoP1")
    p2 = _create_guest(client, "AutoP2")
    r = client.post(
        "/api/rooms",
        json={"preferred_color": "RED", "max_players": 2},
        headers=_auth_header(p1),
    )
    code = r.json()["room_code"]
    client.post(f"/api/rooms/{code}/join", json={}, headers=_auth_header(p2))

    room_manager._dice_roller_override = lambda: 4

    with (
        client.websocket_connect(f"/ws/rooms/{code}?token={p1['session_token']}") as ws1,
        client.websocket_connect(f"/ws/rooms/{code}?token={p2['session_token']}") as ws2,
    ):
        _recv_until(ws1, "WELCOME")
        _recv_until(ws2, "WELCOME")
        ws1.send_json({"type": "START_GAME"})
        _recv_until(ws1, "GAME_STATE")
        _recv_until(ws2, "GAME_STATE")

        # Put only token 0 on the board; tokens 1,2,3 stay in base -> rolling 4 has ONLY 1 legal move!
        room = room_manager.rooms[code]
        assert room.engine is not None
        room.engine.get_player(p1["player_id"]).tokens[0].step = 2

        ws1.send_json({"type": "ROLL_DICE"})
        rolled = _recv_until(ws1, "GAME_STATE")["payload"]
        assert rolled["last_dice"] == 4
        assert rolled["legal_token_ids"] == [0]

        # Server automatically moves token 0 from step 2 -> 6 and advances turn to p2!
        auto_moved = _recv_until(ws1, "GAME_STATE")["payload"]
        assert auto_moved["players"][0]["tokens"][0]["step"] == 6
        assert auto_moved["current_turn_player_id"] == p2["player_id"]


def test_four_player_synchronized_multiplayer_and_chat(client: TestClient) -> None:
    p1 = _create_guest(client, "Pune")
    p2 = _create_guest(client, "Mumbai")
    p3 = _create_guest(client, "Delhi")
    p4 = _create_guest(client, "London")

    r = client.post(
        "/api/rooms",
        json={"preferred_color": "RED", "max_players": 4},
        headers=_auth_header(p1),
    )
    code = r.json()["room_code"]

    for guest, color in [(p2, "GREEN"), (p3, "YELLOW"), (p4, "BLUE")]:
        jr = client.post(
            f"/api/rooms/{code}/join",
            json={"preferred_color": color},
            headers=_auth_header(guest),
        )
        assert jr.status_code == 200

    # Fifth player rejected (room full)
    p5 = _create_guest(client, "Extra")
    jr5 = client.post(
        f"/api/rooms/{code}/join",
        json={},
        headers=_auth_header(p5),
    )
    assert jr5.status_code == 400

    # Script dice: P1 rolls 6 (leaves base -> extra turn), then P1 rolls 3
    rolls = iter([6, 3])
    room_manager._dice_roller_override = lambda: next(rolls)

    with (
        client.websocket_connect(f"/ws/rooms/{code}?token={p1['session_token']}") as ws1,
        client.websocket_connect(f"/ws/rooms/{code}?token={p2['session_token']}") as ws2,
        client.websocket_connect(f"/ws/rooms/{code}?token={p3['session_token']}") as ws3,
        client.websocket_connect(f"/ws/rooms/{code}?token={p4['session_token']}") as ws4,
    ):
        for ws in (ws1, ws2, ws3, ws4):
            _recv_until(ws, "WELCOME")
            _recv_until(ws, "ROOM_STATE")

        # Ping/pong heartbeat
        ws1.send_json({"type": "PING"})
        assert _recv_until(ws1, "PONG")["type"] == "PONG"

        # Non-host cannot start
        ws2.send_json({"type": "START_GAME"})
        err = _recv_until(ws2, "ERROR")
        assert err["payload"]["code"] == "RULE_ERROR"

        # Host starts game
        ws1.send_json({"type": "START_GAME", "request_id": "start-1"})
        states = [_recv_until(ws, "GAME_STATE")["payload"] for ws in (ws1, ws2, ws3, ws4)]
        assert all(s["current_turn_player_id"] == p1["player_id"] for s in states)

        # Out-of-turn roll rejected
        ws2.send_json({"type": "ROLL_DICE"})
        assert _recv_until(ws2, "ERROR")["payload"]["code"] == "RULE_ERROR"

        # P1 rolls 6 with duplicate request_id test
        ws1.send_json({"type": "ROLL_DICE", "request_id": "roll-dup-1"})
        ws1.send_json({"type": "ROLL_DICE", "request_id": "roll-dup-1"})
        rolled_states = [_recv_until(ws, "GAME_STATE")["payload"] for ws in (ws1, ws2, ws3, ws4)]
        assert all(s["last_dice"] == 6 for s in rolled_states)
        assert all(s["legal_token_ids"] == [0, 1, 2, 3] for s in rolled_states)

        # P1 moves token 0 out of base
        ws1.send_json({"type": "MOVE_TOKEN", "request_id": "mv-1", "payload": {"token_id": 0}})
        moved_states = [_recv_until(ws, "GAME_STATE")["payload"] for ws in (ws1, ws2, ws3, ws4)]
        assert all(s["players"][0]["tokens"][0]["step"] == 0 for s in moved_states)
        assert all(s["current_turn_player_id"] == p1["player_id"] for s in moved_states)

        # Chat & emoji reaction broadcast
        ws2.send_json({"type": "CHAT_MESSAGE", "payload": {"text": "Nice move!"}})
        chat1 = _recv_until(ws1, "CHAT_MESSAGE")["payload"]
        assert chat1["text"] == "Nice move!"
        assert chat1["is_preset"] is True

        ws3.send_json({"type": "EMOJI_REACTION", "payload": {"emoji": "🔥"}})
        em4 = _recv_until(ws4, "EMOJI_REACTION")["payload"]
        assert em4["emoji"] == "🔥"

        # Invalid message rejected cleanly
        ws1.send_json({"type": "NOT_A_REAL_TYPE"})
        assert _recv_until(ws1, "ERROR")["payload"]["code"] == "INVALID_MESSAGE"


def test_disconnect_reconnect_and_rematch_flow(client: TestClient) -> None:
    p1 = _create_guest(client, "Alice")
    p2 = _create_guest(client, "Bob")
    r = client.post("/api/rooms", json={"preferred_color": "RED", "max_players": 2}, headers=_auth_header(p1))
    code = r.json()["room_code"]
    client.post(f"/api/rooms/{code}/join", json={"preferred_color": "BLUE"}, headers=_auth_header(p2))

    # Script dice: p1 rolls 1 to win from pre-staged state
    room_manager._dice_roller_override = lambda: 1

    with client.websocket_connect(f"/ws/rooms/{code}?token={p1['session_token']}") as ws1:
        _recv_until(ws1, "WELCOME")
        with client.websocket_connect(f"/ws/rooms/{code}?token={p2['session_token']}") as ws2:
            _recv_until(ws2, "WELCOME")
            ws1.send_json({"type": "START_GAME"})
            _recv_until(ws1, "GAME_STATE")
            _recv_until(ws2, "GAME_STATE")

        # Bob disconnected -> Alice notified
        disc = _recv_until(ws1, "PLAYER_DISCONNECTED")
        assert disc["payload"]["player_id"] == p2["player_id"]

        # Bob reconnects -> receives full GAME_STATE and Alice sees PLAYER_RECONNECTED
        with client.websocket_connect(f"/ws/rooms/{code}?token={p2['session_token']}") as ws2_new:
            welcome = _recv_until(ws2_new, "WELCOME")
            assert welcome["payload"]["reconnected"] is True
            gs = _recv_until(ws2_new, "GAME_STATE")
            assert gs["payload"]["phase"] == "WAITING_FOR_ROLL"
            rec = _recv_until(ws1, "PLAYER_RECONNECTED")
            assert rec["payload"]["player_id"] == p2["player_id"]

            # Pre-stage Alice 1 step from victory to test GAME_FINISHED + DB stats + rematch
            room = room_manager.rooms[code]
            assert room.engine is not None
            alice = room.engine.get_player(p1["player_id"])
            for i in range(3):
                alice.tokens[i].step = 56
            alice.tokens[3].step = 55

            ws1.send_json({"type": "ROLL_DICE"})
            _recv_until(ws1, "GAME_STATE")
            _recv_until(ws2_new, "GAME_STATE")

            ws1.send_json({"type": "MOVE_TOKEN", "payload": {"token_id": 3}})
            fin1 = _recv_until(ws1, "GAME_FINISHED")
            fin2 = _recv_until(ws2_new, "GAME_FINISHED")
            assert fin1["payload"]["winner_id"] == p1["player_id"]
            assert fin2["payload"]["winner_id"] == p1["player_id"]

            # Verify stats persisted
            st = client.get("/api/stats/me", headers=_auth_header(p1))
            assert st.status_code == 200
            assert st.json()["wins"] == 1
            assert st.json()["total_matches"] == 1

            # Both request rematch -> new game starts in same room
            ws1.send_json({"type": "REMATCH_REQUEST"})
            ws2_new.send_json({"type": "REMATCH_REQUEST"})
            new_gs1 = _recv_until(ws1, "GAME_STATE")
            new_gs2 = _recv_until(ws2_new, "GAME_STATE")
            assert new_gs1["payload"]["phase"] == "WAITING_FOR_ROLL"
            assert new_gs2["payload"]["players"][0]["tokens"][0]["step"] == -1
            assert new_gs1["payload"]["winner_id"] is None

            # Non-host cannot force RESTART_GAME
            ws2_new.send_json({"type": "RESTART_GAME"})
            err = _recv_until(ws2_new, "ERROR")
            assert err["payload"]["code"] == "RULE_ERROR"

            # Host can directly restart / start over in the same room
            ws1.send_json({"type": "ROLL_DICE"})
            _recv_until(ws1, "GAME_STATE")
            _recv_until(ws2_new, "GAME_STATE")
            ws1.send_json({"type": "RESTART_GAME", "request_id": "restart-1"})
            rst1 = _recv_until(ws1, "GAME_STATE")
            rst2 = _recv_until(ws2_new, "GAME_STATE")
            assert rst1["payload"]["phase"] == "WAITING_FOR_ROLL"
            assert rst1["payload"]["turn_number"] == 1
            assert rst2["payload"]["players"][0]["tokens"][0]["step"] == -1
            assert rst1["payload"]["winner_id"] is None
