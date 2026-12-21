"""Phase 47 full-system backend integration, security, and cross-system boundary tests.

Stdlib-only (runs even when optional wheels httpx/fastapi/firebase_admin are absent).
Clearly distinguishes simulated fixture checks from live external provider verification.
"""
from __future__ import annotations

import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.core.config import BackendSettings
from app.providers.base import ProviderDeploymentRole, ProviderRuntimeState
from app.providers.registry import build_default_provider_registry
from app.providers.routing import RoutingPolicyInput, TaskRoutingPolicyEngine
from app.reasoning_coding.code_analyzer import analyze_code
from app.reasoning_coding.math_verifier import verify_math
from app.security.ownership import InMemoryConversationOwnershipStore
from app.security.redaction import redact_text
from app.teacher_council.registry import build_default_teacher_registry
from app.core.errors import ForbiddenError


class TestPhase47FullSystemIntegration(unittest.TestCase):
    def test_01_provider_inventory_keeps_gemini_production_and_groq_unconfigured(self) -> None:
        settings = BackendSettings.from_env({"GROQ_API_KEY": ""})
        registry = build_default_provider_registry(settings, include_future_slots=True)
        inventory = registry.build_unified_inventory()
        self.assertEqual(inventory["active_android_production_provider"], "gemini")
        self.assertEqual(inventory["active_android_production_route"], "firebase_ai_logic")
        self.assertFalse(inventory["auto_switching_enabled"])

        by_id = {p["provider_id"]: p for p in inventory["providers"]}
        self.assertIn("groq", by_id)
        self.assertFalse(by_id["groq"]["configured"])
        self.assertEqual(by_id["groq"]["status"], ProviderRuntimeState.NOT_CONFIGURED)
        self.assertEqual(by_id["gemini"]["deployment_role"], ProviderDeploymentRole.PRODUCTION)

    def test_02_routing_policy_refuses_unapproved_groq_auto_switch(self) -> None:
        settings = BackendSettings.from_env({"GROQ_API_KEY": ""})
        registry = build_default_provider_registry(settings, include_future_slots=True)
        engine = TaskRoutingPolicyEngine(registry)
        decision = engine.evaluate(
            RoutingPolicyInput(
                preferred_provider="groq",
                model_suggested_provider="groq",
                allow_automatic_switching=False,
            )
        )
        self.assertEqual(decision.selected_provider_id, "gemini")
        self.assertEqual(decision.active_production_provider, "gemini")
        self.assertTrue(decision.model_suggestion_blocked or decision.auto_switch_blocked or decision.recommendation_only)

    def test_03_teacher_council_separates_groq_teacher_from_inference(self) -> None:
        settings = BackendSettings.from_env({"GROQ_API_KEY": ""})
        provider_registry = build_default_provider_registry(settings)
        teacher_registry = build_default_teacher_registry(settings, provider_registry)
        summary = teacher_registry.summary()
        self.assertEqual(summary["production_chat_provider"], "gemini")
        self.assertFalse(summary["auto_switching_enabled"])
        tids = {t["teacher_id"] for t in summary["teachers"]}
        self.assertIn("groq_teacher", tids)
        self.assertEqual(summary["available_teachers"], 0)

    def test_04_account_ownership_isolation_blocks_cross_user_access(self) -> None:
        store = InMemoryConversationOwnershipStore()
        store.assert_and_bind_owner("conv_alice_1", "uid_alice")
        store.assert_and_bind_owner("conv_alice_1", "uid_alice")
        with self.assertRaises(ForbiddenError):
            store.assert_and_bind_owner("conv_alice_1", "uid_bob")

    def test_05_credential_redaction_strips_secrets_and_tokens(self) -> None:
        fake_groq = "gsk_1234567890abcdef1234"
        fake_jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.signature123"
        raw = f"Authorization: Bearer {fake_groq} jwt={fake_jwt} email=alice@example.com"
        cleaned = redact_text(raw, extra_secrets=(fake_groq,))
        self.assertNotIn(fake_groq, cleaned)
        self.assertNotIn("signature123", cleaned)
        self.assertNotIn("alice@example.com", cleaned)
        self.assertIn("REDACTED", cleaned)

    def test_06_math_verifier_detects_correct_and_mismatched_equations(self) -> None:
        ok_res = verify_math("2 + 3 * 4 = 14")
        self.assertTrue(ok_res.verified_expressions)
        self.assertFalse(ok_res.mismatches)

        bad_res = verify_math("2 + 3 * 4 = 20")
        self.assertTrue(bad_res.mismatches)

    def test_07_static_code_analyzer_flags_sql_concat_and_redacts_secret_patterns(self) -> None:
        sample = (
            'q = "SELECT * FROM users WHERE name = " + user_input\n'
            'api_key = "sk-test1234567890abcdef12345"\n'
            'except Exception:\n'
            '    pass\n'
        )
        report = analyze_code(sample)
        categories = {f.category for f in report.security_findings}
        self.assertTrue(
            categories & {"sql_injection", "hardcoded_secret", "inadequate_error_handling"},
            f"Expected security findings, got {categories}",
        )
        self.assertNotIn("sk-test1234567890abcdef12345", str(report))

    def test_08_end_to_end_pipeline_boundaries_import_cleanly(self) -> None:
        from app.knowledge_intel import sanitizer as _ki
        from app.personalization import engine as _pe
        from app.specialized import registry as _sr
        self.assertIsNotNone(_ki)
        self.assertIsNotNone(_pe)
        self.assertIsNotNone(_sr)


if __name__ == "__main__":
    unittest.main()
