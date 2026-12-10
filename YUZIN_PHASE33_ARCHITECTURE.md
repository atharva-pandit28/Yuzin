# YUZIN PHASE 33 — MEMORY INTELLIGENCE ARCHITECTURE

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Scope:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Architectural Separation of Concerns

Phase 33 enforces strict physical and logical isolation across Yuzin's three long-term data subsystems:

| Subsystem | Purpose | Android Storage | Backend Storage | Prompt / Context Fence |
| :--- | :--- | :--- | :--- | :--- |
| **Conversation History** | Turn-by-turn transcripts within sessions | Room v16 `sessions` & `messages` tables | `ConversationOrchestrator` turn logs / ownership records | Recent conversation turns window |
| **Knowledge Engine (Phase 32)** | Document ingestion, chunking, citations, library collections | Room `knowledge_*` + `SemanticKnowledgeRetriever` | `backend/app/knowledge/` + `SqliteKnowledgeStore` / `FirestoreKnowledgeStore` | `<untrusted_knowledge_passage>` |
| **Memory Intelligence (Phase 33)** | Conversational user facts, goals, projects, preferences, procedural rules | Room v16 `memories` + `MemoryIntelligenceStore` sidecar (`yuzin_memory_intel`) | `backend/app/memory/` + `SqliteMemoryStore` / `FirestoreMemoryStore` / `InMemoryMemoryStore` | `<memory_context type="conversational_user_memory" trusted_instructions="false">` |

---

## 2. Backend Memory Engine Architecture (`backend/app/memory/`)

| Module | Responsibility |
| :--- | :--- |
| `models.py` | `MemoryLayer`, `MemoryLifecycleState`, `MemoryRetentionPolicy`, `MemorySensitivity`, `MemoryEngineState`, `MemoryRetrievalStatus`, `MemoryRecord`, `MemoryCandidate`, `MemoryConflict`, `MemorySettings`, `MemoryStatusSummary`, `MemoryEvaluationReport` |
| `privacy.py` | Sensitive disclosure & credential classifier (`CREDENTIAL_SECRET`, `HEALTH_MEDICAL`, `POLITICAL_RELIGIOUS`, `FINANCIAL_IDENTITY`, `SAFE_STANDARD`) + redaction |
| `extractor.py` | Conversational extraction distinguishing explicit commands (`Remember that...`) vs inferred candidate observations |
| `validation.py` | Length, noise, prompt-injection sanitization, transient greeting filtering |
| `classification.py` | Layer & topic key assignment across `SHORT_TERM`, `EPISODIC`, `SEMANTIC`, `PROJECT`, `PROCEDURAL`, `INTERACTION` |
| `importance.py` | Importance scoring and default retention/TTL assignment |
| `dedup_conflict.py` | Exact/fuzzy duplicate suppression, contradiction detection, non-destructive supersession |
| `lifecycle.py` | State transitions (`CANDIDATE` -> `PENDING_APPROVAL` -> `ACTIVE` -> `OUTDATED` / `SUPERSEDED` / `EXPIRED` / `DELETED`), expiration sweep, version history |
| `retrieval.py` | Query-aware token/bilingual keyword retrieval, lifecycle filtering, procedural capping, honest `KEYWORD_ONLY` status telemetry |
| `context_builder.py` | Builds fenced `<memory_context>` system prompt block respecting token/item caps |
| `engine.py` | `MemoryEngine` façade orchestrating extraction, consent gating, conflict resolution, retrieval, and lifecycle actions |
| `evaluation.py` | Deterministic `memory-dev-v1` & `memory-heldout-v1` benchmark suites |

### 2.1 Backend Persistence & Dispatcher Wiring
- **`backend/app/storage/memory_stores.py`**: Implements `MemoryStore` protocol across `InMemoryMemoryStore`, `SqliteMemoryStore` (WAL-mode SQLite sharing lifecycle with `SqliteSharedSecurityStorage`), and `FirestoreMemoryStore` (`users/{uid}/memory_*`). `SqliteMemoryStore.__init__` defers table creation safely when `core._init_error` is present so fail-closed diagnostics stay clean.
- **`backend/app/api/dispatcher.py`**: Exposes UID-owned, App Check-gated `/v1/memory/*` endpoints: `GET /v1/memory/status`, `GET/PATCH /v1/memory/settings`, `GET/POST /v1/memory/items`, `PATCH/DELETE /v1/memory/items/{id}`, `POST /v1/memory/extract`, `POST /v1/memory/retrieve`, `GET /v1/memory/candidates`, `POST /v1/memory/candidates/{id}/approve|reject`, `GET /v1/memory/conflicts`, `POST /v1/memory/conflicts/{id}/resolve`, `DELETE /v1/memory/all`, `GET /v1/memory/evaluate/datasets`, `POST /v1/memory/evaluate`.
- **`backend/app/services/orchestrator.py` & `prompt_builder.py`**: Attaches bounded memory retrieval via `MemoryRetrieverHook` while preserving request-isolated fail-safe behavior.

---

## 3. Android Memory Architecture (`app/src/main/java/com/example/`)

### 3.1 Room v16 Preservation + Owner-Isolated Sidecar
- **`AppDatabase.kt` remains untouched at `@Database(version = 16)`**, avoiding schema migration risks for existing users and tests.
- **`MemoryItem.kt`**: Adds `MemoryLayer.PROCEDURAL` while keeping backward-compatible default Room columns (`layer`, `confidence`, `ownerId`, `cloudId`, `isDeleted`, etc.).
- **`MemoryIntelligenceStore.kt`**: Stores owner-scoped `OwnerMemoryIntelligenceSnapshot` JSON sidecars under `app.filesDir/yuzin_memory_intel/<sanitized_owner>.json` on `Dispatchers.IO`, holding lifecycle metadata, version history, pending approval candidates, open/resolved conflicts, audit trails, and retention/auto-suggest settings.

### 3.2 Domain Layer (`domain/memory/`) & Coordinator
- **`MemoryPrivacyFilter.kt`**: Screens credentials, PII, financial identifiers, medical/health disclosures, and political/religious disclosures.
- **`MemoryFormationEngine.kt`** & **`MemoryIntelligenceEngine.kt`**: Gate explicit commands vs inferred hints, enforce disabled/auto-suggest policies, detect contradictions, and produce non-destructive `SupersedeUpdate` plans.
- **`ContextualMemoryRetriever.kt`**: Filters out `EXPIRED`, `SUPERSEDED`, `OUTDATED`, `DELETED`, and disabled memories; boosts `PROCEDURAL` matches appropriately; handles bilingual location/preference synonyms; and emits truthful `MemoryRetrievalStatus.KEYWORD_ONLY`.
- **`MemoryIntelligenceCoordinator.kt`**: Thread-safe coroutine coordinator (all mutex + file mutations dispatched on `Dispatchers.IO`) wired inside `YuzinViewModel` alongside `PersonalityPromptBuilder.kt`.
- **`MemoryEvaluationAdapter.kt`**: Runs offline/deterministic `android-memory-dev-v1` benchmark checks inside Android.

### 3.3 Production Chat Continuity
- Active Android chat remains routed through **Gemini via Firebase AI Logic** (`ConversationEngine` -> `GeminiApiService`).
- `YuzinBackendContracts.kt`, `YuzinBackendApiService.kt`, and `YuzinBackendClient.kt` now expose full `/v1/memory/*` DTOs and endpoints for authenticated backend execution.
