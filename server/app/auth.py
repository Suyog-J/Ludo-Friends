"""Lightweight guest identity & HMAC-SHA256 session tokens."""

from __future__ import annotations

import base64
import hashlib
import hmac
import json
import secrets
import time
from typing import Any

from app.config import get_settings


def _b64encode(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def _b64decode(data: str) -> bytes:
    padding = "=" * (-len(data) % 4)
    return base64.urlsafe_b64decode(data + padding)


def hash_token(raw_token: str) -> str:
    return hashlib.sha256(raw_token.encode("utf-8")).hexdigest()


def generate_player_id() -> str:
    return f"p_{secrets.token_hex(8)}"


def create_session_token(player_id: str, expires_in_seconds: int = 60 * 60 * 24 * 30) -> str:
    """Issue a signed URL-safe session token (no external JWT dependency required)."""
    settings = get_settings()
    payload = {
        "sub": player_id,
        "iat": int(time.time()),
        "exp": int(time.time()) + expires_in_seconds,
        "jti": secrets.token_hex(8),
    }
    header_b64 = _b64encode(json.dumps({"alg": "HS256", "typ": "LFOT"}, separators=(",", ":")).encode())
    payload_b64 = _b64encode(json.dumps(payload, separators=(",", ":")).encode())
    signing_input = f"{header_b64}.{payload_b64}".encode("ascii")
    sig = hmac.new(settings.jwt_secret.encode("utf-8"), signing_input, hashlib.sha256).digest()
    return f"{header_b64}.{payload_b64}.{_b64encode(sig)}"


def verify_session_token(token: str) -> dict[str, Any] | None:
    """Verify signature and expiration; return payload dict or None."""
    if not token or token.count(".") != 2:
        return None
    settings = get_settings()
    header_b64, payload_b64, sig_b64 = token.split(".")
    signing_input = f"{header_b64}.{payload_b64}".encode("ascii")
    expected_sig = hmac.new(settings.jwt_secret.encode("utf-8"), signing_input, hashlib.sha256).digest()
    try:
        actual_sig = _b64decode(sig_b64)
        if not hmac.compare_digest(actual_sig, expected_sig):
            return None
        payload = json.loads(_b64decode(payload_b64).decode("utf-8"))
    except Exception:
        return None
    if not isinstance(payload, dict) or "sub" not in payload or "exp" not in payload:
        return None
    if int(payload["exp"]) < int(time.time()):
        return None
    return payload
