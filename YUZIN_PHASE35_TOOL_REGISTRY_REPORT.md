# YUZIN PHASE 35 — TOOL REGISTRY REPORT

## 1. Strictly Registered & Typed Tools (`AgentToolRegistry`)

All executable capabilities must be registered explicitly with typed argument schemas (`STRING`, `INT`, `BOOLEAN`, min/max bounds, `allowedValues`, max string lengths) and explicit `outputSchema` keys. Unexpected extra parameters and unregistered tool names fail validation immediately.

### 1.1 Backend Registry (`backend/app/agent/registry.py`)
- **Executable on Server (`available=True`):**
  - `knowledge.search` (LOW)
  - `knowledge.grounded_query` (LOW)
  - `memory.search` (LOW)
  - `conversation.analyze` (LOW)
  - `conversation.summarize` (LOW)
- **Android-Only Tools (`available=False` on Backend):**
  - All 13 device capabilities (`timer.create`, `timer.manage`, `alarm.set`, `note.create`, `note.manage`, `task.manage`, `reminder.create`, `reminder.manage`, `app.open`, `web.open_url`, `web.search`, `calendar.view`, `system.share_text`) are truthfully marked `available=False` on the Python server with explicit diagnostic reason `"Requires Android device runtime."` — never simulated on server.

### 1.2 Android Registry (`app/.../domain/agent/AgentToolRegistry.kt`)
- **Pure Kotlin Read Tools:** `knowledge.search`, `memory.search`, `conversation.summarize` (all LOW).
- **Android Device Action Tools (all 13 `ActionType`s):** Mapped explicitly to `ActionExecutor.executeAction(...)` with runtime permission checks via `ContextCompat.checkSelfPermission`:
  - `calendar.view` dynamically reports `available=False` when `Manifest.permission.READ_CALENDAR` is not granted.
- **Out-of-Scope Operations Absent by Design:** Zero shell execution, code execution, filesystem browsing/wipe, payment/banking, or arbitrary external message-sending tools exist in either registry.
