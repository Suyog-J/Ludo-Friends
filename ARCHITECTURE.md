# Architecture — Ludo Friends Online

## High-Level Design

The system uses a strict **client-server authoritative architecture**:

1. **Android Clients** render the 15×15 Ludo board, capture user taps (dice roll, token selection, chat, emoji), animate state transitions, play audio, and persist local preferences (DataStore) and match history (Room). Clients **never** generate dice rolls or decide legality.
2. **FastAPI Backend** manages guest identity tokens, room creation/joining, WebSocket connections, heartbeats, rate limiting, chat/emoji broadcast, and authoritative game state transitions.
3. **Database Layer** persists guest identities, room metadata/state snapshots (for restart recovery), memberships, and match statistics/results via SQLAlchemy Async ORM (SQLite in dev, PostgreSQL in production).
4. **Optional Redis Coordinator** registers room ownership for future multi-instance horizontal scaling.

## Board & Coordinate Symmetry

Both `server/app/ludo_engine.py` and `android/.../ui/board/BoardGeometry.kt` share the exact same 52-cell clockwise common track:

| Color  | Yard Quadrant | Start Index | Start Cell `(col, row)` | Home Lane Cells |
|--------|---------------|-------------|-------------------------|-----------------|
| RED    | Bottom-Left   | `0`         | `(6, 13)`               | `(7,13) → (7,9)` |
| GREEN  | Top-Left      | `13`        | `(1, 6)`                | `(1,7) → (5,7)`  |
| YELLOW | Top-Right     | `26`        | `(8, 1)`                | `(7,1) → (7,5)`  |
| BLUE   | Bottom-Right  | `39`        | `(13, 8)`               | `(13,7) → (9,7)` |

Safe squares (capture disabled): start squares `{0, 13, 26, 39}` and star squares `{8, 21, 34, 47}`.

Token progress `step`:
- `-1`: Base yard
- `0..50`: Common track `(START_INDEX[color] + step) % 52`
- `51..55`: Private home lane (inherently safe)
- `56`: Center finishing triangle (requires exact roll)

## Security & Fair Play

- Dice uses `secrets.randbelow(6) + 1`.
- Guest sessions use HMAC-SHA256 signed tokens validated on REST (`Authorization: Bearer`) and WebSocket (`?token=...`).
- Mutating room actions accept an optional `request_id` deduplicated per room to prevent double rolls/moves on flaky mobile networks.
- Sliding-window rate limiters protect game actions and chat/emoji spam.
- Release Android builds enforce HTTPS/WSS (`cleartextTrafficPermitted="false"`).

## Lifecycle & Reconnection

- Client sends `PING` every 18 seconds; server responds with `PONG`.
- On transient disconnect (Wi-Fi ↔ 4G switch, brief tunnel drop), server marks player offline, broadcasts `PLAYER_DISCONNECTED`, preserves the match state, and grants a configurable grace window (`RECONNECT_GRACE_SECONDS`, default 120s).
- On reconnect, client automatically re-opens WSS with exponential backoff (1s → 15s cap); server sends `WELCOME(reconnected=true)`, latest `ROOM_STATE`, and full `GAME_STATE`, and broadcasts `PLAYER_RECONNECTED`.
