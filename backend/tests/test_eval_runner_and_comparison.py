from __future__ import annotations

import unittest

from app.core.errors import ForbiddenError
from app.evaluation.engine import EvaluationEngine
from app.evaluation.history import EvaluationHistoryRepository
from app.evaluation.models import EvaluationPolicyConfig
from app.evaluation.policy import EvaluationPolicyManager
from app.providers.registry import build_default_provider_registry
from app.storage.eval_stores import InMemoryEvaluationStore
from tests.fakes import StubProviderAdapter, test_settings


class TestEvalRunnerAndComparison(unittest.TestCase):
    def _build_engine(self, *, allow_live: bool = False) -> EvaluationEngine:
        cfg = test_settings(eval_allow_live_provider_calls=allow_live)
        registry = build_default_provider_registry(cfg)
        store = InMemoryEvaluationStore()
        return EvaluationEngine(
            settings=cfg,
            provider_registry=registry,
            history_repo=EvaluationHistoryRepository(store),
            policy_manager=EvaluationPolicyManager(
                config=EvaluationPolicyConfig(allow_live_provider_calls=allow_live),
                store=store,
            ),
        )

    def test_run_single_case_category_dev_and_heldout_via_fixture_transport(self) -> None:
        engine = self._build_engine()

        single = engine.run_evaluation(owner_uid="uid_alice", case_ids=["dev_reas_01"])
        self.assertEqual(single.total_cases, 1)
        self.assertEqual(single.passed_cases, 1)
        self.assertEqual(single.execution_mode, "mock_fixture")
        # Percentiles withheld honestly when sample count < 5
        self.assertIsNone(single.latency_p50_ms)
        self.assertIsNone(single.latency_p95_ms)

        full_dev = engine.run_evaluation(owner_uid="uid_alice", dataset_version="dev-v1")
        self.assertEqual(full_dev.total_cases, 18)
        self.assertEqual(full_dev.passed_cases, 18)
        self.assertEqual(len(full_dev.category_summaries), 9)
        self.assertIsNotNone(full_dev.latency_p50_ms)
        self.assertIsNotNone(full_dev.latency_p95_ms)
        self.assertGreater(full_dev.total_tokens or 0, 0)

        held_out = engine.run_evaluation(owner_uid="uid_alice", dataset_version="heldout-v1")
        self.assertEqual(held_out.total_cases, 9)
        self.assertEqual(held_out.split, "held_out")
        self.assertEqual(held_out.passed_cases, 9)

    def test_regression_detection_comparing_against_baseline_run(self) -> None:
        engine = self._build_engine()
        baseline = engine.run_evaluation(owner_uid="uid_alice", case_ids=["dev_inst_01", "dev_fact_01"])
        degraded = engine.runner.execute_run(
            owner_uid="uid_alice",
            case_ids=["dev_inst_01", "dev_fact_01"],
            baseline_run=baseline,
            custom_responses={
                "dev_inst_01": "Not JSON at all",
                "dev_fact_01": "Pure water boils at 100 degrees Celsius.",
            },
        )
        self.assertEqual(degraded.baseline_run_id, baseline.run_id)
        reg_by_id = {r.case_id: r for r in degraded.regressions}
        self.assertEqual(reg_by_id["dev_inst_01"].status, "regressed")
        self.assertLess(reg_by_id["dev_inst_01"].delta, -0.5)
        self.assertEqual(reg_by_id["dev_fact_01"].status, "unchanged")

    def test_provider_comparison_keeps_gemini_not_available_without_fabrication(self) -> None:
        engine = self._build_engine()
        engine.run_evaluation(owner_uid="uid_alice", dataset_version="dev-v1")
        cmp_report = engine.compare_providers(owner_uid="uid_alice", dataset_version="dev-v1")

        by_pid = {e.provider_id: e for e in cmp_report.entries}
        self.assertIn("groq", by_pid)
        self.assertIn("gemini", by_pid)
        self.assertEqual(by_pid["groq"].availability_status, "COMPLETED")
        self.assertEqual(by_pid["gemini"].availability_status, "NOT_AVAILABLE")
        self.assertIsNone(by_pid["gemini"].overall_score)
        self.assertIsNone(by_pid["gemini"].latency_avg_ms)
        self.assertIsNone(by_pid["gemini"].estimated_cost_usd)
        self.assertIsNone(cmp_report.recommended_candidate)

    def test_live_provider_requires_explicit_opt_in_and_uses_real_registry_adapter(self) -> None:
        blocked_engine = self._build_engine(allow_live=False)
        with self.assertRaises(ForbiddenError) as ctx:
            blocked_engine.run_evaluation(
                owner_uid="uid_alice",
                case_ids=["dev_fact_01"],
                execution_mode="live_provider",
                explicit_live_opt_in=True,
            )
        self.assertEqual(ctx.exception.code, "LIVE_PROVIDER_EVAL_REQUIRES_OPT_IN")

        live_engine = self._build_engine(allow_live=True)
        stub = StubProviderAdapter(
            provider_id="stub_live",
            model_id="stub-live-v1",
            reply_prefix="100 degrees Celsius:",
        )
        live_engine.provider_registry.register_adapter(stub)
        run = live_engine.run_evaluation(
            owner_uid="uid_alice",
            case_ids=["dev_fact_01"],
            provider_id="stub_live",
            model_id="stub-live-v1",
            execution_mode="live_provider",
            explicit_live_opt_in=True,
        )
        self.assertEqual(len(stub.calls), 1)
        self.assertEqual(run.execution_mode, "live_provider")
        self.assertEqual(run.passed_cases, 1)


if __name__ == "__main__":
    unittest.main()
