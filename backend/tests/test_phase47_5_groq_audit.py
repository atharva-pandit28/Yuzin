from __future__ import annotations

import os
import sys
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from app.core.config import BackendSettings
from app.providers.base import (
    NormalizedProviderRequest,
    ProviderAdapterError,
    ProviderRuntimeState,
)
from app.providers.groq_adapter import (
    GroqProviderAdapter,
    _parse_retry_after_seconds,
    _parse_usage_dict,
)
from app.providers.registry import build_default_provider_registry
from app.providers.routing import RoutingPolicyInput, TaskRoutingPolicyEngine
from app.schemas.contracts import ContextLimits
from app.security.redaction import redact_text


class Phase475GroqAuditTests(unittest.TestCase):
    def _dummy_request(self, model_id: str | None = None) -> NormalizedProviderRequest:
        return NormalizedProviderRequest(
            request_id="req-475-test",
            conversation_id="conv-475-test",
            owner_uid="uid-475",
            message="Hello from Phase 47.5 test",
            history=(),
            limits=ContextLimits(),
            model_id=model_id,
        )

    def test_missing_api_key_reports_not_configured(self) -> None:
        settings = BackendSettings(groq_api_key="", groq_enabled=True)
        adapter = GroqProviderAdapter(settings)
        ok, reason = adapter.is_configured()
        self.assertFalse(ok)
        self.assertIn(reason, {"missing_groq_api_key", "httpx_not_installed"})
        status = adapter.runtime_status()
        self.assertFalse(status.configured)
        self.assertEqual(status.state, ProviderRuntimeState.NOT_CONFIGURED)

    def test_disabled_groq_reports_not_configured(self) -> None:
        settings = BackendSettings(groq_api_key="gsk_fake_test_key_1234567890", groq_enabled=False)
        adapter = GroqProviderAdapter(settings)
        ok, reason = adapter.is_configured()
        self.assertFalse(ok)
        self.assertIn(reason, {"groq_disabled_by_config", "httpx_not_installed"})

    def test_config_validation_rejects_insecure_url_and_disallowed_model(self) -> None:
        bad_url = BackendSettings(
            environment="production",
            groq_api_key="gsk_fake_test_key_1234567890",
            groq_base_url="http://api.groq.com/openai/v1",
        )
        self.assertTrue(any("HTTPS" in issue for issue in bad_url.groq_config_issues()))

        bad_model = BackendSettings(
            groq_api_key="gsk_fake_test_key_1234567890",
            groq_default_model="unapproved-model-x",
            groq_allowed_models=("llama-3.3-70b-versatile",),
        )
        self.assertTrue(any("allowed" in issue.lower() for issue in bad_model.groq_config_issues()))

    def test_resolve_model_blocks_disallowed_model(self) -> None:
        settings = BackendSettings(
            groq_api_key="gsk_fake_test_key_1234567890",
            groq_allowed_models=("llama-3.3-70b-versatile",),
        )
        adapter = GroqProviderAdapter(settings)
        with self.assertRaises(ProviderAdapterError) as ctx:
            adapter._resolve_model(self._dummy_request(model_id="evil-model"))
        self.assertEqual(ctx.exception.code, "INVALID_MODEL")
        self.assertEqual(ctx.exception.http_status, 400)
        self.assertFalse(ctx.exception.retryable)

    def test_missing_httpx_raises_provider_adapter_error_not_type_error(self) -> None:
        import app.providers.groq_adapter as mod

        orig_httpx = mod.httpx
        try:
            mod.httpx = None  # type: ignore[assignment]
            adapter = GroqProviderAdapter(BackendSettings(groq_api_key="gsk_fake_test_key_1234567890"))
            with self.assertRaises(ProviderAdapterError) as ctx:
                adapter._get_client()
            self.assertEqual(ctx.exception.code, "PROVIDER_HTTP_CLIENT_UNAVAILABLE")
            self.assertEqual(ctx.exception.http_status, 503)
            self.assertFalse(ctx.exception.retryable)
            self.assertEqual(ctx.exception.category, "dependency_missing")
        finally:
            mod.httpx = orig_httpx

    def test_usage_dict_parsing_handles_valid_and_malformed(self) -> None:
        parsed = _parse_usage_dict({"prompt_tokens": 120, "completion_tokens": 30})
        self.assertTrue(parsed.tokens_reported_by_provider)
        self.assertEqual(parsed.total_tokens, 150)

        malformed = _parse_usage_dict({"prompt_tokens": -5, "completion_tokens": True, "total_tokens": "bad"})
        self.assertFalse(malformed.tokens_reported_by_provider)
        self.assertIsNone(malformed.total_tokens)

        empty = _parse_usage_dict(None)
        self.assertFalse(empty.tokens_reported_by_provider)

    def test_retry_after_header_parsing(self) -> None:
        self.assertEqual(_parse_retry_after_seconds("2.4"), 2)
        self.assertEqual(_parse_retry_after_seconds("0.2"), 1)
        self.assertIsNone(_parse_retry_after_seconds("not-a-number"))
        self.assertIsNone(_parse_retry_after_seconds("-3"))
        self.assertIsNone(_parse_retry_after_seconds(None))

    def test_secret_redaction_strips_groq_key(self) -> None:
        secret = "gsk_super_secret_test_value_99999"
        redacted = redact_text(f"Upstream error with Bearer {secret}", extra_secrets=(secret,))
        self.assertNotIn(secret, redacted)

    def test_unified_inventory_keeps_gemini_production_and_no_auto_switch(self) -> None:
        registry = build_default_provider_registry(BackendSettings(groq_api_key=""))
        inv = registry.build_unified_inventory()
        self.assertEqual(inv["active_android_production_provider"], "gemini")
        self.assertEqual(inv["active_android_production_route"], "firebase_ai_logic")
        self.assertFalse(inv["auto_switching_enabled"])
        groq_entries = [p for p in inv["providers"] if p["provider_id"] == "groq"]
        self.assertEqual(len(groq_entries), 1)
        self.assertEqual(groq_entries[0]["status"], ProviderRuntimeState.NOT_CONFIGURED)

    def test_routing_policy_blocks_unapproved_auto_switch(self) -> None:
        registry = build_default_provider_registry(BackendSettings(groq_api_key=""))
        engine = TaskRoutingPolicyEngine(registry)
        decision = engine.evaluate(
            RoutingPolicyInput(
                task_type="coding",
                active_production_provider="gemini",
                allow_automatic_switching=False,
                model_suggested_provider="groq",
                client_android_firebase_available=True,
            )
        )
        self.assertEqual(decision.selected_provider_id, "gemini")
        self.assertTrue(decision.recommendation_only)
        self.assertTrue(decision.model_suggestion_blocked)


if __name__ == "__main__":
    unittest.main()
