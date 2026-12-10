from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass
class YuzinBackendError(Exception):
    status_code: int
    code: str
    message: str
    retryable: bool = False
    headers: dict[str, str] = field(default_factory=dict)
    details: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self) -> None:
        super().__init__(self.message)


class BadRequestError(YuzinBackendError):
    def __init__(self, code: str, message: str, details: dict[str, Any] | None = None) -> None:
        super().__init__(
            status_code=400,
            code=code,
            message=message,
            retryable=False,
            details=details or {},
        )


class UnauthorizedError(YuzinBackendError):
    def __init__(self, code: str, message: str) -> None:
        super().__init__(
            status_code=401,
            code=code,
            message=message,
            retryable=False,
            headers={"WWW-Authenticate": "Bearer"},
        )


class ForbiddenError(YuzinBackendError):
    def __init__(self, code: str, message: str) -> None:
        super().__init__(status_code=403, code=code, message=message, retryable=False)


class NotFoundError(YuzinBackendError):
    def __init__(self, code: str, message: str) -> None:
        super().__init__(status_code=404, code=code, message=message, retryable=False)


class PayloadTooLargeError(YuzinBackendError):
    def __init__(self, message: str) -> None:
        super().__init__(
            status_code=413,
            code="PAYLOAD_TOO_LARGE",
            message=message,
            retryable=False,
        )


class RateLimitError(YuzinBackendError):
    def __init__(self, message: str, retry_after_seconds: int) -> None:
        safe_retry = max(1, int(retry_after_seconds))
        super().__init__(
            status_code=429,
            code="RATE_LIMIT_EXCEEDED",
            message=message,
            retryable=True,
            headers={"Retry-After": str(safe_retry)},
            details={"retry_after_seconds": safe_retry},
        )


class QuotaExceededError(YuzinBackendError):
    def __init__(self, message: str) -> None:
        super().__init__(
            status_code=429,
            code="USER_QUOTA_EXCEEDED",
            message=message,
            retryable=False,
        )


class ConflictError(YuzinBackendError):
    def __init__(self, code: str, message: str, retryable: bool = True) -> None:
        super().__init__(
            status_code=409,
            code=code,
            message=message,
            retryable=retryable,
        )


class ServiceUnavailableError(YuzinBackendError):
    def __init__(self, code: str, message: str, retryable: bool = True) -> None:
        super().__init__(
            status_code=503,
            code=code,
            message=message,
            retryable=retryable,
        )


class StorageUnavailableError(YuzinBackendError):
    def __init__(
        self,
        message: str = "Persistent security storage is unavailable.",
        code: str = "STORAGE_UNAVAILABLE",
        retryable: bool = True,
    ) -> None:
        super().__init__(
            status_code=503,
            code=code,
            message=message,
            retryable=retryable,
        )


class TimeoutErrorResponse(YuzinBackendError):
    def __init__(
        self,
        message: str = "Upstream AI request exceeded timeout.",
        headers: dict[str, str] | None = None,
    ) -> None:
        super().__init__(
            status_code=504,
            code="PROVIDER_TIMEOUT",
            message=message,
            retryable=True,
            headers=dict(headers or {}),
        )


class ProviderFailureError(YuzinBackendError):
    def __init__(
        self,
        code: str = "PROVIDER_UNAVAILABLE",
        message: str = "The selected AI provider could not complete the request.",
        status_code: int = 502,
        retryable: bool = True,
        headers: dict[str, str] | None = None,
    ) -> None:
        super().__init__(
            status_code=status_code,
            code=code,
            message=message,
            retryable=retryable,
            headers=dict(headers or {}),
        )
