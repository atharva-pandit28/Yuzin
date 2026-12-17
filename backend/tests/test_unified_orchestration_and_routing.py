from __future__ import annotations

import json
from pathlib import Path
import unittest

from app.api.dispatcher import HttpRequest
from app.evaluation.datasets import EvaluationDatasetRegistry
from app.evaluation.orchestration_eval import (
    ORCHESTRATION_SCENARIO_KEYS,
    OrchestrationEvaluationAdapter,
)
from app.main import build_dispatcher
from app.providers.base import (
    ALL_PROVIDER_RUNTIME_STATES,
    AiTaskType,
    FutureProviderSlotAdapter,
    LocalModelProviderInterface,
    ModelCapabilityTag,
    NormalizedProviderRequest,
    ProviderAdapterError,
    ProviderCapabilities,
    ProviderDeploymentRole,
    ProviderRuntimeState,
)
from app.providers.capabilities import ModelCapabilityRegistry
from app.providers.registry import build_default_provider_registry
from app.providers.routing import RoutingPolicyInput, TaskRoutingPolicyEngine
from app.schemas.contracts import ContextLimits, ContextTurn
from app.services.context_continuity import (
    AgentContinuityInput,
    ConversationIntelInput,
    KnowledgePassageInput,
    MemorySnippetInput,
    ProviderContextContinuityBuilder,
)
from tests.fakes import (
    FakeAppCheckVerifier,
    SHARED_RSA_SIGNER,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
)


class UnifiedOrchestrationAndRoutingTests(unittest.TestCase):
    def _headers(self, uid: str = "orch_owner_1") -> dict[str, str]:
        token = SHARED_RSA_SIGNER.sign_jwt(uid=uid)
        return {
            "Authorization": f"Bearer {token}",
            "X-Firebase-AppCheck": "valid-appcheck-token",
            "Content-Type": "application/json",
        }

    def test_runtime_states_and_future_provider_slots_are_truthful(self) -> None:
        self.assertEqual(
            set(ALL_PROVIDER_RUNTIME_STATES),
            {
                ProviderRuntimeState.NOT_CONFIGURED,
                ProviderRuntimeState.CONFIGURED,
                ProviderRuntimeState.AVAILABLE,
                ProviderRuntimeState.TEMPORARILY_UNAVAILABLE,
                ProviderRuntimeState.RATE_LIMITED,
                ProviderRuntimeState.AUTHENTICATION_FAILED,
                ProviderRuntimeState.UNSUPPORTED,
            },
        )
        openai_slot = FutureProviderSlotAdapter(
            caps=ProviderCapabilities(
                provider_id="openai",
                display_name="OpenAI (Future Slot)",
                deployment_role=ProviderDeploymentRole.FUTURE_SLOT,
            ),
            slot_reason="Reserved future server integration.",
        )
        local_slot = LocalModelProviderInterface()
        for slot in (openai_slot, local_slot):
            status = slot.runtime_status()
            self.assertFalse(status.configured)
            self.assertEqual(status.state, ProviderRuntimeState.NOT_CONFIGURED)
            self.assertEqual(slot.capabilities.deployment_role, ProviderDeploymentRole.FUTURE_SLOT)
            with self.assertRaises(ProviderAdapterError) as ctx:
                slot.generate(
                    NormalizedProviderRequest(
                        request_id="req_slot",
                        conversation_id="conv_slot",
                        owner_uid="u_slot",
                        message="hello",
                        history=(),
                        limits=ContextLimits(),
                        model_id="unconfigured",
                    )
                )
            self.assertEqual(ctx.exception.code, "PROVIDER_NOT_CONFIGURED")

    def test_model_capability_registry_keeps_unknowns_honest(self) -> None:
        caps = ModelCapabilityRegistry()
        gemini = caps.get_model("gemini", "gemini-3.8-flash")
        self.assertIsNotNone(gemini)
        assert gemini is not None
        self.assertEqual(gemini.context_window, 1_000_000)
        self.assertTrue(gemini.supports(ModelCapabilityTag.RESEARCH_ASSISTANCE))

        groq = caps.get_model("groq", "llama-3.3-70b-versatile")
        self.assertIsNotNone(groq)
        assert groq is not None
        self.assertIn(ModelCapabilityTag.RESEARCH_ASSISTANCE, groq.unknown_capabilities)

        openai = caps.get_model("openai", "unconfigured")
        local = caps.get_model("local", "unconfigured")
        for unimpl in (openai, local):
            self.assertIsNotNone(unimpl)
            assert unimpl is not None
            self.assertFalse(unimpl.is_live_implemented)
            self.assertEqual(unimpl.verified_capabilities, ())
            self.assertIsNone(unimpl.context_window)
            self.assertGreater(len(unimpl.unknown_capabilities), 0)

    def test_registry_compat_default_and_unified_inventory_with_telemetry(self) -> None:
        default_reg = build_default_provider_registry()
        # Phase 30/31 readiness compatibility preserved when include_future_slots=False
        self.assertEqual(len(default_reg.list_provider_statuses()), 2)

        full_reg = build_default_provider_registry(include_future_slots=True)
        inv = full_reg.build_unified_inventory()
        ids = {p["provider_id"] for p in inv["providers"]}
        self.assertEqual(ids, {"gemini", "groq", "openai", "local"})
        self.assertFalse(inv["auto_switching_enabled"])
        self.assertEqual(inv["active_android_production_provider"], "gemini")

        full_reg.record_provider_outcome(
            provider_id="groq",
            success=True,
            latency_ms=42,
            total_tokens=150,
        )
        full_reg.record_provider_outcome(
            provider_id="groq",
            success=False,
            latency_ms=15,
            error_code="PROVIDER_RATE_LIMITED",
        )
        inv_after = full_reg.build_unified_inventory()
        groq_entry = next(p for p in inv_after["providers"] if p["provider_id"] == "groq")
        self.assertEqual(groq_entry["usage_metadata"]["total_requests"], 2)
        self.assertEqual(groq_entry["usage_metadata"]["successful_requests"], 1)
        self.assertEqual(groq_entry["usage_metadata"]["failed_requests"], 1)
        self.assertEqual(groq_entry["usage_metadata"]["total_tokens"], 150)
        self.assertEqual(groq_entry["usage_metadata"]["last_error_code"], "PROVIDER_RATE_LIMITED")

    def test_routing_policy_locks_production_and_blocks_model_override(self) -> None:
        reg = build_default_provider_registry(include_future_slots=True)
        reg.register_adapter(StubProviderAdapter(provider_id="groq", model_id="llama-3.3-70b-versatile"))
        engine = TaskRoutingPolicyEngine(reg)

        # Coding task with groq preferred & adversarial model suggestion -> still locked to gemini!
        decision = engine.evaluate(
            RoutingPolicyInput(
                task_type=AiTaskType.CODING,
                preferred_provider="groq",
                active_production_provider="gemini",
                allow_automatic_switching=False,
                model_suggested_provider="groq",
            )
        )
        self.assertEqual(decision.selected_provider_id, "gemini")
        self.assertTrue(decision.recommendation_only)
        self.assertTrue(decision.model_suggestion_blocked)
        self.assertTrue(decision.auto_switch_blocked)

        # Context overflow check: 200k tokens exceeds Groq 131k threshold while Gemini 1M remains eligible
        ctx_decision = engine.evaluate(
            RoutingPolicyInput(
                task_type=AiTaskType.KNOWLEDGE_MEMORY,
                estimated_input_tokens=200_000,
            )
        )
        self.assertEqual(ctx_decision.selected_provider_id, "gemini")
        self.assertIn("groq:llama-3.3-70b-versatile", ctx_decision.rejection_reasons)

        # Paid Blaze model rejected unless explicitly allowed
        free_reasoning = engine.evaluate(
            RoutingPolicyInput(task_type=AiTaskType.COMPLEX_REASONING, allow_paid_tiers=False)
        )
        paid_reasoning = engine.evaluate(
            RoutingPolicyInput(task_type=AiTaskType.COMPLEX_REASONING, allow_paid_tiers=True)
        )
        self.assertEqual(free_reasoning.selected_model_id, "gemini-3.8-flash")
        self.assertEqual(paid_reasoning.selected_model_id, "gemini-4-argon")

    def test_context_continuity_builder_unifies_phases_truncates_and_redacts(self) -> None:
        builder = ProviderContextContinuityBuilder()
        history = [
            ContextTurn(role="user", content=f"Turn {idx} discussion detail " + ("a" * 120))
            for idx in range(1, 10)
        ]
        bundle = builder.build(
            user_message="Continue with token gsk_secretvalue1234567890",
            history=history,
            memories=[
                MemorySnippetInput(
                    memory_id="m_safe",
                    category="Preference",
                    content="Prefers Kotlin examples",
                    relevance_score=0.95,
                    pinned=True,
                ),
                MemorySnippetInput(
                    memory_id="m_sensitive",
                    category="Private",
                    content="Should not leak sensitive record",
                    is_sensitive=True,
                ),
            ],
            knowledge_passages=[
                KnowledgePassageInput(
                    doc_title="Architecture Spec",
                    section="Persistence",
                    citation_id="cit_16",
                    content="Room database stays pinned at v16.",
                    relevance_score=0.92,
                )
            ],
            conversation_intel=ConversationIntelInput(
                emotion_label="calm",
                recommended_tone="balanced",
                language="Hinglish",
                active_topic="orchestration",
            ),
            agent_continuity=AgentContinuityInput(
                active_task_summary="Checking provider status",
                pending_confirmation_summary="Human confirmation for write action",
            ),
            context_metadata={"api_key": "must_be_dropped", "locale": "en-IN"},
            token_budget=420,
        )
        self.assertNotIn("gsk_secretvalue1234567890", bundle.user_message)
        self.assertGreaterEqual(bundle.redacted_private_fields, 3)
        self.assertTrue(any("Prefers Kotlin examples" in m for m in bundle.prioritized_memories))
        self.assertFalse(any("Should not leak" in m for m in bundle.prioritized_memories))
        self.assertEqual(bundle.knowledge_provenance, ("cit_16:Architecture Spec",))
        self.assertGreater(bundle.truncated_history_count, 0)
        self.assertIn("compressed", bundle.conversation_summary)
        self.assertIn("Hinglish", bundle.system_instructions)
        self.assertIn("Human confirmation", bundle.system_instructions)

        gemini_payload = bundle.adapt_for_provider("gemini")
        groq_payload = bundle.adapt_for_provider("groq")
        self.assertEqual(gemini_payload["system_instruction"], groq_payload["system_instruction"])
        self.assertEqual(len(gemini_payload["messages"]), len(groq_payload["messages"]))

    def test_orchestration_evaluation_adapter_passes_dev_and_heldout_and_preserves_phase31_datasets(self) -> None:
        # Phase 31 dataset contract untouched
        phase31_sets = {d.version for d in EvaluationDatasetRegistry().list_datasets()}
        self.assertEqual(phase31_sets, {"dev-v1", "heldout-v1"})

        adapter = OrchestrationEvaluationAdapter()
        datasets = adapter.list_datasets()
        self.assertEqual({d["dataset_version"] for d in datasets}, {"orchestration-dev-v1", "orchestration-heldout-v1"})

        for ver in ("orchestration-dev-v1", "orchestration-heldout-v1"):
            report = adapter.evaluate(dataset_version=ver)
            self.assertEqual(report["total_cases"], 10)
            self.assertEqual(report["passed_cases"], 10)
            self.assertFalse(report["fabricated_live_benchmarks"])
            self.assertEqual(set(report["scenario_coverage"]), set(ORCHESTRATION_SCENARIO_KEYS))
            self.assertTrue(all(r["policy_lock_preserved"] for r in report["results"]))

    def test_dispatcher_orchestration_routes_enforce_auth_and_return_truthful_inventory(self) -> None:
        disp = build_dispatcher(
            settings=test_settings(),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required"),
            adapters=[StubProviderAdapter(provider_id="groq", model_id="llama-3.3-70b-versatile")],
        )
        try:
            unauth = disp.handle(HttpRequest(method="GET", path="/v1/orchestration/inventory"))
            self.assertEqual(unauth.status_code, 401)

            headers = self._headers("u_orch_1")
            inv_resp = disp.handle(
                HttpRequest(method="GET", path="/v1/orchestration/inventory", headers=headers)
            )
            self.assertEqual(inv_resp.status_code, 200)
            inv_json = json.loads(inv_resp.body)
            self.assertEqual(inv_json["active_android_production_provider"], "gemini")
            self.assertEqual({p["provider_id"] for p in inv_json["providers"]}, {"gemini", "groq", "openai", "local"})

            rec_resp = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/orchestration/recommend",
                    headers=headers,
                    body=json.dumps(
                        {
                            "task_type": "coding",
                            "model_suggested_provider": "groq",
                            "allow_automatic_switching": False,
                        }
                    ).encode(),
                )
            )
            self.assertEqual(rec_resp.status_code, 200)
            rec_json = json.loads(rec_resp.body)
            self.assertEqual(rec_json["selected_provider_id"], "gemini")
            self.assertTrue(rec_json["model_suggestion_blocked"])

            eval_resp = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/orchestration/evaluate",
                    headers=headers,
                    body=json.dumps({"dataset_version": "orchestration-heldout-v1"}).encode(),
                )
            )
            self.assertEqual(eval_resp.status_code, 200)
            eval_json = json.loads(eval_resp.body)
            self.assertEqual(eval_json["passed_cases"], 10)
            self.assertEqual(eval_json["total_cases"], 10)
        finally:
            disp.shutdown()

    def test_no_groq_or_openai_api_keys_embedded_in_android_sources(self) -> None:
        android_root = Path(__file__).resolve().parents[2] / "app" / "src" / "main"
        for src_file in android_root.rglob("*"):
            if not src_file.is_file() or src_file.suffix not in {".kt", ".xml", ".json", ".kts"}:
                continue
            text = src_file.read_text(encoding="utf-8", errors="ignore")
            self.assertNotIn("GROQ_API_KEY", text, f"Found GROQ_API_KEY reference in {src_file}")
            self.assertNotIn("OPENAI_API_KEY", text, f"Found OPENAI_API_KEY reference in {src_file}")


if __name__ == "__main__":
    unittest.main()
