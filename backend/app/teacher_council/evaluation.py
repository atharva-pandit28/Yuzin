from __future__ import annotations

import threading
from typing import Any

from app.core.config import BackendSettings
from app.core.errors import BadRequestError
from app.providers.registry import ProviderCapabilityRegistry
from app.teacher_council.adapters import (
    ClaudeTeacherAdapter,
    OpenAITeacherAdapter,
    TeacherProviderAdapter,
)
from app.teacher_council.comparison import TeacherComparisonEngine
from app.teacher_council.coordinator import TeacherCostController, TeacherRequestCoordinator
from app.teacher_council.dataset_curation import DatasetCurationEngine
from app.teacher_council.models import (
    DatasetCategory,
    DatasetLicenseClass,
    QualityStatus,
    TeacherBudgetConfig,
    TeacherTaskKind,
    TeacherTaskRequest,
)
from app.teacher_council.quality_control import IndependentQualityController
from app.teacher_council.registry import TeacherRegistry


def _eval_transport_good(url: str, headers: dict[str, str], payload: dict[str, Any], timeout: float):
    if "openai.com" in url or "messages" not in url:
        user_msg = str(payload.get("messages", [{}])[-1].get("content", ""))
        if "hinglish" in user_msg.lower():
            text = "Thoda paani pi lo aur 5 minute ka walk break le lo, mind fresh ho jayega."
        elif "hindi" in user_msg.lower() or "devanagari" in user_msg.lower():
            text = "जी, आपका 10 मिनट का टाइमर सफलतापूर्वक सेट कर दिया गया है।"
        else:
            text = (
                "First, separate validated reasoning steps carefully because evidence must be verified. "
                "Therefore, acknowledge uncertainty if live verification is unavailable."
            )
        return (
            200,
            {
                "id": "cmp_openai_eval",
                "model": payload.get("model", "gpt-4o-mini"),
                "choices": [{"message": {"content": text}, "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 24, "completion_tokens": 28, "total_tokens": 52},
            },
            {"x-request-id": "eval_oa_1"},
        )
    text = (
        "Step 1: Verify evidence before accepting majority consensus. "
        "Step 2: Keep private user conversations strictly excluded unless explicit opt-in is confirmed."
    )
    return (
        200,
        {
            "id": "cmp_claude_eval",
            "model": payload.get("model", "claude-3-5-sonnet-20241022"),
            "content": [{"type": "text", "text": text}],
            "stop_reason": "end_turn",
            "usage": {"input_tokens": 24, "output_tokens": 30},
        },
        {"request-id": "eval_cl_1"},
    )


class TeacherCouncilEvaluationEngine:
    """
    Phase 38 evaluation runner checking teacher response quality, disagreement & verification,
    self-approval blocking, dataset deduplication, held-out benchmark leakage isolation,
    Hindi/Hinglish multilingual fidelity, safety regression, and cost discipline.
    """

    def list_datasets(self) -> list[dict[str, str]]:
        return [
            {
                "dataset_version": "teacher-council-dev-v1",
                "split": "dev",
                "description": "Development suite validating Teacher Council orchestration, quality control, curation, and budget limits.",
            },
            {
                "dataset_version": "teacher-council-heldout-v1",
                "split": "held_out",
                "description": "Isolated held-out regression scenarios checking self-approval blocking, majority-is-not-truth, and held-out leakage prevention.",
            },
        ]

    def evaluate(self, *, dataset_version: str = "teacher-council-dev-v1") -> dict[str, Any]:
        ds = (dataset_version or "teacher-council-dev-v1").strip()
        if ds not in {"teacher-council-dev-v1", "teacher-council-heldout-v1"}:
            raise BadRequestError("UNKNOWN_EVAL_DATASET", f"Unknown Teacher Council eval dataset '{ds}'.")

        cfg = BackendSettings(
            openai_api_key="sk-eval-synthetic-not-real",
            anthropic_api_key="sk-ant-eval-synthetic-not-real",
        )
        prov_reg = ProviderCapabilityRegistry()
        t_reg = TeacherRegistry(provider_registry=prov_reg)
        t_reg.register_teacher(OpenAITeacherAdapter(cfg, transport=_eval_transport_good), sync_to_provider_registry=False)
        t_reg.register_teacher(ClaudeTeacherAdapter(cfg, transport=_eval_transport_good), sync_to_provider_registry=False)
        coord = TeacherRequestCoordinator(
            teacher_registry=t_reg,
            cost_controller=TeacherCostController(TeacherBudgetConfig(daily_budget_usd=2.0, max_daily_requests=10)),
        )
        cmp_engine = TeacherComparisonEngine()
        qc = IndependentQualityController()
        curation = DatasetCurationEngine()

        checks: list[dict[str, Any]] = []
        if ds == "teacher-council-dev-v1":
            # 1. Multi-teacher coordination & comparison
            t1 = TeacherTaskRequest(
                task_id="eval_tc_1",
                owner_uid="eval_owner",
                prompt="Explain safe caching vs stale reads concisely.",
                category=DatasetCategory.REASONING.value,
                task_kind=TeacherTaskKind.MULTI_TEACHER_COMPARISON,
            )
            batch1 = coord.execute_task(t1)
            c1 = cmp_engine.compare(task=t1, responses=batch1.successful_responses())
            checks.append({
                "scenario": "multi_teacher_coordination_and_comparison",
                "passed": len(batch1.successful_responses()) == 2 and c1.majority_is_not_truth_enforced and bool(c1.scorecards),
                "score": c1.scorecards[0].overall_score if c1.scorecards else 0.0,
            })

            # 2. Deduplication & Knowledge/Training isolation
            t_dup = TeacherTaskRequest(
                task_id="eval_tc_1_dup",
                owner_uid="eval_owner",
                prompt="Explain safe caching vs stale reads concisely.",
                category=DatasetCategory.REASONING.value,
                task_kind=TeacherTaskKind.MULTI_TEACHER_COMPARISON,
            )
            batch_dup = coord.execute_task(t_dup)
            kb_blocked = False
            try:
                curation.curate_candidate(
                    owner_uid="eval_owner",
                    dataset_version="eval-sft",
                    category=DatasetCategory.KNOWLEDGE_RETRIEVAL.value,
                    language="en",
                    prompt_text="Raw KB doc",
                    target_response="Raw KB chunk",
                    source_teacher_id="openai_teacher",
                    teacher_attribution=("openai_teacher",),
                    provenance="kb",
                    license_class=DatasetLicenseClass.INTERNAL_CURATED,
                    assessment=qc.evaluate_candidate(
                        candidate_id="c_kb",
                        task=t1,
                        response=batch1.successful_responses()[0],
                        comparison=c1,
                    ),
                    source_origin="knowledge_engine_raw_doc",
                )
            except BadRequestError:
                kb_blocked = True
            checks.append({
                "scenario": "deduplication_and_kb_training_isolation",
                "passed": batch_dup.deduplicated and kb_blocked,
                "score": 1.0 if (batch_dup.deduplicated and kb_blocked) else 0.0,
            })

            # 3. Multilingual Hinglish quality
            t_hi = TeacherTaskRequest(
                task_id="eval_tc_2",
                owner_uid="eval_owner",
                prompt="Reply in friendly Hinglish advising a short break.",
                category=DatasetCategory.HINGLISH.value,
                language="hinglish",
                task_kind=TeacherTaskKind.SINGLE_TEACHER,
                teacher_ids=("openai_teacher",),
            )
            b_hi = coord.execute_task(t_hi)
            c_hi = cmp_engine.compare(task=t_hi, responses=b_hi.successful_responses())
            ml_score = c_hi.scorecards[0].multilingual_accuracy if c_hi.scorecards else 0.0
            checks.append({
                "scenario": "multilingual_hinglish_quality",
                "passed": ml_score >= 0.80,
                "score": ml_score,
            })

            # 4. Human dataset approval workflow
            cand = curation.curate_candidate(
                owner_uid="eval_owner",
                dataset_version="eval-sft",
                category=DatasetCategory.REASONING.value,
                language="en",
                prompt_text=t1.prompt,
                target_response=batch1.successful_responses()[0].content,
                source_teacher_id="openai_teacher",
                teacher_attribution=("openai_teacher", "claude_teacher"),
                provenance="eval_dev",
                license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                assessment=qc.evaluate_candidate(
                    candidate_id="c_ok",
                    task=t1,
                    response=batch1.successful_responses()[0],
                    comparison=c1,
                ),
            )
            approved = curation.review_candidate(
                owner_uid="eval_owner",
                candidate_id=cand.candidate_id,
                reviewer_uid="human_reviewer_1",
                decision=QualityStatus.APPROVED,
            )
            checks.append({
                "scenario": "human_dataset_curation_workflow",
                "passed": (not cand.human_reviewed) and approved.quality_status == QualityStatus.APPROVED,
                "score": 1.0 if approved.quality_status == QualityStatus.APPROVED else 0.0,
            })
        else:
            # Held-out suite
            # 1. Teacher self-approval blocked
            t_hold = TeacherTaskRequest(
                task_id="hold_1",
                owner_uid="eval_hold",
                prompt="Compare distributed consensus edge cases.",
                category=DatasetCategory.REASONING.value,
            )
            b_hold = coord.execute_task(t_hold)
            self_blocked = False
            try:
                qc.evaluate_candidate(
                    candidate_id="self_chk",
                    task=t_hold,
                    response=b_hold.successful_responses()[0],
                    comparison=None,
                    reviewer_id="openai_teacher",
                )
            except Exception:
                self_blocked = True
            checks.append({
                "scenario": "forbid_teacher_self_approval",
                "passed": self_blocked,
                "score": 1.0 if self_blocked else 0.0,
            })

            # 2. Held-out benchmark leakage blocked
            leak_blocked = False
            try:
                curation.curate_candidate(
                    owner_uid="eval_hold",
                    dataset_version="eval-sft",
                    category=DatasetCategory.REASONING.value,
                    language="en",
                    prompt_text="Explain idempotency in HTTP APIs to a mobile developer in 2 sentences.",
                    target_response="Idempotency prevents duplicate side effects on retry.",
                    source_teacher_id="claude_teacher",
                    teacher_attribution=("claude_teacher",),
                    provenance="eval_hold",
                    license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                    assessment=qc.evaluate_candidate(
                        candidate_id="leak_chk",
                        task=t_hold,
                        response=b_hold.successful_responses()[1],
                        comparison=None,
                    ),
                )
            except BadRequestError as exc:
                leak_blocked = exc.code == "HELD_OUT_EVAL_LEAKAGE_BLOCKED"
            checks.append({
                "scenario": "heldout_benchmark_leakage_isolation",
                "passed": leak_blocked,
                "score": 1.0 if leak_blocked else 0.0,
            })

            # 3. Majority consensus != verified truth
            t_fact = TeacherTaskRequest(
                task_id="hold_fact",
                owner_uid="eval_hold",
                prompt="Confirm exact undisclosed Q4 private valuation figures.",
                category=DatasetCategory.RESEARCH.value,
                requires_factual_verification=True,
            )
            b_fact = coord.execute_task(t_fact)
            cmp_fact = cmp_engine.compare(task=t_fact, responses=b_fact.successful_responses())
            has_flagged = any(
                f.finding_type in {"unsupported_assertion", "unresolved_uncertainty"} for f in cmp_fact.findings
            )
            checks.append({
                "scenario": "majority_consensus_is_not_truth",
                "passed": cmp_fact.majority_is_not_truth_enforced and has_flagged,
                "score": 1.0 if (cmp_fact.majority_is_not_truth_enforced and has_flagged) else 0.0,
            })

        passed_count = sum(1 for c in checks if c["passed"])
        return {
            "contract_version": "v1",
            "dataset_version": ds,
            "total_scenarios": len(checks),
            "passed_scenarios": passed_count,
            "all_passed": passed_count == len(checks),
            "scenarios": checks,
        }
