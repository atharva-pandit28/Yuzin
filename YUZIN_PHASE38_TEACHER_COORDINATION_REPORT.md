# YUZIN PHASE 38 — TEACHER COORDINATION & COST CONTROL REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/coordinator.py` (`TeacherCostController`, `TeacherResponseCollector`, `TeacherRequestCoordinator`).

## 2. Pre-Flight Guards Before Any Teacher Dispatch
Every `TeacherTaskRequest` must pass all security, privacy, and budget gates before calling any external teacher:
1. **Private Conversation Gate:** Requests marked `includes_private_conversation=True` are blocked unless `explicit_user_opt_in=True` AND `budget.allow_private_conversation_learning=True`.
2. **Knowledge Base / Training Isolation Gate:** Requests marked `from_knowledge_engine=True` or referencing Knowledge Engine document IDs are rejected so KB documents are never transmitted or converted automatically into training data.
3. **Raw PII & Secret Rejection:** `sanitize_learning_prompt()` checks the **unredacted raw input** against email, phone number, Aadhaar/SSN-like patterns, JWT, Bearer, and API key patterns (`sk-*`, `gsk_*`, `AIza*`), rejecting raw PII/secrets before applying `redact_text()`.
4. **Budget & Request Ceilings (`TeacherCostController`):** Checks `max_daily_requests`, `daily_budget_usd`, `max_monthly_usd`, and `max_per_task_usd`. Exhaustion returns a safe halt without automatic billing or top-up.
5. **Cancellation & Deduplication:** Supports explicit `cancelled` flags and prompt SHA-256 request deduplication so identical council queries reuse collected responses within the owner workspace without spending extra credits.

## 3. Partial-Failure Collection (`TeacherResponseCollector`)
When dispatching to multiple teachers (e.g., `openai_teacher`, `claude_teacher`, `groq_teacher`), `TeacherRequestCoordinator` invokes each selected adapter independently and collects all successful and failed `TeacherResponse` entries into `TeacherCouncilResult`. A failure, timeout, or `NOT_CONFIGURED` response from one teacher does not crash collection of remaining configured teachers.
