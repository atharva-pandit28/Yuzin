# Yuzin Phase 42: Daily Planning Intelligence

## Truthfulness Principles
1. **No Fabricated Events:** `ACTUAL_SCHEDULED_EVENT` items are built strictly from real persisted `ScheduledReminder` records (non-deleted, non-completed, non-cancelled) due today.
2. **No Fabricated Time Slots:** When the user does NOT supply an availability window (and no external calendar is connected), `suggestedSlots` carry `startMillis = null` and `endMillis = null` — presented honestly as priority order.
3. **User-Window Fitting:** Only when `availableWindowStartMillis..availableWindowEndMillis` is explicitly provided does `DailyPlanningEngine` subtract real busy intervals and fit tasks into genuine free gaps.
4. **Never Silently Moves Existing Events:** Overdue tasks appear as `OVERDUE_CARRYOVER` proposals awaiting user decision.
5. **Conflict Detection:** Flags overlapping actual scheduled reminders (`WARNING`) and fixed-time task deadlines falling inside an existing reminder window (`INFO`).
6. **Weekly Horizon:** Exposes `upcomingWeek` covering the next 7 days sorted by due time and priority.

## External Calendar Limitation
External calendar sync is **not** connected (`externalCalendarConnected = false`). This is surfaced honestly in diagnostics and daily plan notes.
