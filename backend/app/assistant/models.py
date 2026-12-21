"""Pure-stdlib data models for Phase 42 Personal Assistant Intelligence."""

from dataclasses import dataclass, field
from enum import Enum
from typing import List, Optional


class TaskPriority(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"
    URGENT = "URGENT"

    @property
    def rank(self) -> int:
        return {"LOW": 1, "MEDIUM": 2, "HIGH": 3, "URGENT": 4}[self.value]


class TaskStatus(str, Enum):
    PENDING = "PENDING"
    IN_PROGRESS = "IN_PROGRESS"
    COMPLETED = "COMPLETED"
    CANCELLED = "CANCELLED"

    @property
    def is_terminal(self) -> bool:
        return self in (TaskStatus.COMPLETED, TaskStatus.CANCELLED)


class TaskRecurrence(str, Enum):
    NONE = "NONE"
    DAILY = "DAILY"
    WEEKDAYS = "WEEKDAYS"
    WEEKLY = "WEEKLY"
    MONTHLY = "MONTHLY"


class PlanItemKind(str, Enum):
    ACTUAL_SCHEDULED_EVENT = "ACTUAL_SCHEDULED_EVENT"
    SUGGESTED_TASK_SLOT = "SUGGESTED_TASK_SLOT"
    OVERDUE_CARRYOVER = "OVERDUE_CARRYOVER"


@dataclass
class PersonalTask:
    task_id: str
    owner_id: str
    title: str
    priority: TaskPriority = TaskPriority.MEDIUM
    status: TaskStatus = TaskStatus.PENDING
    category: str = "Personal"
    due_time_ms: Optional[int] = None
    estimated_minutes: Optional[int] = None
    recurrence: TaskRecurrence = TaskRecurrence.NONE
    provenance: str = "MANUAL"
    source_url: Optional[str] = None
    goal_id: Optional[str] = None
    updated_at_ms: int = 0

    @property
    def is_active(self) -> bool:
        return not self.status.is_terminal


@dataclass
class ScheduledCommitment:
    commitment_id: str
    owner_id: str
    title: str
    start_ms: int
    end_ms: int
    priority: TaskPriority = TaskPriority.MEDIUM


@dataclass
class DailyPlanItem:
    item_id: str
    title: str
    kind: PlanItemKind
    priority: TaskPriority = TaskPriority.MEDIUM
    start_ms: Optional[int] = None
    end_ms: Optional[int] = None
    due_time_ms: Optional[int] = None
    estimated_minutes: int = 30
    is_confirmed: bool = False
    reason: str = ""


@dataclass
class ScheduleConflict:
    first_title: str
    second_title: str
    overlap_start_ms: int
    overlap_end_ms: int
    severity: str = "WARNING"
    description: str = ""


@dataclass
class DailyPlanSummary:
    date_start_ms: int
    actual_events: List[DailyPlanItem] = field(default_factory=list)
    overdue_carryover: List[DailyPlanItem] = field(default_factory=list)
    suggested_slots: List[DailyPlanItem] = field(default_factory=list)
    conflicts: List[ScheduleConflict] = field(default_factory=list)
    has_user_window: bool = False
    honest_notes: List[str] = field(default_factory=list)
    total_pending: int = 0
