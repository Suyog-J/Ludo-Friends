$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$ServerDir = Join-Path $Root "server"

$NgrokCmd = Get-Command ngrok -ErrorAction SilentlyContinue
if ($NgrokCmd) {
    $NgrokExe = $NgrokCmd.Source
} elseif (Test-Path "$env:LOCALAPPDATA\ngrok\ngrok.exe") {
    $NgrokExe = "$env:LOCALAPPDATA\ngrok\ngrok.exe"
} else {
    throw "ngrok.exe not found on PATH or at $env:LOCALAPPDATA\ngrok\ngrok.exe"
}

$NgrokLog = Join-Path $env:TEMP "ludo_ngrok.log"
if (Test-Path $NgrokLog) { Remove-Item $NgrokLog -Force -ErrorAction SilentlyContinue }
Write-Host "Starting ngrok tunnel on port 8000 using $NgrokExe ..."
$NgrokProc = Start-Process -FilePath $NgrokExe -ArgumentList "http", "8000", "--log=$NgrokLog", "--log-format=logfmt" -PassThru -WindowStyle Hidden

try {
    $PublicUrl = $null
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Milliseconds 500
        if ($NgrokProc.HasExited) {
            $errText = if (Test-Path $NgrokLog) { (Get-Content $NgrokLog -Tail 20) -join "`n" } else { "no log output" }
            throw "ngrok exited early (code $($NgrokProc.ExitCode)):`n$errText"
        }
        try {
            $resp = Invoke-RestMethod -Uri "http://127.0.0.1:4040/api/tunnels" -TimeoutSec 2
            $httpsTunnel = $resp.tunnels | Where-Object { $_.proto -eq "https" } | Select-Object -First 1
            if ($httpsTunnel) {
                $PublicUrl = $httpsTunnel.public_url.TrimEnd("/")
                break
            }
        } catch {
            # Waiting for ngrok local API to come up
        }
    }

    if (-not $PublicUrl) {
        throw "Timed out waiting for ngrok HTTPS tunnel at http://127.0.0.1:4040/api/tunnels"
    }

    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Green
    Write-Host "  PUBLIC URL (paste into app Settings -> Backend URL):" -ForegroundColor Green
    Write-Host "  $PublicUrl" -ForegroundColor Yellow
    Write-Host "  Health check: $PublicUrl/health" -ForegroundColor Cyan
    Write-Host "============================================================" -ForegroundColor Green
    Write-Host ""

    Set-Location $ServerDir
    if (-not (Test-Path ".env")) {
        Copy-Item ".env.example" ".env"
    }
    $env:PUBLIC_BASE_URL = $PublicUrl
    uv sync
    uv run uvicorn app.main:app --host 0.0.0.0 --port 8000
} finally {
    if ($NgrokProc -and -not $NgrokProc.HasExited) {
        Write-Host "Stopping ngrok..."
        Stop-Process -Id $NgrokProc.Id -Force -ErrorAction SilentlyContinue
    }
}
