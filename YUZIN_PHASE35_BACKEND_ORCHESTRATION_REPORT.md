# YUZIN PHASE 35 — BACKEND ORCHESTRATION REPORT

## 1. Backend Package & Dispatcher Endpoints (`backend/app/agent/`)

Wired into `backend/app/main.py` (`build_dispatcher`) and `backend/app/api/dispatcher.py`:

| Method | Path | Function |
| :--- | :--- | :--- |
| `GET` | `/v1/agent/diagnostics` | Per-owner task counts, tool availability summary, safety config, audit slice |
| `GET` | `/v1/agent/tools` | Registered server & Android tools with explicit `available` flags |
| `POST` | `/v1/agent/classify` | Intent classification & adversarial prompt-injection detection |
| `POST` | `/v1/agent/plan` | Bounded DAG task plan validation (`<= 5` steps, schema check) |
| `POST` | `/v1/agent/tasks` | Plan + execute task with idempotency key support |
| `GET` | `/v1/agent/tasks/{task_id}` | Owner-isolated task status & step results |
| `POST` | `/v1/agent/tasks/{task_id}/confirm` | Single-use confirmation consumption & execution resume |
| `POST` | `/v1/agent/tasks/{task_id}/cancel` | Explicit task cancellation |
| `POST` | `/v1/agent/tasks/{task_id}/retry` | Retry recoverable failed/timed-out steps |
| `GET` / `POST` | `/v1/agent/evaluate/datasets`, `/v1/agent/evaluate` | Offline Phase 35 benchmark runner (`phase35-agent-dev-v1`, `phase35-agent-heldout-v1`) |

## 2. Security, Ownership & Lifecycle Controls
- All endpoints enforce authenticated UID ownership (`assert_no_client_uid_spoofing(owner_uid, body.get("owner_uid"))`), Firebase App Check, and per-account rate/quota boundaries matching Phases 29.1–34.
- `delete_account_security_records(uid)` clears `agent_engine.clear_owner_state(uid)`.
- Server `shutdown()` shuts down executor worker pools cleanly (`ThreadPoolExecutor.shutdown`).
