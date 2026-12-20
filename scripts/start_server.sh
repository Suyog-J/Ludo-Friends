#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR/server"

if [ ! -f ".env" ]; then
  cp .env.example .env
  echo "Created server/.env from .env.example"
fi

echo "Syncing Python environment with uv..."
uv sync

echo "Starting Ludo Friends Online server on http://0.0.0.0:8000 ..."
exec uv run uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
