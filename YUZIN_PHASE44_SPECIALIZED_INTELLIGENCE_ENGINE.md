# YUZIN Phase 44 — Specialized Intelligence Engine

## Implementation
- Android: `app/src/main/java/com/example/domain/specialized/SpecializedIntelligenceEngine.kt`
- Backend: `backend/app/specialized/engine.py`

## Execution Lifecycle
1. Validate trusted `ownerId` (non-empty) and bound query length (`<= 8000` chars on backend).
2. Sanitize query via Phase 43 `RetrievedContentSanitizer` (strips prompt-injection directives & redacts credentials).
3. Classify into primary + bounded secondary domains (`MAX_COMPOSED_DOMAINS = 4`) and detect language (`English`, `Hindi`, `Hinglish`).
4. Select adaptive `ReasoningDepthLevel` and bounded timeout budget (`50ms`–`10,000ms`).
5. Refresh truthful 7-state `SpecializedCapabilityRegistry` from live Phase 37 / 43 / memory / assistant states.
6. Conditionally invoke `UnifiedKnowledgeCoordinator.groundChatTurn(...)` when research or document Q&A is needed.
7. Execute domain strategies and assemble distinct `EvidenceLayerLabel` tags.
8. Validate output plan via `SpecializedQualityController` (heuristic assessment disclosure included).
9. Handle timeout (`TimeoutCancellationException`) and caller cancellation cleanly with explicit fallback metadata.
10. Emit redacted diagnostics (`ownerIdHash`, counts, last warnings/failure) without exposing private text or hidden chain-of-thought.
