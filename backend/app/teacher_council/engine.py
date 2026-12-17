from __future__ import annotations

import threading
from typing import Any
import uuid

from app.core.config import BackendSettings
from app.providers.registry import ProviderCapabilityRegistry
from app.services.extensions import ExtensionContext, TeacherCouncilHook
from app.teacher_council.comparison import TeacherComparisonEngine
from app.teacher_council.coordinator import TeacherCostController, TeacherRequestCoordinator
from app.teacher_council.dataset_curation import DatasetCurationEngine
from app.teacher_council.evaluation import TeacherCouncilEvaluationEngine
from app.teacher_council.experiments import LearningExperimentManager, ModelGovernanceRegistry
from app.teacher_council.models import (
    DailySchedulerConfig,
    DatasetCategory,
    DatasetLicenseClass,
    QualityStatus,
    TeacherBudgetConfig,
    TeacherTaskKind,
    TeacherTaskRequest,
)
from app.teacher_council.quality_control import IndependentQualityController
from app.teacher_council.registry import TeacherRegistry, build_default_teacher_registry
from app.teacher_council.scheduler import DailyLearningScheduler


class TeacherCouncilEngine(TeacherCouncilHook):
    """
    Facade unifying all Phase 38 Teacher Council components and providing bounded,
    owner-isolated backend orchestration plus clean account deletion cleanup.
    """

    def __init__(
        self,
        *,
        settings: BackendSettings,
        provider_registry: ProviderCapabilityRegistry,
        research_engine: Any = None,
        teacher_registry: TeacherRegistry | None = None,
    ) -> None:
        self.settings = settings
        self.teacher_registry = teacher_registry or build_default_teacher_registry(
            settings=settings,
            provider_registry=provider_registry,
        )
        self.cost_controller = TeacherCostController(
            TeacherBudgetConfig(
                daily_budget_usd=settings.teacher_daily_budget_usd,
                monthly_budget_usd=settings.teacher_monthly_budget_usd,
                max_daily_requests=settings.teacher_max_daily_requests,
                max_tokens_per_request=settings.teacher_max_output_tokens,
                allow_private_conversation_learning=False,
                allow_auto_top_up=False,
            )
        )
        self.coordinator = TeacherRequestCoordinator(
            teacher_registry=self.teacher_registry,
            cost_controller=self.cost_controller,
        )
        self.comparison_engine = TeacherComparisonEngine(research_engine=research_engine)
        self.quality_controller = IndependentQualityController()
        self.curation_engine = DatasetCurationEngine()
        self.experiment_manager = LearningExperimentManager(self.curation_engine)
        self.model_registry = ModelGovernanceRegistry()
        self.scheduler = DailyLearningScheduler(
            teacher_registry=self.teacher_registry,
            coordinator=self.coordinator,
            comparison_engine=self.comparison_engine,
            quality_controller=self.quality_controller,
            curation_engine=self.curation_engine,
            default_config=DailySchedulerConfig(
                enabled=settings.teacher_scheduler_enabled,
                paused=False,
                schedule_hour_utc=settings.teacher_scheduler_hour_utc,
                schedule_minute_utc=settings.teacher_scheduler_minute_utc,
                max_teacher_requests_per_run=min(6, max(1, settings.teacher_max_daily_requests)),
                daily_spend_ceiling_usd=min(1.0, settings.teacher_daily_budget_usd),
                max_run_duration_seconds=settings.teacher_scheduler_max_duration_seconds,
                retry_limit=settings.teacher_scheduler_retry_limit,
            ),
        )
        self.eval_engine = TeacherCouncilEvaluationEngine()
        self._lock = threading.Lock()
        self._recent_comparisons: dict[str, list[dict[str, Any]]] = {}

    def run_learning_task(
        self,
        *,
        owner_uid: str,
        prompt: str,
        category: str = DatasetCategory.GENERAL_CONVERSATION.value,
        task_kind: TeacherTaskKind = TeacherTaskKind.MULTI_TEACHER_COMPARISON,
        teacher_ids: tuple[str, ...] = ("openai_teacher", "claude_teacher"),
        language: str = "en",
        requires_factual_verification: bool = False,
        includes_private_conversation: bool = False,
        explicit_user_opt_in: bool = False,
        source_origin: str = "synthetic_learning_prompt",
        dataset_version: str = "yuzin-sft-v1",
        auto_curate_top_candidate: bool = True,
        task_id: str | None = None,
        pre_cancelled: bool = False,
    ) -> dict[str, Any]:
        tid = task_id or f"tctask_{uuid.uuid4().hex[:10]}"
        req = TeacherTaskRequest(
            task_id=tid,
            owner_uid=owner_uid,
            prompt=prompt,
            category=category,
            task_kind=task_kind,
            teacher_ids=teacher_ids,
            language=language,
            requires_factual_verification=requires_factual_verification,
            includes_private_conversation=includes_private_conversation,
            explicit_user_opt_in=explicit_user_opt_in,
            source_origin=source_origin,
        )
        batch = self.coordinator.execute_task(req, pre_cancelled=pre_cancelled)
        comparison = None
        curated_candidate = None
        assessment = None

        succeeded = batch.successful_responses()
        if succeeded:
            comparison = self.comparison_engine.compare(task=req, responses=succeeded)
            with self._lock:
                self._recent_comparisons.setdefault(owner_uid, []).append(comparison.to_dict())
            if auto_curate_top_candidate:
                top_id = comparison.recommended_teacher_id or succeeded[0].teacher_id
                top_resp = next(r for r in succeeded if r.teacher_id == top_id)
                cand_id = f"cand_{uuid.uuid4().hex[:10]}"
                assessment = self.quality_controller.evaluate_candidate(
                    candidate_id=cand_id,
                    task=req,
                    response=top_resp,
                    comparison=comparison,
                    existing_hashes=self.curation_engine.known_hashes(owner_uid),
                )
                curated_candidate = self.curation_engine.curate_candidate(
                    owner_uid=owner_uid,
                    dataset_version=dataset_version,
                    category=category,
                    language=language,
                    prompt_text=batch.sanitized_prompt,
                    target_response=top_resp.content,
                    source_teacher_id=top_resp.teacher_id,
                    teacher_attribution=tuple(r.teacher_id for r in succeeded),
                    provenance=f"teacher_council_task:{tid}",
                    license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                    assessment=assessment,
                    includes_private_conversation=includes_private_conversation,
                    explicit_user_opt_in=explicit_user_opt_in,
                    source_origin=source_origin,
                    candidate_id=cand_id,
                )

        return {
            "contract_version": "v1",
            "batch": batch.to_dict(),
            "comparison": comparison.to_dict() if comparison else None,
            "quality_assessment": assessment.to_dict() if assessment else None,
            "curated_candidate": curated_candidate.to_dict() if curated_candidate else None,
        }

    def review_response(self, ctx: ExtensionContext, response_text: str) -> dict[str, Any] | None:
        """TeacherCouncilHook implementation: performs zero-cost local metadata tagging without calling paid APIs during chat."""
        return {
            "council_ready_teachers": self.teacher_registry.configured_teacher_ids(),
            "auto_learning_from_private_chat": False,
            "response_chars": len(response_text or ""),
            "request_id": ctx.request_id,
        }

    def get_status(self, owner_uid: str) -> dict[str, Any]:
        with self._lock:
            cmp_count = len(self._recent_comparisons.get(owner_uid, []))
        return {
            "contract_version": "v1",
            "production_chat_provider": "gemini",
            "auto_switching_enabled": False,
            "auto_promotion_disabled": True,
            "private_conversation_learning_blocked_by_default": True,
            "registry": self.teacher_registry.summary(),
            "budget": self.cost_controller.get_summary(owner_uid),
            "scheduler": self.scheduler.get_status(owner_uid),
            "dataset_summary": self.curation_engine.get_dataset_summary(owner_uid),
            "experiments_count": len(self.experiment_manager.list_experiments(owner_uid)),
            "models_count": len(self.model_registry.list_models(owner_uid)),
            "comparisons_count": cmp_count,
        }

    def clear_owner_state(self, owner_uid: str) -> int:
        cleared = 0
        cleared += self.coordinator.clear_owner_state(owner_uid)
        cleared += self.curation_engine.clear_owner_state(owner_uid)
        cleared += self.experiment_manager.clear_owner_state(owner_uid)
        cleared += self.model_registry.clear_owner_state(owner_uid)
        cleared += self.scheduler.clear_owner_state(owner_uid)
        with self._lock:
            cleared += len(self._recent_comparisons.get(owner_uid, []))
            self._recent_comparisons.pop(owner_uid, None)
        return cleared

    def shutdown(self, wait: bool = False) -> None:
        _ = wait
