# YUZIN PHASE 35 — KNOWN ISSUES & EXTERNAL GATES

## 1. External Environment Gates (Honest Limitations)

1. **Missing Python Container Wheels (`7/25` backend modules unrun here):** `fastapi`, `uvicorn`, `httpx`, and `firebase_admin` wheels are not installed in this air-gapped Linux container, leaving those 7 optional FastAPI/ASGI/live-SDK test suites gated until executed in a full Python CI image or virtualenv with `requirements.txt` installed. All 18 pure-stdlib backend modules (74 tests, including all Phase 35 `test_agent_orchestration` and `test_agent_api_and_safety` tests) ran and passed cleanly.
2. **Live External Integrations:** Live Groq API inference, live Firebase project staging (Auth + Firestore + App Check tokens), and physical Android device / emulator instrumentation remain external verification gates outside this offline build container.
3. **Rule-Based Decomposition Scope:** Phase 35's local `BoundedTaskPlanner` uses deterministic clause decomposition combined with `ActionParser` and validated `ProposedStepSpec` graphs rather than unvalidated free-form LLM tool JSON execution; arbitrary unparsed prose multi-step goals fall back safely to normal companion conversation (`GENERAL_CONVERSATION`) or `CLARIFICATION_REQUIRED` rather than guessing side effects.

## 2. Transient Task State Design Note
- Room remains strictly at **v16**; agent `AgentTaskPlan` and redacted audit trail buffers reside in owner-scoped runtime state and clear cleanly on sign-out, owner change, or account deletion, while executed device tool results persist in Room's existing `ActionHistoryItem` table.
