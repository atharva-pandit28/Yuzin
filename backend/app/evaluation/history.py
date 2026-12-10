from __future__ import annotations

from typing import Any, Protocol

from app.core.errors import ForbiddenError, NotFoundError
from app.evaluation.models import (
    CaseResult,
    CategorySummary,
    DimensionScores,
    EvaluationRun,
    FailureAnalysisEntry,
    RegressionDelta,
)


class EvaluationHistoryStore(Protocol):
    def save_run(self, run: EvaluationRun) -> None:
        ...

    def get_run(self, owner_uid: str, run_id: str) -> EvaluationRun | None:
        ...

    def list_runs(self, owner_uid: str, limit: int = 25) -> list[EvaluationRun]:
        ...

    def delete_user_runs(self, owner_uid: str) -> int:
        ...


def run_from_dict(data: dict[str, Any]) -> EvaluationRun:
    cases = tuple(
        CaseResult(
            case_id=c["case_id"],
            category=c["category"],
            difficulty=c["difficulty"],
            split=c["split"],
            passed=bool(c["passed"]),
            overall_score=float(c["overall_score"]),
            dimensions=DimensionScores(
                scores=dict(c["dimensions"]["scores"]),
                notes=dict(c["dimensions"].get("notes") or {}),
            ),
            failure_category=c.get("failure_category"),
            failure_reason=c.get("failure_reason"),
            rule_findings=tuple(c.get("rule_findings") or ()),
            ai_judge_note=c.get("ai_judge_note"),
            latency_ms=c.get("latency_ms"),
            prompt_tokens=c.get("prompt_tokens"),
            completion_tokens=c.get("completion_tokens"),
            total_tokens=c.get("total_tokens"),
            tokens_reported_by_provider=bool(c.get("tokens_reported_by_provider", False)),
            estimated_cost_usd=c.get("estimated_cost_usd"),
            response_preview_redacted=str(c.get("response_preview_redacted") or ""),
        )
        for c in (data.get("case_results") or [])
    )
    cats = tuple(
        CategorySummary(
            category=c["category"],
            total_cases=int(c["total_cases"]),
            passed_cases=int(c["passed_cases"]),
            average_score=float(c["average_score"]),
            pass_rate=float(c["pass_rate"]),
        )
        for c in (data.get("category_summaries") or [])
    )
    fails = tuple(
        FailureAnalysisEntry(
            case_id=f["case_id"],
            category=f["category"],
            failure_category=f["failure_category"],
            reason=f["reason"],
            overall_score=float(f["overall_score"]),
        )
        for f in (data.get("failures") or [])
    )
    regs = tuple(
        RegressionDelta(
            case_id=r["case_id"],
            category=r["category"],
            baseline_score=float(r["baseline_score"]),
            current_score=float(r["current_score"]),
            delta=float(r["delta"]),
            status=r["status"],
        )
        for r in (data.get("regressions") or [])
    )
    return EvaluationRun(
        run_id=data["run_id"],
        owner_uid=data["owner_uid"],
        status=data["status"],
        execution_mode=data["execution_mode"],
        provider_id=data["provider_id"],
        model_id=data["model_id"],
        dataset_id=data["dataset_id"],
        dataset_version=data["dataset_version"],
        split=data["split"],
        prompt_version=data["prompt_version"],
        created_at_ms=int(data["created_at_ms"]),
        total_cases=int(data["total_cases"]),
        passed_cases=int(data["passed_cases"]),
        overall_score=float(data["overall_score"]),
        pass_rate=float(data["pass_rate"]),
        category_summaries=cats,
        dimension_averages=dict(data.get("dimension_averages") or {}),
        failures=fails,
        case_results=cases,
        latency_avg_ms=data.get("latency_avg_ms"),
        latency_p50_ms=data.get("latency_p50_ms"),
        latency_p95_ms=data.get("latency_p95_ms"),
        total_tokens=data.get("total_tokens"),
        estimated_cost_usd=data.get("estimated_cost_usd"),
        baseline_run_id=data.get("baseline_run_id"),
        regressions=regs,
        status_reason=str(data.get("status_reason") or ""),
    )


class EvaluationHistoryRepository:
    """
    Owner-isolated evaluation run history repository.
    Delegates persistence to `EvaluationHistoryStore` (Memory, SQLite WAL, or Firestore)
    without exposing any run across different Firebase UIDs.
    """

    def __init__(self, store: EvaluationHistoryStore) -> None:
        self._store = store

    def save(self, run: EvaluationRun) -> None:
        self._store.save_run(run)

    def get_for_owner(self, owner_uid: str, run_id: str) -> EvaluationRun:
        if not owner_uid.strip():
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")
        found = self._store.get_run(owner_uid, run_id)
        if found is None:
            raise NotFoundError("EVAL_RUN_NOT_FOUND", f"Evaluation run '{run_id}' was not found for this account.")
        if found.owner_uid != owner_uid:
            raise ForbiddenError("EVAL_RUN_OWNERSHIP_VIOLATION", "Access denied to this evaluation run.")
        return found

    def list_for_owner(self, owner_uid: str, limit: int = 25) -> list[EvaluationRun]:
        if not owner_uid.strip():
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")
        return self._store.list_runs(owner_uid, limit=max(1, min(limit, 100)))

    def delete_all_for_owner(self, owner_uid: str) -> int:
        if not owner_uid.strip():
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")
        return self._store.delete_user_runs(owner_uid)
