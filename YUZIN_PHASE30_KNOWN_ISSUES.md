# YUZIN PHASE 30 — KNOWN ISSUES & EXTERNAL GATES

**Phase:** 30 — Groq AI Provider Integration  
**Date:** 2026-12-07

---

## 1. External Environment Gates (Honest Status)

| Item | Status | Impact & Required Next Action |
| --- | --- | --- |
| 1. Live Groq API verification (`api.groq.com`) | **Not Executed** | No `GROQ_API_KEY` is provisioned in this sandbox. `GroqProviderAdapter` URL, auth headers, request payloads, `usage` / `x_groq.usage`, `Retry-After`, and SSE `[DONE]` parsing were verified against official Groq documentation via `httpx.MockTransport`. Run one staging smoke test with a real `GROQ_API_KEY` secret before routing staging traffic. |
| 2. Live Firebase Auth / App Check / Firestore project calls | **Not Executed** | `firebase-admin==6.9.0` and `google-cloud-firestore==2.34.2` SDK bindings and error paths were verified offline, but live token minting and Cloud Run Firestore writes require staging GCP credentials / ADC. |
| 3. Docker image build & Cloud Run container smoke test | **Blocked Locally** | Neither `docker` nor `podman` exists inside the current container environment (`backend/Dockerfile` unchanged and ready for Cloud Build / CI). |

---

## 2. Phase 30 Design Limitations & Non-Goals (Intentional)

1. **Android Chat Routing:** Active Android conversations (`ConversationEngine`) intentionally continue using Firebase AI Logic / Gemini directly until staging backend smoke tests succeed in a subsequent rollout phase.
2. **Groq Tool Calling & Structured Output Execution:** `GroqProviderAdapter` accurately declares `supports_tool_calling=True` and `supports_structured_output=True` in `ProviderCapabilities`, while actual server-side tool execution, Knowledge Engine RAG injection, Memory retrieval, and Teacher Council remain deferred to future phases (`ReservedExtensionHooks` in `backend/app/services/extensions.py`).
3. **Unimplemented Provider Slots (`gemini`, `openai`, `local`):** Declared as `NOT_CONFIGURED` descriptors only; selecting them returns `503 PROVIDER_NOT_CONFIGURED` by design.
4. **No Silent Cross-Provider Fallback:** Intentionally omitted so quota, billing, safety boundaries, and provider attribution remain explicit and deterministic.
