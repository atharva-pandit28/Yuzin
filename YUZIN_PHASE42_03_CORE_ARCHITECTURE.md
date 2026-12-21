# Yuzin Phase 42: Personal Assistant Core Architecture

## Layer Breakdown
- **Domain Models (`domain/assistant/PersonalAssistantModels.kt`):** Defines `TaskPriority`, `TaskStatus`, `TaskRecurrence`, `TaskProvenance`, `TaskMetadata`, `RichTaskItem`, `PersonalGoal`, `PlanItemKind`, `DailyPlanItem`, `ScheduleConflict`, `DailyPlanSummary`, `ProactiveAssistantPrefs`, `ProactiveSuggestion`, `AssistantActionLifecycle`, `PendingAssistantConfirmation`, `AssistantExecutionResult`, `AssistantTurnOutcome`, and `AssistantDiagnosticsSnapshot`.
- **Storage Layer (`data/local/PersonalAssistantStore.kt`):** Owner-scoped `AssistantKeyValueStorage` backed by Preferences DataStore (`personal_assistant_store`) in production and `InMemoryAssistantStorage` in deterministic unit tests. Avoids any Room schema bump while keeping `user_tasks` (Room v16) authoritative.
- **Pure Task Intelligence (`domain/assistant/SmartTaskManager.kt`):** Title/category/description validation, normalized deduplication, recurrence rollover, overdue/today/upcoming classification, ordinal/fuzzy task reference resolution, and non-LLM subtask breakdown.
- **Pure Daily Planner (`domain/assistant/DailyPlanningEngine.kt`):** Priority/deadline scoring, overlap conflict detection, user-window free-gap placement, and truthful separation between `ACTUAL_SCHEDULED_EVENT`, `OVERDUE_CARRYOVER`, and `SUGGESTED_TASK_SLOT`.
- **Coordinator (`domain/assistant/PersonalAssistantCoordinator.kt`):** Single entry point injected into `YuzinViewModel` alongside existing Phase 32–41 coordinators. Manages StateFlows, confirmation lifecycle, audit metrics, and natural-language turns.
- **Backend Parity (`backend/app/assistant/`):** Pure Python stdlib mirrors the same task validation, dedupe, recurrence, reference resolution, and truthful daily planner semantics.

## Action Lifecycle State Machine
`IDLE → UNDERSTANDING → PLANNING → WAITING_FOR_CONFIRMATION → EXECUTING → COMPLETED | FAILED | CANCELLED`.
