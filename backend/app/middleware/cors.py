from __future__ import annotations

from dataclasses import dataclass

from app.core.config import BackendSettings
from app.core.errors import ForbiddenError


@dataclass(frozen=True)
class CorsDecision:
    allowed: bool
    origin: str | None
    headers: dict[str, str]


class CorsPolicy:
    """
    Strict allowlist CORS policy.
    Never emits `Access-Control-Allow-Origin: *` on authenticated API endpoints.
    Mobile clients (OkHttp/Retrofit) omit Origin and are permitted without wildcard headers.
    """

    ALLOWED_METHODS = "GET, POST, OPTIONS"
    ALLOWED_HEADERS = "Authorization, Content-Type, X-Firebase-AppCheck, X-Request-Id"

    def __init__(self, settings: BackendSettings) -> None:
        self._allowed = {
            origin.strip().rstrip("/")
            for origin in settings.cors_allowed_origins
            if origin.strip() and origin.strip() != "*"
        }

    def evaluate(self, origin: str | None, enforce_origin: bool = True) -> CorsDecision:
        if not origin or not origin.strip():
            return CorsDecision(allowed=True, origin=None, headers={"Vary": "Origin"})

        normalized = origin.strip().rstrip("/")
        if normalized in self._allowed:
            return CorsDecision(
                allowed=True,
                origin=normalized,
                headers={
                    "Access-Control-Allow-Origin": normalized,
                    "Access-Control-Allow-Credentials": "true",
                    "Access-Control-Allow-Methods": self.ALLOWED_METHODS,
                    "Access-Control-Allow-Headers": self.ALLOWED_HEADERS,
                    "Vary": "Origin",
                },
            )

        if enforce_origin:
            raise ForbiddenError("CORS_ORIGIN_DENIED", "Origin is not allowed by CORS policy.")
        return CorsDecision(allowed=False, origin=normalized, headers={"Vary": "Origin"})
