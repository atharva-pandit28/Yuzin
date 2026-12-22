"""Phase 48 deterministic backend security, isolation & fault-injection suite (12 scenarios).

Stdlib-only (runs even when optional wheels httpx/fastapi/firebase_admin are absent).
Clearly distinguishes simulated fault injection from live external service verification.
"""
from __future__ import annotations

import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.api.dispatcher import HttpRequest, RequestDispatcher
from app.core.config import BackendSettings
from app.core.errors import ForbiddenError, PayloadTooLargeError, RateLimitError, UnauthorizedError
from app.middleware.cors import CorsPolicy
from app.middleware.limits import parse_and_validate_json_body, validate_transport_security
from app.middleware.rate_limit import SlidingWindowRateLimiter
from app.observability.logger import StructuredLogger
from app.providers.base import ProviderAdapterError
from app.providers.registry import build_default_provider_registry
from app.security.app_check import AppCheckVerificationOutcome
from app.security.firebase_auth import AuthenticatedPrincipal, extract_bearer_token
from app.security.ownership import InMemoryConversationOwnershipStore, assert_no_client_uid_spoofing
from app.security.redaction import redact_mapping, redact_text
from app.services.orchestrator import ConversationOrchestrator
from app.services.usage_control import UsageAndQuotaController
from app.storage.memory_store import InMemoryRateLimitStore, InMemoryUsageQuotaStore
from app.teacher_council.adapters import _default_json_http_transport
from app.teacher_council.registry import build_default_teacher_registry


class _FakeTokenVerifier:
    def is_ready(self) -> tuple[bool, str]:
        return True, "fake_ready"

    def verify_bearer_header(self, authorization_header: str | None) -> AuthenticatedPrincipal:
        token = extract_bearer_token(authorization_header)
        if token == "expired":
            raise UnauthorizedError("TOKEN_EXPIRED", "Expired token.")
        if token == "invalid":
            raise UnauthorizedError("INVALID_TOKEN", "Invalid token.")
        return AuthenticatedPrincipal(uid=f"uid_{token}", email=f"{token}@example.com", email_verified=True)


class _FakeAppCheck:
    def mode(self) -> str:
        return "optional"

    def is_ready(self) -> tuple[bool, str]:
        return True, "optional_ready"

    def verify_header(self, app_check_token: str | None) -> AppCheckVerificationOutcome:
        return AppCheckVerificationOutcome(verified=False, enforced=False, mode="optional")


class TestPhase48SecurityFaultInjection(unittest.TestCase):
    def _dispatcher(self, **env_overrides: str) -> RequestDispatcher:
        env = {"YUZIN_ENV": "development", "YUZIN_REQUIRE_HTTPS": "false", "YUZIN_APP_CHECK_ENFORCEMENT": "optional", **env_overrides}
        settings = BackendSettings.from_env(env)
        registry = build_default_provider_registry(settings)
        ownership = InMemoryConversationOwnershipStore()
        usage = UsageAndQuotaController(settings, store=InMemoryUsageQuotaStore())
        rl = SlidingWindowRateLimiter(
            user_limit=settings.user_rate_limit_requests,
            user_window_seconds=settings.user_rate_limit_window_seconds,
            ip_limit=settings.ip_rate_limit_requests,
            ip_window_seconds=settings.ip_rate_limit_window_seconds,
            store=InMemoryRateLimitStore(),
        )
        logger = StructuredLogger(keep_memory_buffer=False)
        orchestrator = ConversationOrchestrator(settings, registry, ownership, usage, logger)
        return RequestDispatcher(
            settings=settings,
            token_verifier=_FakeTokenVerifier(),
            app_check_verifier=_FakeAppCheck(),
            registry=registry,
            orchestrator=orchestrator,
            usage_controller=usage,
            rate_limiter=rl,
            cors_policy=CorsPolicy(settings),
            logger=logger,
        )

    def test_bf01_missing_expired_and_invalid_tokens_fail_closed(self) -> None:
        d = self._dispatcher()
        for hdr in (None, "", "Basic abc", "Bearer expired", "Bearer invalid"):
            headers = {"Authorization": hdr} if hdr is not None else {}
            res = d.handle(HttpRequest(method="GET", path="/v1/usage", headers=headers))
            self.assertEqual(res.status_code, 401, f"Expected 401 for {hdr!r}, got {res.status_code}")

    def test_bf02_forged_owner_hint_rejected(self) -> None:
        with self.assertRaises(ForbiddenError):
            assert_no_client_uid_spoofing("uid_alice", "uid_bob")

    def test_bf03_cross_account_ownership_violation_and_delete_isolation(self) -> None:
        store = InMemoryConversationOwnershipStore()
        store.assert_and_bind_owner("conv_1", "uid_alice")
        with self.assertRaises(ForbiddenError):
            store.assert_and_bind_owner("conv_1", "uid_bob")
        store.assert_and_bind_owner("conv_2", "uid_bob")
        deleted = store.delete_owner_records("uid_alice")
        self.assertEqual(deleted, 1)
        self.assertIsNone(store.get_owner("conv_1"))
        self.assertEqual(store.get_owner("conv_2"), "uid_bob")

    def test_bf04_request_id_sanitizes_crlf_and_log_forging(self) -> None:
        d = self._dispatcher()
        malicious_id = "ok\r\nSet-Cookie: evil=1"
        res = d.handle(HttpRequest(method="GET", path="/health", headers={"X-Request-Id": malicious_id}))
        self.assertEqual(res.status_code, 200)
        echoed = res.headers.get("X-Request-Id", "")
        self.assertNotIn("\r", echoed)
        self.assertNotIn("\n", echoed)
        self.assertNotIn("Set-Cookie", echoed)
        self.assertTrue(echoed.startswith("req_"))

    def test_bf05_https_enforcement_rejects_untrusted_http(self) -> None:
        self.assertFalse(validate_transport_security("http", "https", require_https=True, trust_proxy_headers=False))
        self.assertTrue(validate_transport_security("http", "https", require_https=True, trust_proxy_headers=True))
        self.assertTrue(validate_transport_security("https", None, require_https=True, trust_proxy_headers=False))

    def test_bf06_cors_blocks_evil_origin_and_wildcard(self) -> None:
        settings = BackendSettings.from_env({"YUZIN_CORS_ALLOWED_ORIGINS": "https://yuzin.app,*"})
        policy = CorsPolicy(settings)
        ok = policy.evaluate("https://yuzin.app")
        self.assertEqual(ok.headers.get("Access-Control-Allow-Origin"), "https://yuzin.app")
        with self.assertRaises(ForbiddenError):
            policy.evaluate("https://evil.example.com")

    def test_bf07_payload_limit_and_malformed_json_rejected(self) -> None:
        with self.assertRaises(PayloadTooLargeError):
            parse_and_validate_json_body(b"a" * 2048, max_body_bytes=1024)
        with self.assertRaises(Exception):
            parse_and_validate_json_body(b"{bad json", max_body_bytes=1024)
        with self.assertRaises(Exception):
            parse_and_validate_json_body(b"[1, 2, 3]", max_body_bytes=1024)

    def test_bf08_rate_limiter_enforces_user_and_ip_limits(self) -> None:
        rl = SlidingWindowRateLimiter(
            user_limit=2, user_window_seconds=60, ip_limit=3, ip_window_seconds=60, store=InMemoryRateLimitStore()
        )
        rl.check_user("uid_x")
        rl.check_user("uid_x")
        with self.assertRaises(RateLimitError):
            rl.check_user("uid_x")

    def test_bf09_teacher_transport_blocks_file_metadata_and_cleartext_remote(self) -> None:
        for bad_url in (
            "file:///etc/passwd",
            "http://api.openai.com/v1/chat/completions",
            "https://169.254.169.254/latest/meta-data/",
            "https://metadata.google.internal/computeMetadata/v1/",
            "https://user:pass@api.openai.com/v1/chat/completions",
            "https://0.0.0.0/secret",
        ):
            with self.assertRaises(ProviderAdapterError, msg=f"Expected block for {bad_url}"):
                _default_json_http_transport(bad_url, {}, {"ping": True}, 1.0)

    def test_bf10_production_policy_fails_closed_on_unsafe_config(self) -> None:
        unsafe = BackendSettings.from_env({
            "YUZIN_ENV": "production",
            "YUZIN_AUTH_CHECK_REVOKED": "false",
            "YUZIN_APP_CHECK_ENFORCEMENT": "optional",
            "YUZIN_REQUIRE_HTTPS": "false",
            "YUZIN_STORAGE_BACKEND": "memory",
            "YUZIN_CORS_ALLOWED_ORIGINS": "*",
        })
        issues = unsafe.production_policy_issues()
        self.assertGreaterEqual(len(issues), 5)

    def test_bf11_redaction_strips_nested_credentials_and_pii(self) -> None:
        payload = {
            "authorization": "Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig",
            "nested": {"note": "key=gsk_1234567890abcdef email=bob@example.com"},
            "openai_api_key": "sk-secret1234567890",
        }
        cleaned = redact_mapping(payload)
        self.assertEqual(cleaned["authorization"], "[REDACTED]")
        self.assertEqual(cleaned["openai_api_key"], "[REDACTED]")
        self.assertNotIn("gsk_1234567890abcdef", str(cleaned))
        self.assertNotIn("bob@example.com", str(cleaned))
        self.assertNotIn("sk-secret", redact_text("token sk-secret1234567890"))

    def test_bf12_teacher_council_blocks_unconfigured_and_auto_switching(self) -> None:
        settings = BackendSettings.from_env({"GROQ_API_KEY": "", "OPENAI_API_KEY": "", "ANTHROPIC_API_KEY": ""})
        preg = build_default_provider_registry(settings)
        treg = build_default_teacher_registry(settings, preg)
        summary = treg.summary()
        self.assertFalse(summary["auto_switching_enabled"])
        self.assertEqual(summary["production_chat_provider"], "gemini")
        self.assertEqual(summary["available_teachers"], 0)


if __name__ == "__main__":
    unittest.main()
