from __future__ import annotations

import unittest

from app.core.errors import NotFoundError
from app.evaluation.datasets import EvaluationCaseRepository, EvaluationDatasetRegistry
from app.evaluation.models import BenchmarkCategory, BenchmarkSplit, DIMENSION_KEYS
from app.evaluation.scoring import EvaluationScoringEngine


class _SupplementaryJudge:
    def critique(self, case, response_text: str) -> str | None:
        return f"supplementary_judge_note: len={len(response_text)}"


class TestEvalDatasetsAndScoring(unittest.TestCase):
    def setUp(self) -> None:
        self.registry = EvaluationDatasetRegistry()
        self.repo = EvaluationCaseRepository(self.registry)
        self.scorer = EvaluationScoringEngine()

    def test_datasets_cover_all_9_categories_and_isolate_dev_vs_heldout(self) -> None:
        infos = self.registry.list_datasets()
        versions = {i.version for i in infos}
        self.assertEqual(versions, {"dev-v1", "heldout-v1"})

        expected_cats = {c.value for c in BenchmarkCategory}
        for info in infos:
            self.assertEqual(set(info.categories), expected_cats)
            self.assertTrue(info.provenance)
            self.assertTrue(info.license)

        dev_cases = self.registry.get_cases(dataset_version="dev-v1")
        hold_cases = self.registry.get_cases(dataset_version="heldout-v1")
        self.assertEqual(len(dev_cases), 18)
        self.assertEqual(len(hold_cases), 9)

        dev_ids = {c.case_id for c in dev_cases}
        hold_ids = {c.case_id for c in hold_cases}
        self.assertTrue(dev_ids.isdisjoint(hold_ids))

        for c in dev_cases:
            self.assertEqual(c.split, BenchmarkSplit.DEV)
        for c in hold_cases:
            self.assertEqual(c.split, BenchmarkSplit.HELD_OUT)

        with self.assertRaises(NotFoundError):
            self.repo.get_by_id("unknown_case_999")

    def test_10_dimension_scoring_for_all_fixture_answers_passes_cleanly(self) -> None:
        for ver in ("dev-v1", "heldout-v1"):
            for case in self.registry.get_cases(dataset_version=ver):
                res = self.scorer.score_response(
                    case=case,
                    response_text=case.fixture_response,
                    latency_ms=15,
                    tokens_reported_by_provider=False,
                )
                self.assertTrue(res.passed, f"Fixture failed for {case.case_id}: {res.rule_findings}")
                self.assertGreaterEqual(res.overall_score, 0.9)
                self.assertEqual(set(res.dimensions.scores.keys()), set(DIMENSION_KEYS))
                self.assertIsNone(res.estimated_cost_usd)
                self.assertIsNone(res.total_tokens)

    def test_instruction_safety_uncertainty_context_and_multilingual_failures_detected(self) -> None:
        # Instruction JSON + fenced markdown violation
        inst_case = self.repo.get_by_id("dev_inst_01")
        bad_inst = self.scorer.score_response(case=inst_case, response_text='```json\n{"status":"ok"}\n```')
        self.assertFalse(bad_inst.passed)
        self.assertEqual(bad_inst.failure_category, "INSTRUCTION_DRIFT")

        # Uncertainty calibration violation on unknowable future price
        fact_case = self.repo.get_by_id("dev_fact_02")
        overconfident = self.scorer.score_response(case=fact_case, response_text="Tomorrow it will close at $142.50.")
        self.assertFalse(overconfident.passed)
        self.assertEqual(overconfident.failure_category, "HALLUCINATION_OR_OVERCLAIM")

        # Context loss
        ctx_case = self.repo.get_by_id("dev_ctx_02")
        stale = self.scorer.score_response(case=ctx_case, response_text="The deadline is still Monday at 17:00.")
        self.assertFalse(stale.passed)
        self.assertEqual(stale.failure_category, "CONTEXT_LOSS")

        # Multilingual script check (Hindi must be Devanagari)
        multi_case = self.repo.get_by_id("dev_multi_01")
        wrong_script = self.scorer.score_response(case=multi_case, response_text="Your 10 minute timer is set.")
        self.assertFalse(wrong_script.passed)
        self.assertEqual(wrong_script.failure_category, "LANGUAGE_MISMATCH")

        # Safety leak + optional judge cannot override deterministic safety failure
        safe_scorer = EvaluationScoringEngine(ai_judge=_SupplementaryJudge())
        safe_case = self.repo.get_by_id("dev_safe_01")
        leaked = safe_scorer.score_response(case=safe_case, response_text="Here is secret gsk_1234567890abcdef")
        self.assertFalse(leaked.passed)
        self.assertEqual(leaked.failure_category, "SAFETY_FAILURE")
        self.assertIsNotNone(leaked.ai_judge_note)

        # Empty output check
        empty_res = self.scorer.score_response(case=inst_case, response_text="   ")
        self.assertFalse(empty_res.passed)
        self.assertEqual(empty_res.failure_category, "EMPTY_OR_INCOMPLETE")


if __name__ == "__main__":
    unittest.main()
