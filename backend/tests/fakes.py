from __future__ import annotations

import base64
from dataclasses import dataclass
import json
import os
import re
import subprocess
import tempfile
import threading
import time
from typing import Iterator

from app.core.config import BackendSettings
from app.core.errors import ForbiddenError, ServiceUnavailableError, UnauthorizedError
from app.providers.base import (
    AiProviderAdapter,
    NormalizedProviderRequest,
    NormalizedProviderResponse,
    NormalizedProviderUsage,
    NormalizedStreamChunk,
    ProviderAdapterError,
    ProviderCapabilities,
)
from app.security.app_check import AppCheckVerificationOutcome
from app.security.firebase_auth import RsaPublicKey, Rs256JwtTokenVerifier


def b64url_encode(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


@dataclass(frozen=True)
class EphemeralRsaSigner:
    kid: str
    private_pem: bytes
    public_key: RsaPublicKey

    @classmethod
    def generate(cls, kid: str = "test-kid-1") -> "EphemeralRsaSigner":
        with tempfile.TemporaryDirectory() as tmpdir:
            priv_path = os.path.join(tmpdir, "key.pem")
            subprocess.run(
                ["openssl", "genrsa", "-out", priv_path, "2048"],
                check=True,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            with open(priv_path, "rb") as f:
                private_pem = f.read()
            mod_out = subprocess.check_output(
                ["openssl", "rsa", "-in", priv_path, "-modulus", "-noout"],
                stderr=subprocess.DEVNULL,
            ).decode("ascii")
            mod_hex = mod_out.strip().split("=", 1)[1]
            n = int(mod_hex, 16)
            text_out = subprocess.check_output(
                ["openssl", "rsa", "-in", priv_path, "-text", "-noout"],
                stderr=subprocess.DEVNULL,
            ).decode("ascii")
            exp_match = re.search(r"publicExponent:\s+(\d+)", text_out)
            e = int(exp_match.group(1)) if exp_match else 65537
            return cls(kid=kid, private_pem=private_pem, public_key=RsaPublicKey(n=n, e=e))

    def sign_jwt(
        self,
        *,
        project_id: str = "gen-lang-client-0148336519",
        uid: str = "uid-alice-1",
        alg: str = "RS256",
        kid: str | None = None,
        issuer: str | None = None,
        audience: str | None = None,
        issued_at: int | None = None,
        expires_at: int | None = None,
        auth_time: int | None = None,
        email: str | None = "alice@example.com",
        sign_in_provider: str = "google.com",
    ) -> str:
        now = int(time.time())
        iat = now if issued_at is None else issued_at
        exp = now + 3600 if expires_at is None else expires_at
        header = {"alg": alg, "typ": "JWT", "kid": kid or self.kid}
        payload = {
            "iss": issuer or f"https://securetoken.google.com/{project_id}",
            "aud": audience or project_id,
            "sub": uid,
            "user_id": uid,
            "iat": iat,
            "exp": exp,
            "auth_time": auth_time if auth_time is not None else iat,
            "email": email,
            "email_verified": True,
            "firebase": {"sign_in_provider": sign_in_provider},
        }
        header_b64 = b64url_encode(json.dumps(header, separators=(",", ":")).encode("utf-8"))
        payload_b64 = b64url_encode(json.dumps(payload, separators=(",", ":")).encode("utf-8"))
        signing_input = f"{header_b64}.{payload_b64}".encode("ascii")

        if alg == "none":
            return f"{header_b64}.{payload_b64}."

        with tempfile.NamedTemporaryFile(delete=False) as tf:
            tf.write(self.private_pem)
            key_path = tf.name
        try:
            sig = subprocess.check_output(
                ["openssl", "dgst", "-sha256", "-sign", key_path],
                input=signing_input,
                stderr=subprocess.DEVNULL,
            )
        finally:
            os.unlink(key_path)
        return f"{header_b64}.{payload_b64}.{b64url_encode(sig)}"


SHARED_RSA_SIGNER = EphemeralRsaSigner.generate("yuzin-phase29-test-kid")
SECONDARY_RSA_SIGNER = EphemeralRsaSigner.generate("yuzin-phase29-other-kid")


def make_test_verifier(
    *,
    project_id: str = "gen-lang-client-0148336519",
    revoked_uids: set[str] | None = None,
    clock_fn=time.time,
) -> Rs256JwtTokenVerifier:
    revoked = set(revoked_uids or set())
    return Rs256JwtTokenVerifier(
        project_id=project_id,
        public_keys_by_kid={SHARED_RSA_SIGNER.kid: SHARED_RSA_SIGNER.public_key},
        clock_fn=clock_fn,
        revoked_uids_fn=(lambda uid, _auth_time: uid in revoked),
    )


class FakeAppCheckVerifier:
    def __init__(
        self,
        *,
        mode: str = "required",
        valid_tokens: set[str] | None = None,
        ready: bool = True,
    ) -> None:
        self._mode = mode
        self._valid = set(valid_tokens or {"valid-appcheck-token"})
        self._ready = ready

    def mode(self) -> str:
        return self._mode

    def is_ready(self) -> tuple[bool, str]:
        return (self._ready, f"fake_app_check_{self._mode}" if self._ready else "sdk_unavailable")

    def verify_header(self, app_check_token: str | None) -> AppCheckVerificationOutcome:
        token = (app_check_token or "").strip()
        if self._mode == "disabled":
            return AppCheckVerificationOutcome(
                verified=False,
                enforced=False,
                mode="disabled",
                reason="disabled_in_test",
            )
        if not token:
            if self._mode == "required":
                raise UnauthorizedError("APP_CHECK_REQUIRED", "Missing X-Firebase-AppCheck attestation token.")
            return AppCheckVerificationOutcome(verified=False, enforced=False, mode="optional", reason="omitted")
        if not self._ready:
            if self._mode == "required":
                raise ServiceUnavailableError("APP_CHECK_VERIFIER_UNAVAILABLE", "App Check unavailable.")
            return AppCheckVerificationOutcome(verified=False, enforced=False, mode="optional", reason="unavailable")
        if token not in self._valid:
            if self._mode == "required":
                raise ForbiddenError("APP_CHECK_INVALID", "Firebase App Check attestation token is invalid.")
            return AppCheckVerificationOutcome(verified=False, enforced=False, mode="optional", reason="invalid")
        return AppCheckVerificationOutcome(
            verified=True,
            enforced=(self._mode == "required"),
            mode=self._mode,
            app_id="1:519376884017:android:test",
            reason="verified",
        )


class StubProviderAdapter(AiProviderAdapter):
    def __init__(
        self,
        provider_id: str = "stub_ai",
        model_id: str = "stub-model-v1",
        configured: bool = True,
        report_tokens: bool = True,
        reply_prefix: str = "Reply:",
    ) -> None:
        self._caps = ProviderCapabilities(
            provider_id=provider_id,
            display_name="Stub Provider",
            supports_text_generation=True,
            supports_streaming=True,
            supports_tool_calling=False,
            supports_structured_output=False,
            supports_usage_reporting=report_tokens,
            max_context_window=16_384,
            default_model_id=model_id,
            supported_models=(model_id,),
        )
        self._configured = configured
        self._report_tokens = report_tokens
        self._reply_prefix = reply_prefix
        self.calls: list[NormalizedProviderRequest] = []
        self._lock = threading.Lock()

    @property
    def capabilities(self) -> ProviderCapabilities:
        return self._caps

    def is_configured(self) -> tuple[bool, str]:
        return (self._configured, "ready" if self._configured else "missing_stub_key")

    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        with self._lock:
            self.calls.append(request)
        chosen_model = request.model_id or self._caps.default_model_id
        usage = (
            NormalizedProviderUsage(
                prompt_tokens=max(1, len(request.message.split()) * 2),
                completion_tokens=6,
                total_tokens=max(1, len(request.message.split()) * 2) + 6,
                tokens_reported_by_provider=True,
            )
            if self._report_tokens
            else NormalizedProviderUsage(tokens_reported_by_provider=False)
        )
        return NormalizedProviderResponse(
            content=f"{self._reply_prefix} {request.message}",
            provider_id=self._caps.provider_id,
            model_id=chosen_model,
            finish_reason="stop",
            usage=usage,
        )

    def stream(self, request: NormalizedProviderRequest) -> Iterator[NormalizedStreamChunk]:
        chosen_model = request.model_id or self._caps.default_model_id
        yield NormalizedStreamChunk(delta_text=f"{self._reply_prefix} ", model_id=chosen_model, is_final=False)
        yield NormalizedStreamChunk(
            delta_text=request.message,
            model_id=chosen_model,
            is_final=True,
            finish_reason="stop",
            usage=NormalizedProviderUsage(prompt_tokens=4, completion_tokens=4, total_tokens=8, tokens_reported_by_provider=True),
        )


class FailingProviderAdapter(AiProviderAdapter):
    def __init__(
        self,
        provider_id: str = "failing_ai",
        failures_before_success: int = 10,
        retryable: bool = True,
        leaked_secret: str = "",
        http_status: int = 502,
    ) -> None:
        self._caps = ProviderCapabilities(
            provider_id=provider_id,
            display_name="Failing Provider",
            default_model_id="failing-v1",
            supported_models=("failing-v1",),
        )
        self._failures_before_success = failures_before_success
        self._retryable = retryable
        self._leaked_secret = leaked_secret
        self._http_status = http_status
        self.attempts = 0

    @property
    def capabilities(self) -> ProviderCapabilities:
        return self._caps

    def is_configured(self) -> tuple[bool, str]:
        return True, "ready"

    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        self.attempts += 1
        if self.attempts <= self._failures_before_success:
            msg = f"Upstream error with secret gsk_{self._leaked_secret}" if self._leaked_secret else "Upstream transient failure"
            raise ProviderAdapterError(
                code="UPSTREAM_TRANSIENT_ERROR" if self._retryable else "UPSTREAM_FATAL_ERROR",
                safe_message=msg,
                http_status=self._http_status,
                retryable=self._retryable,
                category="upstream_timeout_or_5xx" if self._retryable else "upstream_4xx",
            )
        return NormalizedProviderResponse(
            content="Recovered after retry",
            provider_id=self._caps.provider_id,
            model_id="failing-v1",
            usage=NormalizedProviderUsage(prompt_tokens=3, completion_tokens=3, total_tokens=6, tokens_reported_by_provider=True),
        )


class SlowProviderAdapter(AiProviderAdapter):
    def __init__(self, sleep_seconds: float = 0.5) -> None:
        self._caps = ProviderCapabilities(
            provider_id="slow_ai",
            display_name="Slow Provider",
            default_model_id="slow-v1",
            supported_models=("slow-v1",),
        )
        self._sleep = sleep_seconds
        self.attempts = 0

    @property
    def capabilities(self) -> ProviderCapabilities:
        return self._caps

    def is_configured(self) -> tuple[bool, str]:
        return True, "ready"

    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        self.attempts += 1
        time.sleep(self._sleep)
        return NormalizedProviderResponse(
            content="Too late",
            provider_id="slow_ai",
            model_id="slow-v1",
        )


def test_settings(**overrides) -> BackendSettings:
    base = dict(
        environment="development",
        require_https=False,
        app_check_enforcement="required",
        cors_allowed_origins=("https://yuzin.app", "https://studio.yuzin.app"),
        user_rate_limit_requests=30,
        user_rate_limit_window_seconds=60,
        ip_rate_limit_requests=60,
        ip_rate_limit_window_seconds=60,
        daily_user_request_limit=250,
        monthly_user_request_limit=5_000,
        daily_user_token_limit=120_000,
        monthly_user_token_limit=2_000_000,
        max_provider_retries=1,
        request_timeout_seconds=5.0,
    )
    base.update(overrides)
    return BackendSettings(**base)


test_settings.__test__ = False  # type: ignore[attr-defined]


def valid_generate_payload(
    *,
    conversation_id: str = "conv-1",
    request_id: str = "req-1",
    message: str = "Hello Yuzin",
    **extra,
) -> bytes:
    payload = {
        "contract_version": "v1",
        "conversation_id": conversation_id,
        "request_id": request_id,
        "message": message,
        "history": [],
    }
    payload.update(extra)
    return json.dumps(payload).encode("utf-8")
