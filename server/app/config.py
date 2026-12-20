"""Configuration loaded from environment variables."""

from __future__ import annotations

import secrets
from functools import lru_cache
from typing import Literal

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_env: Literal["development", "staging", "production", "test"] = "development"
    host: str = "0.0.0.0"
    port: int = 8000
    database_url: str = "sqlite+aiosqlite:///./ludo_friends.db"
    redis_url: str = ""
    public_base_url: str = "http://localhost:8000"
    jwt_secret: str = Field(default_factory=lambda: secrets.token_urlsafe(48))
    allowed_origins: str = "*"

    # Gameplay & room policies
    room_ttl_minutes: int = 180
    finished_room_ttl_minutes: int = 60
    reconnect_grace_seconds: int = 120
    ws_heartbeat_interval_seconds: int = 20
    ws_heartbeat_timeout_seconds: int = 60
    max_rooms: int = 500
    max_chat_length: int = 200
    chat_rate_limit_per_10s: int = 8
    action_rate_limit_per_2s: int = 10
    android_app_package: str = "com.ludofriends.online"
    android_apk_download_url: str = ""

    @model_validator(mode="after")
    def validate_production_settings(self) -> "Settings":
        if self.app_env == "production":
            if len(self.jwt_secret) < 32 or self.jwt_secret.startswith("change-me"):
                raise ValueError("JWT_SECRET must be a strong random string (>=32 chars) in production")
            if self.public_base_url.startswith("http://localhost"):
                raise ValueError("PUBLIC_BASE_URL must be set to your public HTTPS URL in production")
        return self

    @property
    def cors_origins(self) -> list[str]:
        raw = self.allowed_origins.strip()
        if not raw or raw == "*":
            return ["*"]
        return [item.strip() for item in raw.split(",") if item.strip()]


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
