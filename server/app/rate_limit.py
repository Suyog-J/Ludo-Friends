"""Simple in-memory sliding-window rate limiter for actions, chat, and HTTP endpoints."""

from __future__ import annotations

import time
from collections import defaultdict, deque


class SlidingWindowRateLimiter:
    def __init__(self) -> None:
        self._buckets: dict[str, deque[float]] = defaultdict(deque)

    def allow(self, key: str, max_events: int, window_seconds: float) -> bool:
        now = time.monotonic()
        cutoff = now - window_seconds
        dq = self._buckets[key]
        while dq and dq[0] <= cutoff:
            dq.popleft()
        if len(dq) >= max_events:
            return False
        dq.append(now)
        return True

    def clear_prefix(self, prefix: str) -> None:
        stale = [k for k in self._buckets if k.startswith(prefix)]
        for k in stale:
            del self._buckets[k]
