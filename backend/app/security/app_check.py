from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Protocol

from app.core.errors import ForbiddenError, ServiceUnavailableError, UnauthorizedError


@dataclass(frozen=True)
class AppCheckVerificationOutcome:
    verified: bool
    enforced: bool
    mode: str
    app_id: str | None = None
    reason: str = ""


class AppCheckVerifier(Protocol):
    def mode(self) -> str:
        ...

    def is_ready(self) -> tuple[bool, str]:
        ...

    def verify_header(self, app_check_token: str | None) -> AppCheckVerificationOutcome:
        ...


class FirebaseAdminAppCheckVerifier:
    """
    App Check verification strategy using official `firebase_admin.app_check.verify_token`.

    - `required`: Fail closed (HTTP 401/403/503) whenever token is missing, invalid, or SDK is unavailable.
    - `optional`: Verifies if `firebase-admin` + token are present, records unverified status without
      pretending App Check passed when omitted in pre-production staging.
    - `disabled`: Explicit local-test-only bypass; clearly surfaced in `/ready` diagnostics.
    """

    VALID_MODES = {"required", "optional", "disabled"}

    def __init__(self, enforcement_mode: str = "required") -> None:
        normalized = (enforcement_mode or "required").strip().lower()
        self._mode = normalized if normalized in self.VALID_MODES else "required"
        self._app_check_module: Any = None
        self._sdk_error: str | None = None
        self._init_sdk()

    def _init_sdk(self) -> None:
        try:
            import firebase_admin  # type: ignore
            from firebase_admin import app_check  # type: ignore

            if firebase_admin._apps:  # noqa: SLF001
                self._app_check_module = app_check
            else:
                self._sdk_error = "Firebase Admin app is not initialized for App Check."
        except Exception as exc:
            self._sdk_error = f"{type(exc).__name__}: firebase_admin.app_check unavailable"

    def mode(self) -> str:
        return self._mode

    def is_ready(self) -> tuple[bool, str]:
        if self._mode == "disabled":
            return True, "app_check_disabled_for_local_dev"
        if self._app_check_module is None:
            return False, self._sdk_error or "firebase_admin.app_check unavailable"
        return True, f"app_check_{self._mode}_ready"

    def verify_header(self, app_check_token: str | None) -> AppCheckVerificationOutcome:
        token = (app_check_token or "").strip()
        if self._mode == "disabled":
            return AppCheckVerificationOutcome(
                verified=False,
                enforced=False,
                mode="disabled",
                reason="App Check enforcement disabled in local config; ID token auth does not verify App Check.",
            )

        if not token:
            if self._mode == "required":
                raise UnauthorizedError(
                    "APP_CHECK_REQUIRED",
                    "Missing X-Firebase-AppCheck attestation token.",
                )
            return AppCheckVerificationOutcome(
                verified=False,
                enforced=False,
                mode="optional",
                reason="No App Check header provided in optional staging mode.",
            )

        if self._app_check_module is None:
            if self._mode == "required":
                raise ServiceUnavailableError(
                    "APP_CHECK_VERIFIER_UNAVAILABLE",
                    "App Check verification is required but unavailable in this environment.",
                    retryable=False,
                )
            return AppCheckVerificationOutcome(
                verified=False,
                enforced=False,
                mode="optional",
                reason=self._sdk_error or "App Check SDK unavailable.",
            )

        try:
            claims = self._app_check_module.verify_token(token)
        except Exception as exc:
            if self._mode == "required":
                raise ForbiddenError(
                    "APP_CHECK_INVALID",
                    "Firebase App Check attestation token is invalid or expired.",
                ) from exc
            return AppCheckVerificationOutcome(
                verified=False,
                enforced=False,
                mode="optional",
                reason="App Check token rejected in optional staging mode.",
            )

        app_id = str(claims.get("app_id") or claims.get("sub") or "").strip() or None
        return AppCheckVerificationOutcome(
            verified=True,
            enforced=(self._mode == "required"),
            mode=self._mode,
            app_id=app_id,
            reason="Verified via Firebase Admin App Check SDK.",
        )
