# Yuzin Phase 42: Proactive Assistance

## Conservative Opt-In Defaults
`ProactiveAssistantPrefs` ships with safe defaults:
- `enabled = false` (opt-in required)
- `deadlineAlertsEnabled = false`
- `dailyPlanningNudgeEnabled = false`
- `taskBreakdownSuggestionsEnabled = false`
- `overdueSurfacingEnabled = true` (in-app preview only until nudges enabled)
- `conflictWarningsEnabled = true` (in-app preview only until nudges enabled)
- `respectQuietHours = true`
- `redactOnLockScreen = true`
- `maxDailyNudges = 3` (clamped `1..10`)

## Guardrails Enforced
- Suppression reasons are computed explicitly (`"Proactive nudges disabled (opt-in)"`, `"Suppressed during Quiet Hours"`, `"Notification permission not granted"`).
- Lock-screen redaction hides exact task titles (`"Overdue: Task due"`) when `redactOnLockScreen = true`.
- `YuzinViewModel.refreshPersonalAssistant()` checks real `ProactiveManager.isCurrentlyInQuietHours(userProfile.value, clockMillisProvider())`.
- Zero uncontrolled background AI calls or polling jobs exist (`backgroundAiJobsEnabled = false`).
