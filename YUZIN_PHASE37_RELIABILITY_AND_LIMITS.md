# YUZIN PHASE 37: RELIABILITY, BOUNDS & KNOWN LIMITS

**Components:** `ResearchEngineBounds`, `ResearchIntelligenceCoordinator`, `ConversationEngine` (Android); `ResearchBounds`, `ResearchIntelligenceEngine` (Backend)

---

## 1. Hard Execution Bounds

| Bound | Android (`ResearchEngineBounds`) | Backend (`ResearchBounds`) |
|---|---|---|
| Max sub-questions per task | `4` | `4` |
| Max sources per sub-query | `8` | `6` |
| Max total retained sources | `12` | `12` |
| Max adapter retries | `1` | `1` |
| Task deadline | `15,000 ms` (`withTimeoutOrNull`) | `12,000 ms` (`ThreadPoolExecutor` / wall clock) |
| Cache TTL (owner + query scoped) | `300,000 ms` (5 min) | `300,000 ms` (5 min) |

---

## 2. Failure, Timeout, Partial Results & Cancellation

- **Per-adapter isolation:** An exception or timeout in one `ResearchSourceAdapter` is caught cleanly, recorded in `partialWarnings` (`unavailableAdapters` / `lastError`), and allows healthy adapters (such as `KnowledgeLibrarySourceAdapter` or `CuratedReferenceSourceAdapter`) to complete with stage `PARTIALLY_COMPLETED`.
- **Total failure / offline fallback:** When all searched adapters time out or fail with zero evidence, stage transitions honestly to `FAILED` (or `PARTIALLY_COMPLETED` when unconfigured slots have zero hits) and `ConversationEngine` emits `ResearchLifecycleStage.FAILED` on local fallback rather than marking the turn `VERIFIED`.
- **Cooperative cancellation:** `cancelActiveTask(ownerUid, taskId)` sets an atomic cancellation flag checked before every adapter and sub-question pass, transitions UI state and session history to `CANCELLED`, clears `isCancellable`, and discards stale active flags.

---

## 3. Honest Offline & Environment Limits

1. **No paid web search API added:** `PublicWebSearchSlotAdapter` and `OfficialDocsConnectorAdapter` default to unconfigured (`available = false`) until a transport/connector is explicitly supplied; `GeminiGroundingSourceAdapter` relies on Firebase AI Logic live grounding when online with a valid app configuration.
2. **Offline Python test dependencies:** While all **20 pure-stdlib Python test files (91/91 tests)** passed cleanly (`exit code 0`), 6 optional Python test files requiring external wheels (`firebase_admin`, `httpx`, `uvicorn`) remain unrunnable inside this offline container until installed in CI/deployment images.
