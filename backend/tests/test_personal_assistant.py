"""Pure-stdlib unit tests for Phase 42 backend Personal Assistant Intelligence."""

import datetime
import unittest

from app.agent.registry import AgentToolRegistry
from app.assistant import (
    PlanItemKind,
    TaskPriority,
    TaskRecurrence,
    TaskStatus,
    build_daily_plan,
    compute_next_recurrence_due_ms,
    detect_conflicts,
    find_duplicate_task,
    normalize_title,
    resolve_task_references,
    validate_task_title,
)
from app.assistant.models import PersonalTask, ScheduledCommitment


def _utc_ms(year: int, month: int, day: int, hour: int, minute: int = 0) -> int:
    return int(
        datetime.datetime(year, month, day, hour, minute, tzinfo=datetime.timezone.utc).timestamp() * 1000
    )


class TestPersonalAssistantBackend(unittest.TestCase):
    def test_title_validation_and_normalization(self) -> None:
        self.assertEqual(normalize_title("  Study!!   Math-101  "), "study math 101")
        ok, err = validate_task_title("   ")
        self.assertFalse(ok)
        self.assertIsNotNone(err)
        ok2, _ = validate_task_title("x" * 205)
        self.assertFalse(ok2)
        ok3, err3 = validate_task_title("Finish chapter 4 notes")
        self.assertTrue(ok3)
        self.assertIsNone(err3)

    def test_duplicate_prevention_respects_owner_and_status(self) -> None:
        existing = [
            PersonalTask(task_id="t1", owner_id="alice", title="Buy groceries", status=TaskStatus.PENDING),
            PersonalTask(task_id="t2", owner_id="alice", title="Old chore", status=TaskStatus.COMPLETED),
        ]
        dup = find_duplicate_task("alice", "buy groceries!", None, existing)
        self.assertIsNotNone(dup)
        self.assertEqual(dup.task_id, "t1")
        # Different owner must not collide
        self.assertIsNone(find_duplicate_task("bob", "Buy groceries", None, existing))
        # Completed task must not block re-adding
        self.assertIsNone(find_duplicate_task("alice", "Old chore", None, existing))

    def test_recurrence_rollover_weekdays_and_monthly(self) -> None:
        # Friday 2026-12-18 09:00 UTC -> next weekday is Monday 2026-12-21
        friday = _utc_ms(2026, 12, 18, 9)
        next_wd = compute_next_recurrence_due_ms(friday, TaskRecurrence.WEEKDAYS, friday)
        dt = datetime.datetime.fromtimestamp(next_wd / 1000.0, tz=datetime.timezone.utc)
        self.assertEqual(dt.weekday(), 0)
        self.assertEqual(dt.day, 21)

        # Jan 31 -> Feb 28 (clamped)
        jan31 = _utc_ms(2026, 1, 31, 10)
        next_m = compute_next_recurrence_due_ms(jan31, TaskRecurrence.MONTHLY, jan31)
        dt_m = datetime.datetime.fromtimestamp(next_m / 1000.0, tz=datetime.timezone.utc)
        self.assertEqual((dt_m.year, dt_m.month, dt_m.day), (2026, 2, 28))

    def test_reference_resolution_ordinals_and_owner_isolation(self) -> None:
        tasks = [
            PersonalTask(task_id="1", owner_id="u1", title="Read paper"),
            PersonalTask(task_id="2", owner_id="u1", title="Study calculus"),
            PersonalTask(task_id="3", owner_id="u1", title="Email professor"),
            PersonalTask(task_id="4", owner_id="u2", title="Secret task"),
        ]
        first_two = resolve_task_references("first two tasks", "u1", tasks, ["1", "2", "3"])
        self.assertEqual([t.task_id for t in first_two], ["1", "2"])
        study = resolve_task_references("my study task", "u1", tasks)
        self.assertEqual([t.task_id for t in study], ["2"])
        # Cross-owner task never resolves
        self.assertEqual(resolve_task_references("Secret task", "u1", tasks), [])

    def test_daily_plan_no_fabricated_slots_without_window(self) -> None:
        now = _utc_ms(2026, 12, 20, 8, 0)
        tasks = [
            PersonalTask(
                task_id="ov", owner_id="u1", title="Overdue report",
                priority=TaskPriority.HIGH, due_time_ms=_utc_ms(2026, 12, 19, 17, 0)
            ),
            PersonalTask(
                task_id="td", owner_id="u1", title="Finish slides",
                priority=TaskPriority.URGENT, due_time_ms=_utc_ms(2026, 12, 20, 18, 0)
            ),
        ]
        commitments = [
            ScheduledCommitment(
                commitment_id="c1", owner_id="u1", title="Standup",
                start_ms=_utc_ms(2026, 12, 20, 10, 0), end_ms=_utc_ms(2026, 12, 20, 10, 30)
            )
        ]
        plan = build_daily_plan("u1", tasks, commitments, now)
        self.assertFalse(plan.has_user_window)
        self.assertEqual(len(plan.actual_events), 1)
        self.assertEqual(plan.actual_events[0].kind, PlanItemKind.ACTUAL_SCHEDULED_EVENT)
        self.assertEqual(len(plan.overdue_carryover), 1)
        self.assertEqual(plan.overdue_carryover[0].title, "Overdue report")
        # Suggested slots must NOT fabricate start/end times when no window was provided
        for slot in plan.suggested_slots:
            self.assertIsNone(slot.start_ms)
            self.assertIsNone(slot.end_ms)

    def test_daily_plan_window_fitting_and_conflict_detection(self) -> None:
        now = _utc_ms(2026, 12, 20, 8, 0)
        tasks = [
            PersonalTask(
                task_id="t1", owner_id="u1", title="Deep work",
                priority=TaskPriority.HIGH, due_time_ms=_utc_ms(2026, 12, 20, 10, 15),
                estimated_minutes=45
            ),
        ]
        commitments = [
            ScheduledCommitment(
                commitment_id="c1", owner_id="u1", title="Call A",
                start_ms=_utc_ms(2026, 12, 20, 10, 0), end_ms=_utc_ms(2026, 12, 20, 11, 0)
            ),
            ScheduledCommitment(
                commitment_id="c2", owner_id="u1", title="Call B",
                start_ms=_utc_ms(2026, 12, 20, 10, 30), end_ms=_utc_ms(2026, 12, 20, 11, 30)
            ),
        ]
        plan = build_daily_plan(
            "u1",
            tasks,
            commitments,
            now,
            available_start_ms=_utc_ms(2026, 12, 20, 9, 0),
            available_end_ms=_utc_ms(2026, 12, 20, 13, 0),
        )
        self.assertTrue(plan.has_user_window)
        self.assertGreaterEqual(len(plan.conflicts), 2)
        self.assertEqual(len(plan.suggested_slots), 1)
        # Placed cleanly in 09:00-10:00 gap without overlapping 10:00-11:30 busy block
        self.assertEqual(plan.suggested_slots[0].start_ms, _utc_ms(2026, 12, 20, 9, 0))
        self.assertEqual(plan.suggested_slots[0].end_ms, _utc_ms(2026, 12, 20, 9, 45))

    def test_tool_registry_phase42_alignment(self) -> None:
        reg = AgentToolRegistry()
        task_tool = reg.get("task.manage")
        self.assertIsNotNone(task_tool)
        reg.validate_arguments("task.manage", {"operation": "RESCHEDULE", "title": "Study"})
        reg.validate_arguments("task.manage", {"operation": "SET_PRIORITY", "priority": "HIGH"})
        plan_tool = reg.get("assistant.plan_day")
        self.assertIsNotNone(plan_tool)
        self.assertTrue(plan_tool.available)
        self.assertEqual(plan_tool.execution_target, "backend")


if __name__ == "__main__":
    unittest.main()
