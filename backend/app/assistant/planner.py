"""Deterministic daily planner mirroring Android DailyPlanningEngine truthfulness rules."""

from __future__ import annotations

import datetime
from typing import List, Optional, Tuple

from .models import (
    DailyPlanItem,
    DailyPlanSummary,
    PersonalTask,
    PlanItemKind,
    ScheduledCommitment,
    ScheduleConflict,
    TaskPriority,
)


def _day_bounds_utc_ms(epoch_ms: int) -> Tuple[int, int]:
    dt = datetime.datetime.fromtimestamp(epoch_ms / 1000.0, tz=datetime.timezone.utc)
    start = datetime.datetime(dt.year, dt.month, dt.day, 0, 0, 0, tzinfo=datetime.timezone.utc)
    end = datetime.datetime(dt.year, dt.month, dt.day, 23, 59, 59, 999000, tzinfo=datetime.timezone.utc)
    return int(start.timestamp() * 1000), int(end.timestamp() * 1000)


def detect_conflicts(
    actual_events: List[DailyPlanItem],
    due_today_tasks: List[PersonalTask],
) -> List[ScheduleConflict]:
    conflicts: List[ScheduleConflict] = []
    for i in range(len(actual_events)):
        a = actual_events[i]
        if a.start_ms is None or a.end_ms is None:
            continue
        for j in range(i + 1, len(actual_events)):
            b = actual_events[j]
            if b.start_ms is None or b.end_ms is None:
                continue
            ov_start = max(a.start_ms, b.start_ms)
            ov_end = min(a.end_ms, b.end_ms)
            if ov_start < ov_end:
                conflicts.append(
                    ScheduleConflict(
                        first_title=a.title,
                        second_title=b.title,
                        overlap_start_ms=ov_start,
                        overlap_end_ms=ov_end,
                        severity="WARNING",
                        description=f'"{a.title}" overlaps with "{b.title}".',
                    )
                )
    for event in actual_events:
        if event.start_ms is None or event.end_ms is None:
            continue
        for task in due_today_tasks:
            if task.due_time_ms is not None and event.start_ms <= task.due_time_ms < event.end_ms:
                conflicts.append(
                    ScheduleConflict(
                        first_title=event.title,
                        second_title=task.title,
                        overlap_start_ms=task.due_time_ms,
                        overlap_end_ms=event.end_ms,
                        severity="INFO",
                        description=f'Task "{task.title}" is due during "{event.title}".',
                    )
                )
    return conflicts


def build_daily_plan(
    owner_id: str,
    tasks: List[PersonalTask],
    commitments: List[ScheduledCommitment],
    now_ms: int,
    available_start_ms: Optional[int] = None,
    available_end_ms: Optional[int] = None,
) -> DailyPlanSummary:
    day_start, day_end = _day_bounds_utc_ms(now_ms)

    active = [t for t in tasks if t.owner_id == owner_id and t.is_active]
    overdue = [t for t in active if t.due_time_ms is not None and t.due_time_ms < now_ms]
    due_today = [t for t in active if t.due_time_ms is not None and now_ms <= t.due_time_ms <= day_end]
    prioritized_non_overdue = sorted(
        [t for t in active if t not in overdue and (t in due_today or t.priority in (TaskPriority.HIGH, TaskPriority.URGENT))],
        key=lambda t: (-t.priority.rank, t.due_time_ms if t.due_time_ms is not None else float("inf")),
    )

    actual_events = [
        DailyPlanItem(
            item_id=f"evt_{c.commitment_id}",
            title=c.title,
            kind=PlanItemKind.ACTUAL_SCHEDULED_EVENT,
            priority=c.priority,
            start_ms=c.start_ms,
            end_ms=c.end_ms,
            due_time_ms=c.start_ms,
            is_confirmed=True,
            reason="Actual scheduled commitment",
        )
        for c in sorted(
            [x for x in commitments if x.owner_id == owner_id and day_start <= x.start_ms <= day_end],
            key=lambda x: x.start_ms,
        )
    ]

    overdue_carryover = [
        DailyPlanItem(
            item_id=f"overdue_{t.task_id}",
            title=t.title,
            kind=PlanItemKind.OVERDUE_CARRYOVER,
            priority=t.priority,
            due_time_ms=t.due_time_ms,
            estimated_minutes=t.estimated_minutes or 30,
            is_confirmed=False,
            reason="Overdue task — review before rescheduling",
        )
        for t in sorted(overdue, key=lambda t: (-t.priority.rank, t.due_time_ms or 0))
    ]

    conflicts = detect_conflicts(actual_events, due_today)
    honest_notes: List[str] = []
    has_window = (
        available_start_ms is not None
        and available_end_ms is not None
        and available_end_ms > available_start_ms
    )

    suggested_slots: List[DailyPlanItem] = []
    if has_window and available_start_ms is not None and available_end_ms is not None:
        honest_notes.append("Suggested slots are placed only inside your supplied availability window.")
        busy = sorted(
            (max(e.start_ms, available_start_ms), min(e.end_ms, available_end_ms))
            for e in actual_events
            if e.start_ms is not None
            and e.end_ms is not None
            and e.end_ms > available_start_ms
            and e.start_ms < available_end_ms
        )
        gaps: List[Tuple[int, int]] = []
        cursor = available_start_ms
        for bs, be in busy:
            if bs > cursor:
                gaps.append((cursor, bs))
            if be > cursor:
                cursor = be
        if cursor < available_end_ms:
            gaps.append((cursor, available_end_ms))

        gap_idx = 0
        gap_cursor = gaps[0][0] if gaps else available_end_ms
        for task in prioritized_non_overdue:
            est_min = task.estimated_minutes or 30
            needed_ms = est_min * 60 * 1000
            while gap_idx < len(gaps) and gap_cursor + needed_ms > gaps[gap_idx][1]:
                gap_idx += 1
                if gap_idx < len(gaps):
                    gap_cursor = gaps[gap_idx][0]
            if gap_idx >= len(gaps):
                honest_notes.append("Some tasks did not fit inside your supplied availability window.")
                break
            suggested_slots.append(
                DailyPlanItem(
                    item_id=f"sug_{task.task_id}",
                    title=task.title,
                    kind=PlanItemKind.SUGGESTED_TASK_SLOT,
                    priority=task.priority,
                    start_ms=gap_cursor,
                    end_ms=gap_cursor + needed_ms,
                    due_time_ms=task.due_time_ms,
                    estimated_minutes=est_min,
                    is_confirmed=False,
                    reason="Suggested slot in user-provided window",
                )
            )
            gap_cursor += needed_ms
    else:
        honest_notes.append(
            "No availability window connected; returning priority order without fabricated time slots."
        )
        for task in prioritized_non_overdue[:8]:
            suggested_slots.append(
                DailyPlanItem(
                    item_id=f"sug_{task.task_id}",
                    title=task.title,
                    kind=PlanItemKind.SUGGESTED_TASK_SLOT,
                    priority=task.priority,
                    due_time_ms=task.due_time_ms,
                    estimated_minutes=task.estimated_minutes or 30,
                    is_confirmed=False,
                    reason="Suggested focus priority",
                )
            )

    return DailyPlanSummary(
        date_start_ms=day_start,
        actual_events=actual_events,
        overdue_carryover=overdue_carryover,
        suggested_slots=suggested_slots,
        conflicts=conflicts,
        has_user_window=has_window,
        honest_notes=honest_notes,
        total_pending=len(active),
    )
