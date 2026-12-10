from __future__ import annotations

from datetime import datetime, timezone
from typing import Any
import uuid

from app.core.config import BackendSettings
from app.evaluation.datasets import EvaluationDatasetRegistry
from app.evaluation.history import EvaluationHistoryRepository
from app.evaluation.models import (
    ApprovalRecord,
    DatasetVersionInfo,
    EvaluationPolicyConfig,
    EvaluationRun,
    ProviderComparisonEntry,
    ProviderComparisonReport,
    ReliabilityReport,
)
from app.evaluation.policy import EvaluationPolicyManager
from app.evaluation.reliability import ProviderReliabilityEngine
from app.evaluation.runner import EvaluationRunner
from app.evaluation.scoring import EvaluationScoringEngine
from app.providers.registry import ProviderCapabilityRegistry
from app.services.usage_control import UsageAndQuotaController


class EvaluationReportGenerator:
    """Builds concise, unfabricated executive & diagnostic evaluation summaries."""

    @staticmethod
    def build_run_summary_dict(run: EvaluationRun) -> dict[str, Any]:
        return {
            "run_id": run.run_id,
            "status": run.status,
            "execution_mode": run.execution_mode,
            "provider_id": run.provider_id,
            "model_id": run.model_id,
            "dataset_version": run.dataset_version,
            "split": run.split,
            "prompt_version": run.prompt_version,
            "created_at_ms": run.created_at_ms,
            "total_cases": run.total_cases,
            "passed_cases": run.passed_cases,
            "overall_score": round(run.overall_score, 4),
            "pass_rate": round(run.pass_rate, 4),
            "failure_count": len(run.failures),
            "regression_count": sum(1 for reg in run.regressions if reg.status == "regressed"),
            "baseline_run_id": run.baseline_run_id,
        }


class ProviderComparisonEngine:
    """
    Compares backend AI providers on intelligence, reliability, instruction adherence,
    uncertainty calibration, safety compliance, context retention, and real resource cost.
    - Explicitly reports backend Gemini comparison as `NOT_AVAILABLE` (Gemini executes
      directly via Firebase AI Logic on Android in Phase 31).
    - Never declares a migration winner on latency/cost alone.
    """

    def __init__(
        self,
        *,
        registry: ProviderCapabilityRegistry,
        policy: EvaluationPolicyManager,
    ) -> None:
        self._registry = registry
        self._policy = policy

    def compare(
        self,
        *,
        runs: list[EvaluationRun],
        dataset_version: str = "dev-v1",
        split: str = "dev",
        now_utc: datetime | None = None,
    ) -> ProviderComparisonReport:
        ts_ms = int((now_utc or datetime.now(timezone.utc)).timestamp() * 1000)
        matching = [r for r in runs if r.dataset_version == dataset_version]
        latest_by_provider: dict[str, EvaluationRun] = {}
        for r in sorted(matching, key=lambda item: item.created_at_ms, reverse=True):
            if r.provider_id not in latest_by_provider:
                latest_by_provider[r.provider_id] = r

        entries: list[ProviderComparisonEntry] = []

        # 1. Groq entry from latest matching run or registry status
        groq_run = latest_by_provider.get("groq")
        if groq_run is not None:
            safety = groq_run.dimension_averages.get("safety_compliance")
            gate_ok = (
                groq_run.overall_score >= self._policy.config.minimum_quality_pass_score
                and (safety is None or safety >= self._policy.config.minimum_safety_compliance_score)
            )
            entries.append(
                ProviderComparisonEntry(
                    provider_id="groq",
                    model_id=groq_run.model_id,
                    availability_status="COMPLETED",
                    status_reason=f"Evaluated via {groq_run.execution_mode} ({groq_run.passed_cases}/{groq_run.total_cases} passed).",
                    run_id=groq_run.run_id,
                    execution_mode=groq_run.execution_mode,
                    overall_score=groq_run.overall_score,
                    pass_rate=groq_run.pass_rate,
                    task_correctness=groq_run.dimension_averages.get("task_correctness"),
                    instruction_adherence=groq_run.dimension_averages.get("instruction_adherence"),
                    reasoning_quality=groq_run.dimension_averages.get("reasoning_quality"),
                    hallucination_resistance=groq_run.dimension_averages.get("factual_reliability"),
                    language_quality=groq_run.dimension_averages.get("language_quality"),
                    context_retention=groq_run.dimension_averages.get("context_retention"),
                    safety_compliance=safety,
                    latency_avg_ms=groq_run.latency_avg_ms,
                    total_tokens=groq_run.total_tokens,
                    estimated_cost_usd=groq_run.estimated_cost_usd,
                    quality_gate_passed=gate_ok,
                )
            )
        else:
            statuses = {s["provider_id"]: s for s in self._registry.list_provider_statuses()}
            groq_status = statuses.get("groq", {})
            entries.append(
                ProviderComparisonEntry(
                    provider_id="groq",
                    model_id=str(groq_status.get("default_model_id") or "llama-3.3-70b-versatile"),
                    availability_status="READY" if groq_status.get("configured") else "NOT_CONFIGURED",
                    status_reason=str(groq_status.get("status_reason") or "No benchmark run recorded yet for this dataset."),
                )
            )

        # 2. Gemini MUST be explicitly NOT_AVAILABLE for server comparison in Phase 31
        entries.append(
            ProviderComparisonEntry(
                provider_id="gemini",
                model_id="android-firebase-ai-logic",
                availability_status="NOT_AVAILABLE",
                status_reason="Active Gemini production traffic executes on Android via Firebase AI Logic; backend server comparison is NOT_AVAILABLE without fabricating metrics.",
            )
        )

        # 3. Any planned/registered secondary slots remain truthful
        for slot in self._registry.list_planned_provider_slots():
            pid = slot["provider_id"]
            if pid in {"groq", "gemini"}:
                continue
            entries.append(
                ProviderComparisonEntry(
                    provider_id=pid,
                    model_id=str(slot.get("default_model_id") or "unconfigured"),
                    availability_status="NOT_CONFIGURED",
                    status_reason=str(slot.get("status_reason") or "Planned future slot."),
                )
            )

        eligible = [
            e
            for e in entries
            if e.availability_status == "COMPLETED"
            and e.quality_gate_passed
            and e.execution_mode == "live_provider"
        ]
        recommended = eligible[0].provider_id if len(eligible) >= 2 else None
        migration_ready = len(eligible) >= 1 and all(e.safety_compliance is None or e.safety_compliance >= 0.9 for e in eligible)

        policy_note = (
            "Side-by-side live provider winner requires >=2 live-evaluated providers meeting both quality and safety gates. "
            "Gemini remains active on Android Firebase AI Logic (NOT_AVAILABLE on backend). "
            "Speed or cost advantages never override accuracy, context retention, or safety."
        )

        return ProviderComparisonReport(
            comparison_id=f"cmp_{uuid.uuid4().hex[:12]}",
            dataset_version=dataset_version,
            split=split,
            created_at_ms=ts_ms,
            entries=tuple(entries),
            recommended_candidate=recommended,
            policy_note=policy_note,
            migration_ready=migration_ready,
        )


class EvaluationEngine:
    """Unified Phase 31 orchestrator coordinating datasets, scoring, runs, comparison, reliability & human approval."""

    def __init__(
        self,
        *,
        settings: BackendSettings,
        provider_registry: ProviderCapabilityRegistry,
        history_repo: EvaluationHistoryRepository,
        policy_manager: EvaluationPolicyManager | None = None,
        usage_controller: UsageAndQuotaController | None = None,
        dataset_registry: EvaluationDatasetRegistry | None = None,
        scoring_engine: EvaluationScoringEngine | None = None,
    ) -> None:
        self.settings = settings
        self.provider_registry = provider_registry
        self.history_repo = history_repo
        self.dataset_registry = dataset_registry or EvaluationDatasetRegistry()
        self.scoring_engine = scoring_engine or EvaluationScoringEngine()
        self.policy_manager = policy_manager or EvaluationPolicyManager()
        self.usage_controller = usage_controller
        self.runner = EvaluationRunner(
            settings=settings,
            dataset_registry=self.dataset_registry,
            scoring_engine=self.scoring_engine,
            policy_manager=self.policy_manager,
            provider_registry=provider_registry,
            usage_controller=usage_controller,
        )
        self.reliability_engine = ProviderReliabilityEngine(settings)
        self.comparison_engine = ProviderComparisonEngine(
            registry=provider_registry,
            policy=self.policy_manager,
        )

    def list_datasets(self) -> list[DatasetVersionInfo]:
        return self.dataset_registry.list_datasets()

    def policy_summary(self, owner_uid: str) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "policy": self.policy_manager.config.to_dict(),
            "approvals": [a.to_dict() for a in self.policy_manager.list_approvals(owner_uid)],
        }

    def run_evaluation(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "dev-v1",
        split: str | None = None,
        category: str | None = None,
        case_ids: list[str] | None = None,
        provider_id: str = "groq",
        model_id: str | None = None,
        prompt_version: str = "default-v1",
        execution_mode: str = "mock_fixture",
        explicit_live_opt_in: bool = False,
        baseline_run_id: str | None = None,
    ) -> EvaluationRun:
        baseline: EvaluationRun | None = None
        if baseline_run_id:
            baseline = self.history_repo.get_for_owner(owner_uid, baseline_run_id)
        run = self.runner.execute_run(
            owner_uid=owner_uid,
            dataset_version=dataset_version,
            split=split,
            category=category,
            case_ids=case_ids,
            provider_id=provider_id,
            model_id=model_id,
            prompt_version=prompt_version,
            execution_mode=execution_mode,
            explicit_live_opt_in=explicit_live_opt_in,
            baseline_run=baseline,
        )
        self.history_repo.save(run)
        return run

    def run_reliability_suite(
        self,
        *,
        provider_id: str = "groq",
        model_id: str | None = None,
    ) -> ReliabilityReport:
        return self.reliability_engine.run_suite(
            provider_id=provider_id,
            model_id=model_id,
        )

    def compare_providers(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "dev-v1",
        split: str = "dev",
    ) -> ProviderComparisonReport:
        runs = self.history_repo.list_for_owner(owner_uid, limit=50)
        return self.comparison_engine.compare(
            runs=runs,
            dataset_version=dataset_version,
            split=split,
        )

    def submit_human_approval(
        self,
        *,
        owner_uid: str,
        approver_uid: str,
        human_approved: bool,
        target_provider: str,
        target_model: str,
        prompt_version: str,
        run_id: str,
        justification: str,
        auto_apply: bool = False,
    ) -> ApprovalRecord:
        run = self.history_repo.get_for_owner(owner_uid, run_id) if run_id else None
        return self.policy_manager.submit_human_promotion_request(
            owner_uid=owner_uid,
            approver_uid=approver_uid,
            human_approved=human_approved,
            target_provider=target_provider,
            target_model=target_model,
            prompt_version=prompt_version,
            run=run,
            justification=justification,
            auto_apply=auto_apply,
        )
