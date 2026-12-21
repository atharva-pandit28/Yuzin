# Yuzin Phase 46 — Context-Aware Proactive Assistance

## Grounded Local Sources Only
Suggestions are generated strictly from real, authorized, owner-scoped local data:
- Overdue commitments (`RichTaskItem.isOverdue`)
- Phase 42 schedule conflicts (`ScheduleConflict`)
- Upcoming deadlines within 6 hours
- Recurring active tasks (`TaskRecurrence != NONE`)
- High-priority unfinished tasks (next-step suggestion)
- Unlinked active goals (`PersonalGoal`)
- Confirmed project memories (`MemoryItem`)

## Explicit Honesty Boundaries
- `backgroundAiJobsEnabled = false` (no continuous background AI polling)
- `externalCalendarConnected = false`
- `externalEmailConnected = false`
- `locationAccessUsed = false`
- Zero fabricated appointments, deadlines, or external account access.
