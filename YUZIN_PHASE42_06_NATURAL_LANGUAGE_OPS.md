# Yuzin Phase 42: Natural Language Task Operations

## Supported Intents
- **Planning:** `"Help me plan my day"`, `"Plan my day"`, `"What should I focus on today"`, `"Organize my week"`, `"Aaj ka plan"`.
- **Overdue Queries:** `"What's overdue"`, `"Show overdue tasks"`, `"Missed deadlines"` (also supported directly in `ActionParser` via `filter = "OVERDUE"`).
- **Rescheduling:** `"Move my study task to Saturday"`, `"Reschedule assignment to tomorrow"` using `ProactiveTimeParser.parseDateTimeExpression(...)`. Ambiguous or past times prompt clarification instead of silently guessing.
- **Contextual References:** `"I finished the first two tasks"`, `"first task"`, `"second task"`, `"third task"`, `"last task"`, `"this task"`, `"my study task"` resolved against owner-scoped `ConversationTaskReference` history.
- **Priority / Lifecycle:** `"Set priority of study task to high"`, `"Mark report task urgent"`, `"Start my assignment task"`, `"Cancel my study task"`.
- **Confirmation Replies:** `"yes"`, `"confirm"`, `"haan"`, `"no"`, `"cancel"`, `"nahi"` resolve an active `PendingAssistantConfirmation` directly.
- **Existing ActionParser Commands Preserved:** All Phase 28.7 / 40 reminder, alarm, timer, note, and basic task commands remain intact.
