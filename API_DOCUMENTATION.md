# API Documentation — Ludo Friends Online

## REST Endpoints

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| `GET` | `/health`, `/api/health` | No | Service health, env, active room count, Redis status. |
| `GET` | `/api/config` | No | Public config (preset messages, emojis, heartbeat & grace intervals). |
| `POST` | `/api/auth/guest` | No | Create or refresh a guest identity & return HMAC session token. |
| `GET` | `/api/stats/me` | Bearer | Authenticated player's wins, losses, captures, and last 20 matches. |
| `POST` | `/api/rooms` | Bearer | Create a private 2–4 player room and receive 6-char code + invite/QR URLs. |
| `GET` | `/api/rooms/{room_code}` | No | Inspect room summary & players. |
| `POST` | `/api/rooms/{room_code}/join` | Bearer | Join an existing lobby room (idempotent for existing member reconnect). |
| `GET` | `/api/rooms/{room_code}/qr` | No | Download PNG QR code pointing to `PUBLIC_BASE_URL/join/{code}`. |
| `GET` | `/join/{room_code}` | No | Mobile-friendly HTML invite landing page with `ludofriends://join/{code}` button. |
| `GET` | `/.well-known/assetlinks.json` | No | Android App Links descriptor template. |

## WebSocket Protocol

**Endpoint:** `wss://<host>/ws/rooms/{room_code}?token=<session_token>`

### Envelope Format (Client → Server)
```json
{
  "type": "ROLL_DICE",
  "request_id": "optional-idempotency-key",
  "payload": {}
}
```

### Client → Server Message Types
- `SELECT_COLOR` `{ "color": "RED"|"GREEN"|"YELLOW"|"BLUE" }`
- `PLAYER_READY` `{ "is_ready": true|false }`
- `START_GAME` `{}` (Host only, >= 2 players)
- `ROLL_DICE` `{}` (Current turn & `WAITING_FOR_ROLL` phase only)
- `MOVE_TOKEN` `{ "token_id": 0..3 }` (Must be in `legal_token_ids`)
- `CHAT_MESSAGE` `{ "text": "Nice move!" }` (Max 200 chars, rate-limited)
- `EMOJI_REACTION` `{ "emoji": "🔥" }` (Must be in allowed list, rate-limited)
- `REMATCH_REQUEST` `{}` (Only when `status == FINISHED`; starts rematch once all connected players >= 2 agree)
- `LEAVE_ROOM` `{}`
- `PING` `{}`

### Server → Client Message Types
- `WELCOME` — confirms connection, `reconnected` flag, preset messages & allowed emojis.
- `ROOM_STATE` — room code, status (`LOBBY`/`PLAYING`/`FINISHED`), host ID, players, ready/connected/rematch flags, recent chat.
- `GAME_STATE` — complete authoritative engine snapshot (`phase`, `current_turn_player_id`, `last_dice`, `legal_token_ids`, `players[].tokens[]`, `last_events`, `move_sequence`).
- `PLAYER_DISCONNECTED` / `PLAYER_RECONNECTED` — connection status events.
- `CHAT_MESSAGE` / `EMOJI_REACTION` — real-time social broadcasts.
- `GAME_FINISHED` — rankings, winner ID, turns count, captures & sixes per player.
- `ERROR` — structured `{ "code": "...", "message": "..." }` error.
- `PONG` — heartbeat reply.
