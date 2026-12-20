# Deployment Guide — Ludo Friends Online

> **Status note:** This repository includes all deployment artifacts (`Dockerfile`, `docker-compose.yml`, Alembic migrations, `.env.example`), but **no external server has been deployed yet**. Deploy to a server you control so friends on different Wi-Fi / mobile data networks can play together.

---

## Mode A: Local Development (Laptop Only)

```bash
cd server
cp .env.example .env
uv sync
uv run uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

Uses SQLite (`ludo_friends.db`). Suitable for emulator (`http://10.0.2.2:8000`) or same-Wi-Fi LAN testing (`http://<laptop-ip>:8000`).

---

## Mode B: Public Internet Deployment (Recommended for Friends Across Cities)

### Hosting Option Comparison (WebSocket Compatibility Verified)

Important: **Serverless platforms (AWS Lambda, Vercel Functions, Netlify Functions) do NOT support long-lived persistent WebSockets.** Use a container/VPS platform that supports persistent TCP/HTTP Upgrade connections.

| Option | Category | Persistent WebSockets? | Caveats |
|--------|----------|------------------------|---------|
| **Oracle Cloud Always Free VPS (ARM/AMD)** | Truly free (requires card verification) | Yes | Best long-term free self-hosted VPS; configure firewall ports 80/443. |
| **Render Free Web Service** | Free tier | Yes | Spins down after 15 min idle (cold start ~30–60s); ephemeral filesystem unless paired with external PostgreSQL (Neon/Supabase free DB or paid Render Postgres). |
| **Railway / Fly.io** | Free trial / small monthly usage | Yes | Very easy Docker deploy; check current credit limits. |
| **DigitalOcean / Hetzner / Linode VPS** | Paid (~$4–$6/month) | Yes | Most predictable, zero cold starts, full PostgreSQL + Caddy TLS control. |

### Option 1: Docker Compose on any VPS (Recommended)

1. Provision an Ubuntu 22.04+ VPS and point a domain (e.g., `ludo.yourdomain.com`) to its public IP.
2. Clone this repo onto the VPS and create `.env`:
   ```bash
   cp server/.env.example .env
   ```
   Generate a strong secret:
   ```bash
   python3 -c "import secrets; print(secrets.token_urlsafe(48))"
   ```
   Set:
   - `APP_ENV=production`
   - `PUBLIC_BASE_URL=https://ludo.yourdomain.com`
   - `JWT_SECRET=<generated-secret>`
   - `POSTGRES_PASSWORD=<strong-db-password>`
   - `ALLOWED_ORIGINS=*`
3. Start FastAPI + PostgreSQL:
   ```bash
   docker compose up -d --build
   # Optional Redis:
   # docker compose --profile redis up -d --build
   ```
4. Verify health:
   ```bash
   curl http://127.0.0.1:8000/health
   ```
5. Add **Caddy** (automatic Let's Encrypt HTTPS + native WSS support) as reverse proxy:
   ```caddyfile
   ludo.yourdomain.com {
       reverse_proxy 127.0.0.1:8000
   }
   ```
   Test:
   ```bash
   curl https://ludo.yourdomain.com/health
   ```

### Option 2: Nginx Reverse Proxy (if not using Caddy)

```nginx
server {
    listen 443 ssl http2;
    server_name ludo.yourdomain.com;

    ssl_certificate /etc/letsencrypt/live/ludo.yourdomain.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/ludo.yourdomain.com/privkey.pem;

    location / {
        proxy_pass http://127.0.0.1:8000;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 120s;
    }
}
```

### Connecting the Android App to Your Public Server

1. **Without rebuilding:** Open **Settings** inside the app and set Backend URL to `https://ludo.yourdomain.com`, then tap **Apply URL**.
2. **Baked into release APK:** Edit `DEFAULT_SERVER_URL` in `android/app/build.gradle.kts` (`release` block) and update the `https` `android:host` in `android/app/src/main/AndroidManifest.xml`, then rebuild:
   ```bash
   cd android
   ./gradlew assembleRelease
   ```
3. **Production Signing:** Generate your own private keystore with `keytool` and configure `android/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Never commit your keystore or passwords to Git.
