# Ludo Friends Online

A complete, independent, ad-free, real-time multiplayer Android Ludo game built with **Kotlin + Jetpack Compose + Material 3** and an authoritative **Python FastAPI + WebSockets** backend managed exclusively with **uv**.

Play with 2–4 friends across different cities, Wi-Fi networks, and mobile data connections using private 6-character room codes, invitation links, or offline-generated QR codes.

---

## Features

- **Real-time internet multiplayer (2–4 players)** — works across separate Wi-Fi networks and mobile data (no shared LAN required).
- **Authoritative server engine** — cryptographically secure dice (`secrets.randbelow(6) + 1`), server-side move validation, duplicate request protection.
- **Traditional Ludo rules** — 52 common-path cells, safe/star squares, home lanes, exact roll to finish, captures, extra turns, optional 3-consecutive-sixes forfeit, stacking.
- **Private rooms & invites** — 6-character room codes, QR codes (ZXing offline + PNG endpoint), Android deep links (`ludofriends://join/CODE` & HTTPS App Links template).
- **Resilient WebSockets** — heartbeat `PING`/`PONG`, automatic exponential-backoff reconnect, disconnect indicators, full game-state recovery, rematches in the same room.
- **Polished native UI** — 12 Jetpack Compose screens, deep navy & gold casual-game theme, symmetrical animated Canvas board, pulsing legal tokens, floating emoji reactions, preset & custom room chat, confetti victory celebration.
- **Original synthesized audio** — 15 SFX WAV effects (`SoundPool`) + looping marimba-style BGM (`MediaPlayer`), independent volume toggles, vibration/haptics, AudioFocus management.
- **Zero ads, zero tracking, zero subscriptions, zero daily limits.**
- **Local & server stats** — Room DB match history on Android + SQLAlchemy (SQLite dev / PostgreSQL prod) on backend.

---

## Architecture

```
ANDROID CLIENTS (Pune Wi-Fi, Mumbai 4G/5G, Delhi Wi-Fi, International)
        │
        │  HTTPS (REST) + WSS (WebSockets)
        ▼
PUBLIC FASTAPI BACKEND SERVER
  ├── REST API (/health, /api/auth/guest, /api/rooms, /api/stats/me, /join/{code})
  ├── WebSocket Hub (/ws/rooms/{code}?token=...)
  ├── Room Manager (locks, heartbeat, grace period, anti-spam, rematch)
  ├── Authoritative Ludo Engine (pure Python, secrets RNG)
  └── Optional Redis Coordinator (multi-instance scaling)
        │
        ▼
DATABASE (SQLite for local dev / PostgreSQL for production + Alembic migrations)
```

See [ARCHITECTURE.md](ARCHITECTURE.md), [API_DOCUMENTATION.md](API_DOCUMENTATION.md), and [DEPLOYMENT.md](DEPLOYMENT.md) for details.

---

## Prerequisites

- **Python 3.11+** & **[uv](https://docs.astral.sh/uv/)** (exclusive Python package manager — do not use `pip`).
- **JDK 17** & **Android SDK 35** (or Android Studio Ladybug+).
- **Docker** (optional, for containerized PostgreSQL + FastAPI deployment).

### Installing uv

**Windows (PowerShell):**
```powershell
powershell -ExecutionPolicy ByPass -c "irm https://astral.sh/uv/install.ps1 | iex"
```

**Linux / macOS:**
```bash
curl -LsSf https://astral.sh/uv/install.sh | sh
```

---

## Backend Setup & Local Development (Mode A)

```bash
cd server
cp .env.example .env      # PowerShell: Copy-Item .env.example .env
uv sync
uv run uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

Or use the startup scripts:
- **Windows:** `.\scripts\start_server.ps1`
- **Linux/macOS:** `./scripts/start_server.sh`

Run backend tests:
```bash
cd server
uv run pytest -v
```

---

## Android Studio & Building APKs

1. Open `android/` in Android Studio (or build from CLI with JDK 17).
2. In **Debug** builds, the app defaults to `http://10.0.2.2:8000` (Android Emulator → laptop localhost).
   - Testing on a **physical phone on the same Wi-Fi** during dev? Open in-app **Settings** and set your laptop's LAN IP (e.g., `http://192.168.1.10:8000`).
   - Testing across **different cities / mobile data**? Deploy the backend (see [DEPLOYMENT.md](DEPLOYMENT.md)) and enter your `https://your-domain.com` URL in Settings (and/or rebuild `release` with `DEFAULT_SERVER_URL`).
3. Build from CLI:
   ```powershell
   cd android
   .\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
   ```
4. Generated APKs:
   - Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`
   - Release APK: `android/app/build/outputs/apk/release/app-release.apk`

---

## Installing APK on Android

1. Copy `app-release.apk` (or `app-debug.apk`) to your phone (WhatsApp, Google Drive, Telegram, or USB `adb install`).
2. Tap the APK on your phone.
3. If prompted, allow **Install unknown apps** for the file manager/messenger you used.
4. Open **Ludo Friends Online**, pick a nickname & avatar, create a room, and share the 6-character code or QR code!

---

## Sharing Invitation Links

- In the Lobby, tap **Share** to send the room code + `https://your-domain.com/join/CODE` link.
- Opening the link displays a mobile-friendly invite page with a one-tap **Open in Ludo Friends App** button (`ludofriends://join/CODE`) and optional APK download link (`ANDROID_APK_DOWNLOAD_URL`).
- For verified HTTPS Android App Links (opening directly without chooser), add your release keystore SHA-256 fingerprint to `/.well-known/assetlinks.json` and set `android:autoVerify="true"` with your real domain in `AndroidManifest.xml`.

---

## Project Layout

```
Ludo_game/
├── server/                 # FastAPI backend (uv + pyproject.toml + uv.lock)
│   ├── app/                # Engine, WebSocket hub, DB models, auth, routes
│   ├── alembic/            # SQLite/PostgreSQL migrations
│   ├── tests/              # Unit & 4-client WebSocket integration tests
│   └── Dockerfile
├── android/                # Native Kotlin + Jetpack Compose Android project
│   └── app/src/main/       # Board Canvas, 12 screens, SoundPool, Room, DataStore, OkHttp WS
├── scripts/                # start_server.ps1, start_server.sh, generate_audio.py
├── docker-compose.yml      # FastAPI + PostgreSQL + optional Redis profile
└── *.md                    # Documentation
```

---

## Troubleshooting

- **"Server Offline" badge:** Check that the backend is running and `/health` returns `{"status":"ok"}`. On Release builds, cleartext `http://` is blocked by Android Network Security Config — use `https://`.
- **WebSocket drops behind Nginx/Caddy:** Ensure `Upgrade` and `Connection` headers are forwarded and proxy read timeout is >= 120s.
- **Updating server:** Pull changes, run `uv sync --frozen`, `uv run alembic upgrade head`, and restart Uvicorn/Docker.
- **Updating app:** Bump `versionCode` / `versionName` in `android/app/build.gradle.kts`, rebuild APK, and share with friends.
