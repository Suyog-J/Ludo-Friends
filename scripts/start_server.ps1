$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location (Join-Path $Root "server")

if (-not (Test-Path ".env")) {
    Copy-Item ".env.example" ".env"
    Write-Host "Created server/.env from .env.example"
}

Write-Host "Syncing Python environment with uv..."
uv sync

Write-Host "Starting Ludo Friends Online server on http://0.0.0.0:8000 ..."
uv run uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
