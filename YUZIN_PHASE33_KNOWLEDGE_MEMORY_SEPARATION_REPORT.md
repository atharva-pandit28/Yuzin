# YUZIN PHASE 33 — KNOWLEDGE VS. MEMORY SEPARATION REPORT

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Strict Three-Way Boundary Enforcement

Yuzin enforces hard structural isolation across all three persistence & retrieval domains:

| Dimension | Conversation History | Knowledge Engine (Phase 32) | Memory Intelligence (Phase 33) |
| :--- | :--- | :--- | :--- |
| **Domain Purpose** | Verbatim multi-turn chat log inside sessions | Imported documents, manuals, technical specs, notes | Personal conversational facts, goals, projects, style/workflow preferences |
| **Android Storage** | Room `sessions` & `messages` | Room `knowledge_*` + `SemanticKnowledgeRetriever` | Room `memories` + `MemoryIntelligenceStore` (`yuzin_memory_intel/`) |
| **Backend Storage** | Orchestrator turn state & ownership store | `SqliteKnowledgeStore` / `FirestoreKnowledgeStore` (`knowledge_*`) | `SqliteMemoryStore` / `FirestoreMemoryStore` (`memory_*`) |
| **Backend API Surface** | `/v1/conversations/*` | `/v1/knowledge/*` | `/v1/memory/*` |
| **Prompt Container** | Message history turns | `<untrusted_knowledge_passage>` + citations | `<memory_context type="conversational_user_memory" trusted_instructions="false">` |
| **Wipe Isolation** | Clearing Memories leaves Sessions/Messages untouched | Clearing Memories leaves Knowledge Studio chunks intact | Clearing Knowledge or History leaves Memory intact (Account Wipe clears all) |

---

## 2. Verified Non-Interference Evidence

1. **`YuzinPhase33MemoryEngineTest` Test 06**:
   - Seeds an active session + chat message (`"Discuss SQLite storage"`), a Knowledge Studio indexed chunk (`SemanticKnowledgeRetriever.updateApprovedLibraryChunks`), and conversational memories.
   - Executes `vm.clearAllMemories()` and verifies:
     - All conversational memories are cleared (`vm.memories.value.isEmpty()`).
     - `repository.getRecentMessagesSync(sessionId).size == 1` (Conversation History preserved).
     - `SemanticKnowledgeRetriever.getApprovedLibraryChunksCount("local_user") == 1` (Knowledge Studio chunks preserved).
2. **`backend/tests/test_memory_security_and_api.py`**:
   - Verifies `/v1/memory/all` clears conversational memory records while leaving `/v1/knowledge/documents` intact, and `/v1/knowledge/*` remains unaffected by `/v1/memory/*` lifecycle mutations.
3. **`PersonalityPromptBuilder.kt`**:
   - Formats Knowledge Studio matches via `ReasoningStrategyEngine.formatLibraryContextDirective` inside knowledge citations, separately from `WHAT YOU REMEMBER ABOUT $userName:` / `<memory_context>`.
