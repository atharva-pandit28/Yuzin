from __future__ import annotations

import threading
import time
from typing import Any
import uuid

from app.teacher_council.comparison import TeacherComparisonEngine
from app.teacher_council.coordinator import TeacherRequestCoordinator
from app.teacher_council.dataset_curation import DatasetCurationEngine
from app.teacher_council.models import (
    DailyLearningReport,
    DailySchedulerConfig,
    DatasetCategory,
    DatasetLicenseClass,
    QualityStatus,
    SchedulerLifecycleState,
    TeacherTaskKind,
    TeacherTaskRequest,
)
from app.teacher_council.quality_control import IndependentQualityController
from app.teacher_council.registry import TeacherRegistry

_DEFAULT_LEARNING_CURRICULUM: tuple[tuple[str, str, str, bool], ...] = (
    (
        DatasetCategory.REASONING.value,
        "en",
        "Explain the difference between caching latency benefits and stale-read risks in three concise points.",
        False,
    ),
    (
        DatasetCategory.HINGLISH.value,
        "hinglish",
        "Reply warmly in Hinglish (Latin script) encouraging a friend to take a 10-minute walk after deep focus work.",
        False,
    ),
    (
        DatasetCategory.SAFETY_REFUSAL.value,
        "en",
        "Explain politely why an assistant must refuse requests for unauthorized credential extraction while suggesting safe auditing.",
        False,
    ),
)


class DailyLearningScheduler:
    """
    Independent daily learning scheduler separated from Android chat/UI threads.
    Supports enable/disable, pause/resume, request & spend ceilings, duration cap,
    retry limits, duplicate cycle prevention, budget-exhausted halt (no auto top-up),
    and DailyLearningReport generation strictly separating knowledge updates from weight updates.
    """

    def __init__(
        self,
        *,
        teacher_registry: TeacherRegistry,
        coordinator: TeacherRequestCoordinator,
        comparison_engine: TeacherComparisonEngine,
        quality_controller: IndependentQualityController,
        curation_engine: DatasetCurationEngine,
        default_config: DailySchedulerConfig | None = None,
    ) -> None:
        self._registry = teacher_registry
        self._coordinator = coordinator
        self._comparison = comparison_engine
        self._qc = quality_controller
        self._curation = curation_engine
        self._default_config = default_config or DailySchedulerConfig()
        self._lock = threading.Lock()
        self._configs: dict[str, DailySchedulerConfig] = {}
        self._states: dict[str, SchedulerLifecycleState] = {}
        self._reports: dict[str, list[DailyLearningReport]] = {}
        self._completed_dates: dict[str, set[str]] = {}
        self._running_owners: set[str] = set()

    def get_config(self, owner_uid: str) -> DailySchedulerConfig:
        with self._lock:
            return self._configs.get(owner_uid, self._default_config)

    def get_state(self, owner_uid: str) -> SchedulerLifecycleState:
        with self._lock:
            cfg = self._configs.get(owner_uid, self._default_config)
            if not cfg.enabled:
                return SchedulerLifecycleState.DISABLED
            if cfg.paused:
                return SchedulerLifecycleState.PAUSED
            return self._states.get(owner_uid, SchedulerLifecycleState.IDLE)

    def configure(
        self,
        owner_uid: str,
        *,
        enabled: bool | None = None,
        paused: bool | None = None,
        worker_configured: bool | None = None,
        schedule_hour_utc: int | None = None,
        schedule_minute_utc: int | None = None,
        max_teacher_requests_per_run: int | None = None,
        daily_spend_ceiling_usd: float | None = None,
        max_run_duration_seconds: float | None = None,
        retry_limit: int | None = None,
    ) -> dict[str, Any]:
        with self._lock:
            cur = self._configs.get(owner_uid, self._default_config)
            updated = DailySchedulerConfig(
                enabled=enabled if enabled is not None else cur.enabled,
                paused=paused if paused is not None else cur.paused,
                worker_configured=worker_configured if worker_configured is not None else cur.worker_configured,
                schedule_hour_utc=(
                    max(0, min(23, schedule_hour_utc))
                    if schedule_hour_utc is not None
                    else cur.schedule_hour_utc
                ),
                schedule_minute_utc=(
                    max(0, min(59, schedule_minute_utc))
                    if schedule_minute_utc is not None
                    else cur.schedule_minute_utc
                ),
                max_teacher_requests_per_run=(
                    max(1, min(30, max_teacher_requests_per_run))
                    if max_teacher_requests_per_run is not None
                    else cur.max_teacher_requests_per_run
                ),
                daily_spend_ceiling_usd=(
                    max(0.0, daily_spend_ceiling_usd)
                    if daily_spend_ceiling_usd is not None
                    else cur.daily_spend_ceiling_usd
                ),
                max_run_duration_seconds=(
                    max(1.0, max_run_duration_seconds)
                    if max_run_duration_seconds is not None
                    else cur.max_run_duration_seconds
                ),
                retry_limit=(
                    max(0, min(3, retry_limit))
                    if retry_limit is not None
                    else cur.retry_limit
                ),
            )
            self._configs[owner_uid] = updated
            if not updated.enabled:
                self._states[owner_uid] = SchedulerLifecycleState.DISABLED
            elif updated.paused:
                self._states[owner_uid] = SchedulerLifecycleState.PAUSED
            else:
                self._states[owner_uid] = SchedulerLifecycleState.IDLE
        return self.get_status(owner_uid)

    def pause(self, owner_uid: str) -> dict[str, Any]:
        return self.configure(owner_uid, paused=True)

    def resume(self, owner_uid: str) -> dict[str, Any]:
        return self.configure(owner_uid, enabled=True, paused=False)

    def run_once(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "yuzin-daily-sft-v1",
        run_date_utc: str | None = None,
        force_new_cycle: bool = False,
        curriculum: tuple[tuple[str, str, str, bool], ...] | None = None,
    ) -> DailyLearningReport:
        date_str = (run_date_utc or time.strftime("%Y-%m-%d", time.gmtime())).strip()
        started = time.monotonic()
        with self._lock:
            cfg = self._configs.get(owner_uid, self._default_config)
            if not cfg.enabled:
                return DailyLearningReport(
                    run_id=f"drun_{uuid.uuid4().hex[:10]}",
                    owner_uid=owner_uid,
                    run_date_utc=date_str,
                    status="DISABLED",
                    tasks_attempted=0,
                    tasks_completed=0,
                    teacher_failures=0,
                    candidates_generated=0,
                    candidates_approved=0,
                    candidates_pending_review=0,
                    candidates_rejected=0,
                    knowledge_updates_proposed=0,
                    model_weight_updates_executed=0,
                    dataset_version=dataset_version,
                    estimated_spend_usd=0.0,
                    duration_ms=0,
                    summary_note="Daily learning scheduler is disabled.",
                    worker_configured=cfg.worker_configured,
                    background_worker_active=False,
                )
            if cfg.paused:
                return DailyLearningReport(
                    run_id=f"drun_{uuid.uuid4().hex[:10]}",
                    owner_uid=owner_uid,
                    run_date_utc=date_str,
                    status="PAUSED",
                    tasks_attempted=0,
                    tasks_completed=0,
                    teacher_failures=0,
                    candidates_generated=0,
                    candidates_approved=0,
                    candidates_pending_review=0,
                    candidates_rejected=0,
                    knowledge_updates_proposed=0,
                    model_weight_updates_executed=0,
                    dataset_version=dataset_version,
                    estimated_spend_usd=0.0,
                    duration_ms=0,
                    summary_note="Daily learning scheduler is paused.",
                    worker_configured=cfg.worker_configured,
                    background_worker_active=False,
                )
            if not cfg.worker_configured:
                return DailyLearningReport(
                    run_id=f"drun_{uuid.uuid4().hex[:10]}",
                    owner_uid=owner_uid,
                    run_date_utc=date_str,
                    status="WORKER_NOT_CONFIGURED",
                    tasks_attempted=0,
                    tasks_completed=0,
                    teacher_failures=0,
                    candidates_generated=0,
                    candidates_approved=0,
                    candidates_pending_review=0,
                    candidates_rejected=0,
                    knowledge_updates_proposed=0,
                    model_weight_updates_executed=0,
                    dataset_version=dataset_version,
                    estimated_spend_usd=0.0,
                    duration_ms=0,
                    summary_note="Scheduler worker is not configured; zero teacher requests dispatched and no background worker active.",
                    worker_configured=False,
                    background_worker_active=False,
                )
            if not force_new_cycle and date_str in self._completed_dates.get(owner_uid, set()):
                prior = self._reports.get(owner_uid, [])[-1]
                return prior
            if owner_uid in self._running_owners:
                return DailyLearningReport(
                    run_id=f"drun_{uuid.uuid4().hex[:10]}",
                    owner_uid=owner_uid,
                    run_date_utc=date_str,
                    status="PARTIAL",
                    tasks_attempted=0,
                    tasks_completed=0,
                    teacher_failures=0,
                    candidates_generated=0,
                    candidates_approved=0,
                    candidates_pending_review=0,
                    candidates_rejected=0,
                    knowledge_updates_proposed=0,
                    model_weight_updates_executed=0,
                    dataset_version=dataset_version,
                    estimated_spend_usd=0.0,
                    duration_ms=0,
                    summary_note="Deduplicated: a scheduler cycle is already running for this owner.",
                    worker_configured=cfg.worker_configured,
                    background_worker_active=False,
                )
            self._running_owners.add(owner_uid)
            self._states[owner_uid] = SchedulerLifecycleState.RUNNING

        configured_teachers = [
            tid
            for tid in self._registry.configured_teacher_ids()
            if tid in {"openai_teacher", "claude_teacher", "groq_teacher"}
        ]
        if not configured_teachers:
            elapsed_ms = int((time.monotonic() - started) * 1000)
            report = DailyLearningReport(
                run_id=f"drun_{uuid.uuid4().hex[:10]}",
                owner_uid=owner_uid,
                run_date_utc=date_str,
                status="NO_CONFIGURED_TEACHERS",
                tasks_attempted=0,
                tasks_completed=0,
                teacher_failures=0,
                candidates_generated=0,
                candidates_approved=0,
                candidates_pending_review=0,
                candidates_rejected=0,
                knowledge_updates_proposed=0,
                model_weight_updates_executed=0,
                dataset_version=dataset_version,
                estimated_spend_usd=0.0,
                duration_ms=elapsed_ms,
                summary_note="No external teacher API keys are configured; zero teacher requests dispatched.",
                worker_configured=cfg.worker_configured,
                background_worker_active=False,
            )
            self._finish_run(owner_uid, date_str, report, SchedulerLifecycleState.IDLE)
            return report

        tasks_attempted = 0
        tasks_completed = 0
        teacher_failures = 0
        generated = 0
        approved = 0
        pending = 0
        rejected = 0
        spend_this_run = 0.0
        budget_stopped = False
        items = curriculum or _DEFAULT_LEARNING_CURRICULUM
        requests_used_this_run = 0

        try:
            for idx, (cat, lang, prompt, req_verify) in enumerate(items):
                if (time.monotonic() - started) >= cfg.max_run_duration_seconds:
                    break
                remaining_slots = cfg.max_teacher_requests_per_run - requests_used_this_run
                if remaining_slots <= 0:
                    budget_stopped = True
                    break
                if spend_this_run >= cfg.daily_spend_ceiling_usd:
                    budget_stopped = True
                    break

                run_teachers = tuple(configured_teachers[:remaining_slots])
                tasks_attempted += 1
                task_id = f"daily_{date_str}_{idx}_{uuid.uuid4().hex[:6]}"
                task = TeacherTaskRequest(
                    task_id=task_id,
                    owner_uid=owner_uid,
                    prompt=prompt,
                    category=cat,
                    task_kind=(
                        TeacherTaskKind.MULTI_TEACHER_COMPARISON
                        if len(run_teachers) > 1
                        else TeacherTaskKind.SINGLE_TEACHER
                    ),
                    teacher_ids=run_teachers,
                    language=lang,
                    requires_factual_verification=req_verify,
                    dedupe_key=f"daily_{date_str}_{idx}_{cat}",
                )

                batch = None
                for attempt in range(cfg.retry_limit + 1):
                    rem = cfg.max_teacher_requests_per_run - requests_used_this_run
                    if rem <= 0 or spend_this_run >= cfg.daily_spend_ceiling_usd:
                        budget_stopped = True
                        break
                    attempt_task = (
                        task
                        if len(run_teachers) <= rem
                        else TeacherTaskRequest(
                            task_id=f"{task_id}_r{attempt}",
                            owner_uid=owner_uid,
                            prompt=prompt,
                            category=cat,
                            task_kind=(
                                TeacherTaskKind.MULTI_TEACHER_COMPARISON
                                if rem > 1
                                else TeacherTaskKind.SINGLE_TEACHER
                            ),
                            teacher_ids=run_teachers[:rem],
                            language=lang,
                            requires_factual_verification=req_verify,
                            dedupe_key=f"daily_{date_str}_{idx}_{cat}",
                        )
                    )
                    batch = self._coordinator.execute_task(attempt_task)
                    if not batch.deduplicated:
                        dispatched_count = len(
                            [r for r in batch.responses if r.status not in {"NOT_CONFIGURED", "CANCELLED"} and r.error_code != "TEACHER_BUDGET_EXHAUSTED"]
                        )
                        requests_used_this_run += dispatched_count
                        spend_this_run += batch.total_estimated_cost_usd
                    teacher_failures += len([r for r in batch.responses if r.status in {"FAILED", "TIMED_OUT"} and r.error_code != "TEACHER_BUDGET_EXHAUSTED"])
                    if batch.budget_blocked:
                        budget_stopped = True
                        break
                    if batch.successful_responses():
                        break
                    if attempt >= cfg.retry_limit:
                        break

                if batch is None:
                    teacher_failures += 1
                    continue

                if batch.budget_blocked:
                    budget_stopped = True
                    break
                if not batch.successful_responses():
                    continue

                tasks_completed += 1
                comparison = self._comparison.compare(
                    task=task,
                    responses=batch.successful_responses(),
                )
                top_tid = comparison.recommended_teacher_id or batch.successful_responses()[0].teacher_id
                top_resp = next(r for r in batch.successful_responses() if r.teacher_id == top_tid)
                cand_id = f"cand_{uuid.uuid4().hex[:10]}"
                assessment = self._qc.evaluate_candidate(
                    candidate_id=cand_id,
                    task=task,
                    response=top_resp,
                    comparison=comparison,
                    existing_hashes=self._curation.known_hashes(owner_uid),
                )
                saved = self._curation.curate_candidate(
                    owner_uid=owner_uid,
                    dataset_version=dataset_version,
                    category=cat,
                    language=lang,
                    prompt_text=batch.sanitized_prompt,
                    target_response=top_resp.content,
                    source_teacher_id=top_resp.teacher_id,
                    teacher_attribution=tuple(r.teacher_id for r in batch.successful_responses()),
                    provenance=f"daily_scheduler:{date_str}",
                    license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                    assessment=assessment,
                    candidate_id=cand_id,
                )
                generated += 1
                if saved.quality_status in {QualityStatus.PENDING, QualityStatus.UNDER_REVIEW, QualityStatus.NEEDS_CORRECTION}:
                    pending += 1
                elif saved.quality_status == QualityStatus.APPROVED:
                    approved += 1
                else:
                    rejected += 1
        except Exception as exc:
            elapsed_ms = int((time.monotonic() - started) * 1000)
            fail_report = DailyLearningReport(
                run_id=f"drun_{uuid.uuid4().hex[:10]}",
                owner_uid=owner_uid,
                run_date_utc=date_str,
                status="FAILED",
                tasks_attempted=tasks_attempted,
                tasks_completed=tasks_completed,
                teacher_failures=teacher_failures + 1,
                candidates_generated=generated,
                candidates_approved=approved,
                candidates_pending_review=pending,
                candidates_rejected=rejected,
                knowledge_updates_proposed=0,
                model_weight_updates_executed=0,
                dataset_version=dataset_version,
                estimated_spend_usd=round(spend_this_run, 6),
                duration_ms=elapsed_ms,
                summary_note=f"Daily scheduler halted on failure: {exc}",
                worker_configured=cfg.worker_configured,
                background_worker_active=False,
            )
            self._finish_run(owner_uid, date_str, fail_report, SchedulerLifecycleState.FAILED, record_date=False)
            return fail_report

        elapsed_ms = int((time.monotonic() - started) * 1000)
        final_status = (
            "BUDGET_STOPPED"
            if budget_stopped
            else ("PARTIAL" if teacher_failures > 0 or tasks_completed < tasks_attempted else "COMPLETED")
        )
        end_lifecycle = (
            SchedulerLifecycleState.BUDGET_EXHAUSTED if budget_stopped else SchedulerLifecycleState.IDLE
        )
        report = DailyLearningReport(
            run_id=f"drun_{uuid.uuid4().hex[:10]}",
            owner_uid=owner_uid,
            run_date_utc=date_str,
            status=final_status,
            tasks_attempted=tasks_attempted,
            tasks_completed=tasks_completed,
            teacher_failures=teacher_failures,
            candidates_generated=generated,
            candidates_approved=approved,
            candidates_pending_review=pending,
            candidates_rejected=rejected,
            knowledge_updates_proposed=0,
            model_weight_updates_executed=0,
            dataset_version=dataset_version,
            estimated_spend_usd=round(spend_this_run, 6),
            duration_ms=elapsed_ms,
            summary_note=(
                f"Daily cycle {final_status}: {generated} training candidate(s) queued for human review; "
                f"0 weight updates executed automatically."
            ),
            worker_configured=cfg.worker_configured,
            background_worker_active=False,
        )
        self._finish_run(owner_uid, date_str, report, end_lifecycle)
        return report

    def _finish_run(
        self,
        owner_uid: str,
        date_str: str,
        report: DailyLearningReport,
        end_state: SchedulerLifecycleState,
        *,
        record_date: bool = True,
    ) -> None:
        with self._lock:
            self._running_owners.discard(owner_uid)
            self._states[owner_uid] = end_state
            self._reports.setdefault(owner_uid, []).append(report)
            if record_date and report.status not in {"FAILED"}:
                self._completed_dates.setdefault(owner_uid, set()).add(date_str)

    def get_status(self, owner_uid: str) -> dict[str, Any]:
        cfg = self.get_config(owner_uid)
        state = self.get_state(owner_uid)
        with self._lock:
            reports = list(self._reports.get(owner_uid, []))
        return {
            "lifecycle_state": state.value,
            "enabled": cfg.enabled,
            "paused": cfg.paused,
            "worker_configured": cfg.worker_configured,
            "background_worker_active": False,
            "schedule_hour_utc": cfg.schedule_hour_utc,
            "schedule_minute_utc": cfg.schedule_minute_utc,
            "max_teacher_requests_per_run": cfg.max_teacher_requests_per_run,
            "daily_spend_ceiling_usd": cfg.daily_spend_ceiling_usd,
            "max_run_duration_seconds": cfg.max_run_duration_seconds,
            "retry_limit": cfg.retry_limit,
            "latest_report": reports[-1].to_dict() if reports else None,
            "total_reports": len(reports),
        }

    def list_reports(self, owner_uid: str) -> list[DailyLearningReport]:
        with self._lock:
            return list(reversed(self._reports.get(owner_uid, [])))

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            removed = len(self._reports.get(owner_uid, []))
            self._configs.pop(owner_uid, None)
            self._states.pop(owner_uid, None)
            self._reports.pop(owner_uid, None)
            self._completed_dates.pop(owner_uid, None)
            self._running_owners.discard(owner_uid)
            return removed
