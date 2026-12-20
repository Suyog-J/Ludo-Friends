"""Optional Redis coordination hook for horizontal scaling."""

from __future__ import annotations

import logging

logger = logging.getLogger(__name__)


class RedisCoordinator:
    def __init__(self, redis_url: str) -> None:
        self.redis_url = redis_url.strip()
        self._client = None

    @property
    def enabled(self) -> bool:
        return bool(self._client)

    async def connect(self) -> None:
        if not self.redis_url:
            return
        try:
            import redis.asyncio as aioredis

            client = aioredis.from_url(self.redis_url, encoding="utf-8", decode_responses=True)
            await client.ping()
            self._client = client
            logger.info("Redis coordinator connected")
        except Exception as exc:
            logger.warning("Redis unavailable (%s); continuing with in-memory room manager", exc)
            self._client = None

    async def set_room_owner(self, room_code: str, instance_id: str, ttl_seconds: int = 10800) -> None:
        if self._client is None:
            return
        try:
            await self._client.set(f"ludo:room:{room_code}", instance_id, ex=ttl_seconds)
        except Exception:
            pass

    async def delete_room_owner(self, room_code: str) -> None:
        if self._client is None:
            return
        try:
            await self._client.delete(f"ludo:room:{room_code}")
        except Exception:
            pass

    async def close(self) -> None:
        if self._client is not None:
            await self._client.aclose()
            self._client = None
