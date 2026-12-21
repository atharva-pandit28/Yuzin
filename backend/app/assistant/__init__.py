"""Phase 42 Personal Assistant Intelligence (pure-stdlib, zero extra dependencies)."""

from .models import (
    DailyPlanItem,
    DailyPlanSummary,
    PersonalTask,
    PlanItemKind,
    ScheduleConflict,
    TaskPriority,
    TaskRecurrence,
    TaskStatus,
)
from .planner import build_daily_plan, detect_conflicts
from .tasks import (
    compute_next_recurrence_due_ms,
    find_duplicate_task,
    normalize_title,
    resolve_task_references,
    validate_task_title,
)

__all__ = [
    "DailyPlanItem",
    "DailyPlanSummary",
    "PersonalTask",
    "PlanItemKind",
    "ScheduleConflict",
    "TaskPriority",
    "TaskRecurrence",
    "TaskStatus",
    "build_daily_plan",
    "compute_next_recurrence_due_ms",
    "detect_conflicts",
    "find_duplicate_task",
    "normalize_title",
    "resolve_task_references",
    "validate_task_title",
]
