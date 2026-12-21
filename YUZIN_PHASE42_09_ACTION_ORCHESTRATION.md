# Yuzin Phase 42: Action Orchestration & Confirmation

## Tool Registry Alignment
- **Android (`AgentToolRegistry.kt`):**
  - Expanded `task.manage` allowed operations to `ADD`, `LIST`, `COMPLETE`, `EDIT`, `START`, `CANCEL`, `UPDATE_DEADLINE`, `SET_PRIORITY`, `DELETE`; added `priority` and `IN_PROGRESS`/`OVERDUE` filters.
  - Added read-only LOW-risk `assistant.plan_day`.
- **Backend (`backend/app/agent/registry.py`):**
  - Expanded `task.manage` (`execution_target = "android_device"`, `available = False` — honestly reflecting client-side Room v16 execution).
  - Registered `assistant.plan_day` (`execution_target = "backend"`, `available = True`, `LOW` risk, zero confirmation needed).

## Confirmation Gate Semantics
- **Task Deletion (`DELETE_TASKS`):** Always creates a `PendingAssistantConfirmation` scoped to `ownerId` with a 5-minute TTL (`CONFIRMATION_TTL_MILLIS = 5 * 60_000L`).
- **Account Switch Safety:** If `activeOwnerId` changes before confirmation, the pending confirmation is rejected with `CANCELLED` and cleared.
- **Expiration Safety:** Expired tokens are dropped automatically without executing.
- **Honesty:** Destructive operations are never autonomously executed without explicit user confirmation.
