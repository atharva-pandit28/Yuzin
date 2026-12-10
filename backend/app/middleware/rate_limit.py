from __future__ import annotations

import time
from typing import Callable

from app.storage.interfaces import RateLimitStore
from app.storage.memory_store import InMemoryRateLimitStore


class SlidingWindowRateLimiter:
    """
    Delegates per-user UID and per-IP rate limiting to a configured `RateLimitStore`.
    Uses shared UTC epoch time (`time.time`) so multi-process/multi-instance stores
    evaluate aligned sliding windows. Fails closed if the underlying store fails.
    """

    def __init__(
        self,
        user_limit: int,
        user_window_seconds: int,
        ip_limit: int,
        ip_window_seconds: int,
        clock_fn: Callable[[], float] = time.time,
        store: RateLimitStore | None = None,
    ) -> None:
        self._user_limit = max(1, int(user_limit))
        self._user_window = max(1, int(user_window_seconds))
        self._ip_limit = max(1, int(ip_limit))
        self._ip_window = max(1, int(ip_window_seconds))
        self._clock = clock_fn
        self._store: RateLimitStore = store or InMemoryRateLimitStore()

    def is_ready(self) -> tuple[bool, str]:
        return self._store.is_ready()

    def check_ip(self, client_ip: str | None) -> None:
        self._store.check_and_increment(
            scope="ip",
            key=client_ip or "unknown",
            limit=self._ip_limit,
            window_seconds=self._ip_window,
            now_seconds=self._clock(),
        )

    def check_user(self, uid: str) -> None:
        key = uid.strip()
        if not key:
            return
        self._store.check_and_increment(
            scope="user",
            key=key,
            limit=self._user_limit,
            window_seconds=self._user_window,
            now_seconds=self._clock(),
        )
