# YUZIN PHASE 33 — PRE-IMPLEMENTATION PROJECT AUDIT

**Date:** 2026-12-10  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Phase Scope:** Phase 33 — Memory Intelligence & Long-Term Context Engine  
**Database Baseline:** Room `version = 16` (`AppDatabase.kt`)  

---

## 1. Existing Architecture Inspection Summary

### 1.1 Android Persistence & Models (Room v16 + DataStore)
- `AppDatabase.kt` (`@Database(version = 16)`) persists `memories` via `MemoryItem` (`id`, `category`, `content`, `confidence`, `layer`, `sourceContext`, `timestamp`, `ownerId`, `cloudId`, `updatedAt`, `deletedAt`, `isDeleted`).
- `MemoryDao` (`YuzinDao.kt`) supports owner-scoped queries (`getMemoriesForOwner`, `getMemoriesByLayer`, `deleteMemoriesForOwner`, `softDeleteMemoryForOwner`), sync metadata, and search.
- `UserProfile` includes `memoryEnabled: Boolean` (synced per owner).
- `firestore.rules` validates `match /memories/{memoryId}` ownership (`ownerId == request.auth.uid`) and schema bounds.
- **Architectural Decision:** Keep Room v16 schema untouched (zero destructive/risky migrations). Store Phase 33 extended memory intelligence state (pending approval candidates, lifecycle state `CANDIDATE`/`PENDING_APPROVAL`/`ACTIVE`/`OUTDATED`/`SUPERSEDED`/`EXPIRED`/`DELETED`, retention policies, auto-suggest toggle, sensitivity class, expiration timestamps, version/supersession history, conflict records, provenance metadata, audit log) in a dedicated owner-isolated `MemoryIntelligenceStore` (`DataStore`/JSON sidecar + synchronized projection with Room `memories`).

### 1.2 Android Existing Memory Domain & Chat Integration
- `MemoryItem.kt`: Defines `MemoryLayer` (`SHORT_TERM`, `EPISODIC`, `SEMANTIC`, `PROJECT`, `INTERACTION`) and `MemoryCertainty` (`CONFIRMED`, `INFERRED`).
  - **Gap:** Missing `PROCEDURAL` workflow/convention memory layer; missing lifecycle states, expiration timestamps, sensitivity level, conflict linkage, and source provenance fields.
- `MemoryPrivacyFilter.kt`: Blocks credentials/API keys/JWTs/cards/SSN/Aadhaar and provides `redactTechnicalError`.
  - **Gap:** Does not screen sensitive personal categories (medical diagnoses, political affiliations, religious beliefs, sexual orientation) from auto-extraction unless explicitly authorized; no explicit sensitivity classifier.
- `MemoryFormationEngine.kt`: Extracts pattern-based memories synchronously in `YuzinViewModel.sendMessageInternal` when `profile.memoryEnabled == true`.
  - **Gap:** Immediately persists extracted/inferred facts silently rather than routing lower-certainty or sensitive-borderline observations through a `CANDIDATE` / `PENDING_APPROVAL` suggestion queue or honoring an `autoSuggestEnabled` / approval consent gate; `resolveConflicts` overwrites prior content destructively without keeping version/supersession history or surfacing ambiguous conflicts.
- `ContextualMemoryRetriever.kt`: Scores and retrieves relevant memories per turn with token/word matching and layer priorities.
  - **Gap:** Does not filter out `EXPIRED`, `OUTDATED`, `SUPERSEDED`, or `DELETED` memories; no explicit diversity/procedural handling or truthful retrieval status telemetry (`KEYWORD_ONLY`, budget tracking, token budget accounting).
- `PersonalityPromptBuilder.kt`: Formats retrieved memories under `"WHAT YOU REMEMBER ABOUT $userName:"` and keeps `[CONFIRMED]` / `[INFERRED]` markers plus `"CRITICAL MEMORY HONESTY RULE"`.
  - **Gap:** Lacks an explicit `<memory_context>` untrusted/non-instruction boundary fence separating stored conversational memory from system instructions, Knowledge Studio documents, and tool behavior; needs explicit procedural safety boundary and anti-fabrication wording.
- `ConversationEngine.kt` & `YuzinViewModel.kt`: Retrieve memories for relevant turns and parse `[MEMORY: ...]` model hints cleanly, and `deleteAccountAndData` wipes `repository.clearOwnerLocalCache(uid)` + training + knowledge + Firestore cloud data.
  - **Gap:** Inferred hints currently insert directly into Room (`memories`) even when approval/auto-suggest preferences would warrant candidate review; `deleteAccountAndData` must also wipe Phase 33 `MemoryIntelligenceStore` & backend memory records (`DELETE /v1/account/security-data`).

### 1.3 Android UI & Backend Contracts
- `MemoriesScreen.kt`: Clean Material 3 management UI with layer filters (`PROJECT`, `SEMANTIC`, `EPISODIC`, `INTERACTION`), search, add/edit/confirm/delete, and clear-all dialog.
  - **Gap:** Missing `PROCEDURAL` category filter/badge, pending approval review queue (`Approve`/`Reject`), truthful state banner (`EMPTY`, `DISABLED`, `CANDIDATES_AVAILABLE`, `PENDING_APPROVAL`, `ACTIVE`, `UNAVAILABLE`, `FAILED`), conflict review card, memory detail sheet (created/updated/provenance/expiration/history), and retention/auto-suggest settings controls.
- `PrivacyScreen.kt`: Already links to Memory Management and deletes cloud data. Can be enriched with clear explanation of memory consent, non-training guarantee, and sensitive data rejection.
- `AdvancedStudioScreen.kt`: Hosts Diagnostics, Training Lab, Knowledge Studio, Evaluation Dashboard; can surface a concise **Memory Intelligence** overview card linking to `MemoriesScreen` without disrupting existing Studio navigation or tests.
- `YuzinBackendContracts.kt` / `YuzinBackendApiService.kt` / `YuzinBackendClient.kt`: Has typed DTOs for conversations, evaluations, and Knowledge Studio (`Phase 32`), but zero `/v1/memory/*` contracts yet.

### 1.4 Python Backend (`backend/`)
- `backend/app/services/extensions.py`: Declares `MemoryRetrieverHook` on `ReservedExtensionHooks`, currently unused (`None`).
- `backend/app/storage/`: Contains `InMemory`, `SqliteSharedSecurityStorage`, `FirestoreSecurityStorage` + `knowledge_stores.py` and `eval_stores.py`. **No memory package or store exists yet (`backend/app/memory/` missing).**
- `backend/app/api/dispatcher.py`: Routes `/health`, `/ready`, `/v1/providers`, `/v1/usage`, `/v1/account/security-data`, `/v1/conversations/*`, `/v1/evaluations/*`, `/v1/knowledge/*`. Needs `/v1/memory/*` endpoints, `ConversationOrchestrator` memory retrieval hook wiring under bounded error-safe isolation, and `delete_account_security_records` memory cleanup.

---

## 2. Reused vs. Extended vs. Newly Added Components

| Area | Reused As-Is | Extended in Phase 33 | New in Phase 33 |
| :--- | :--- | :--- | :--- |
| **Database Schema** | Room v16 (`AppDatabase.kt`, `MemoryItem` table, `firestore.rules`) | — | `MemoryIntelligenceStore` (owner-scoped sidecar store) |
| **Android Memory Domain** | `MemoryDao`, existing sync structure | `MemoryItem` (`PROCEDURAL` layer), `MemoryPrivacyFilter`, `MemoryFormationEngine`, `ContextualMemoryRetriever`, `PersonalityPromptBuilder` | `MemoryIntelligenceModels`, `MemoryLifecycleManager`, `MemoryConflictEngine`, `MemoryContextAssembler`, `MemoryEngine`, `MemoryEvaluationAdapter` |
| **Android App Integration** | Gemini chat routing, Knowledge Studio, Training Lab, Voice/Timers | `ConversationEngine`, `YuzinViewModel` (`deleteAccountAndData`, chat hooks, state flows), `YuzinBackendContracts/ApiService/Client` | Pending suggestion approval, retention & conflict actions |
| **Android UI** | `YuzinNavigationShell`, `PrivacyScreen`, `AdvancedStudioScreen` | `MemoriesScreen`, `PrivacyScreen`, `AdvancedStudioScreen` | `MemoriesDetailAndSettingsComponents` (modular dialogs/detail sheet) |
| **Python Backend** | `BackendSettings`, `IdTokenVerifier`, `AppCheckVerifier`, `UsageQuotaStore`, `OwnershipStore`, `KnowledgeEngine` | `SecurityStorageBundle`, `main.py`, `dispatcher.py`, `orchestrator.py`, `prompt_builder.py`, `sqlite_store.py`, `firestore_store.py` | `backend/app/memory/` (`models`, `privacy`, `extractor`, `validation`, `classification`, `importance`, `dedup_conflict`, `lifecycle`, `retrieval`, `context_builder`, `engine`, `evaluation`), `backend/app/storage/memory_stores.py` |

---

## 3. Architectural Separation Guarantees Verified
1. **Conversation History** stays in `sessions` / `messages` (`Room`) and request turns.
2. **Knowledge Engine (Phase 32)** stays in `KnowledgeDocument` / `KnowledgeChunk` / `KnowledgeCollection` and `KnowledgeEngine` (`/v1/knowledge/*`).
3. **Memory Intelligence (Phase 33)** operates exclusively on conversational user memories (`MemoryItem` + `MemoryIntelligenceStore` on Android; `backend/app/memory/` + `/v1/memory/*` on backend) with separate prompt sections (`<knowledge_context>` vs `<memory_context>`), separate deletion controls, and zero cross-contamination.
