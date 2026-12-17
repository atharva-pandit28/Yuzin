# YUZIN PHASE 37: PLUGGABLE RETRIEVAL ADAPTERS

**Components:** `SourceRetrievalAdapters.kt` (Android), `backend/app/research/retrieval.py` (Backend)

---

## 1. Adapter Contract & Provider Independence

All retrieval sources implement a unified adapter contract exposing identity, capability status, live-web capability flag, and bounded retrieval:
- **Android:** `ResearchSourceAdapter` (`adapterId`, `sourceType`, `displayName`, `liveWebCapable`, `status(): RetrievalAdapterStatus`, `suspend fun retrieve(...)`)
- **Backend:** `BaseResearchAdapter` (`adapter_id`, `source_type`, `display_name`, `live_web_capable`, `status()`, `retrieve(...)`)

Adapters never invent URLs, dates, authors, or search connectivity. Unconfigured or offline adapters report `configured = false, available = false` honestly and return zero items.

---

## 2. Registered Adapters

| Adapter ID | Source Type | Live Web | Real Behavior |
|---|---|---|---|
| `knowledge_library` | `KNOWLEDGE_LIBRARY` | `false` | Queries owner-scoped Phase 32 Knowledge Library chunks (`SemanticKnowledgeRetriever` on Android, `KnowledgeEngine` on backend) with strict `ownerUid` filtering and `knowledge://` provenance URIs. |
| `curated_reference` | `CURATED_REFERENCE` | `false` | Queries caller/eval-attached curated technical snapshots with stopword-filtered + stem-aware matching and strict URL validation. Unconfigured (`entries = emptyList()`) in production default unless explicitly populated. |
| `gemini_search_grounding` (Android) | `GEMINI_SEARCH_GROUNDING` | `true` (when key + network valid) | Uses existing Firebase AI Logic `GeminiApiService.generateContentWithDiagnostics(..., enableSearch = true)`; surfaces honest unavailable diagnostics when offline or unconfigured. |
| `public_web_search` | `PUBLIC_WEB_SEARCH` | `true` only when injected | Accepts an optional injected `WebSearchTransport` callback/callable. Default build injects `null` — **zero paid web search APIs added**, explicitly reporting unconfigured status in UI and diagnostics. |
| `official_docs_connector` | `OFFICIAL_DOCS_CONNECTOR` | `false` | Dedicated extensible connector slot for verified official docs feeds; reports `configured = false, available = false` until a feed is explicitly bound. |
| `user_supplied_sources` | `USER_SUPPLIED_DOCUMENT` | `false` | Normalizes and sanitizes user-provided excerpts, articles, and reference URLs per-investigation without auto-persisting them to Knowledge Library. |

---

## 3. Security & Untrusted Content Boundary

- Every retrieved title and snippet passes through `SourceSanitizer.sanitizeUntrustedText(...)` (Android) / `sanitize_untrusted_text(...)` (backend).
- Prompt-injection patterns (`ignore previous instructions`, `disregard system rules`, `override system prompt`, `execute tool/shell:`, XML role tags `<system>`, `<assistant>`, `<tool_call>`) are scrubbed to `[UNTRUSTED_INSTRUCTION_REMOVED]`, flagged via `sanitizedFromInjection = true`, and penalized during quality ranking.
- External citation URLs are rejected unless scheme is `http`/`https`, host contains a public dot-separated domain, and host is neither loopback/RFC1918 IP nor placeholder (`example.*`, `.local`, `.internal`, `.invalid`).
