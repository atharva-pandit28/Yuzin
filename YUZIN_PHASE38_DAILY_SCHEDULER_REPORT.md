# YUZIN PHASE 38 — DAILY LEARNING SCHEDULER REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/scheduler.py` (`DailyLearningScheduler`) and surfaced in Android `StudioTeacherCouncilScreen.kt`.

## 2. Lifecycle & Independence
- **Default Disabled State:** Scheduler initializes with `enabled = False`, `paused = False`, lifecycle state `DISABLED` (so zero background API requests run automatically on boot).
- **Operator Controls:** Independent `update_policy(enabled=..., paused=...)`, `pause()`, `resume()`, and explicit manual `run_daily_cycle()` execution.
- **Duplicate Cycle Lock:** Prevents concurrent or duplicate cycles on the same `cycle_date` (`DUPLICATE_CYCLE_BLOCKED`).

## 3. Hard Safety & Budget Halts
| Condition | Resulting State / Status | Weight Updates Executed | Auto Top-Up |
| :--- | :--- | :---: | :---: |
| `enabled = False` | `DISABLED` | `0` | `False` |
| `paused = True` | `PAUSED` | `0` | `False` |
| Daily requests / USD ceiling exhausted | `BUDGET_EXHAUSTED` (`BUDGET_STOPPED`) | `0` | `False` |
| No server-side teacher API keys configured | `NO_CONFIGURED_TEACHERS` (graceful halt) | `0` | `False` |
| Active retry limit exceeded (`max_retries = 2`) | Halt & emit `DailyLearningReport` | `0` | `False` |
| Cycle exceeds `max_duration_seconds` | Timebox stop & emit report | `0` | `False` |

Every cycle produces a structured `DailyLearningReport` recording requests made, USD spent, candidates curated, knowledge updates proposed (requiring separate KB provenance approval), and **`model_weight_updates_executed = 0`**.
