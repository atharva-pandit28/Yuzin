# Yuzin Phase 40 — Timezone, DST & Recurrence Report

## 1. Wall-Clock Preservation
- `Phase28_7StateStore` stores optional wall-clock metadata (`wallZoneId`, `wallHour`, `wallMinute`) per reminder and owner without altering Room DB v16.
- `ProactiveManager.WallClockSpec` and `reconcileWallClockDueMillis` preserve local wall-clock hour and minute across timezone changes and DST spring-forward/fall-back transitions.
- `ReminderReceiver` passes stored `wallClockHour` and `wallClockMinute` into `ProactiveManager.computeNextRecurrenceMillis(...)` when advancing recurring reminders after delivery.

## 2. Supported Recurrence Rules
- `NONE` (one-time)
- `DAILY`
- `WEEKDAYS`
- `WEEKLY`
- `MONTHLY` (clamps end-of-month safely: Jan 31, 2026 10:30 AM -> Feb 28, 2026 10:30 AM in non-leap year 2026 rather than overflowing into March)
- `CUSTOM:DAYS:<N>` (e.g., `"Every 3 days"`)
- `CUSTOM:HOURS:<N>` (e.g., `CUSTOM:HOURS:6`)
- `CUSTOM:WEEKLY_DAYS:<...>` (multi-weekday patterns)

## 3. Verified Evidence
- `YuzinPhase40VoiceRemindersReliabilityTest` Test `04` verified:
  - US Spring-Forward DST (`America/New_York`, March 7, 2026 09:00 -> March 8, 2026 09:00, wall clock preserved across 23h elapsed day).
  - Non-leap-year monthly clamping (Jan 31 -> Feb 28, 10:30 preserved).
  - `CUSTOM:DAYS:3`, `CUSTOM:HOURS:6`, and `formatRecurrenceRule("CUSTOM:DAYS:3") == "Every 3 days"`.
- `YuzinPhase10AndContactTest` (**17/17**) verified `ACTION_TIMEZONE_CHANGED` rescheduling.
