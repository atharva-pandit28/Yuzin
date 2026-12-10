# YUZIN PHASE 32 — KNOWLEDGE ENGINE ARCHITECTURE

**Date:** 2026-12-10  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Database:** Room v16 (preserved unchanged) + Backend Pluggable Storage (`InMemoryKnowledgeStore`, `SqliteKnowledgeStore`, `FirestoreKnowledgeStore`)

---

## 1. Architectural Overview

Phase 32 establishes an end-to-end, security-hardened **Personal Knowledge Engine** spanning both the **Android application** (`app/`) and the **Python FastAPI backend** (`backend/app/knowledge/`), while keeping Yuzin's active Android conversation engine on **Gemini through Firebase AI Logic** and keeping **RAG Knowledge Indexing strictly isolated from Model Training exports**.

```
┌────────────────────────────────────────────────────────────────────────────┐
│                           ANDROID CLIENT (Kotlin / Compose)               │
│                                                                            │
│  SAF OpenDocument (PDF/DOCX/TXT/MD/HTML/CSV/JSON/JSONL)                    │
│     │                                                                      │
│     ▼                                                                      │
│  DocumentIngestionExtractor ──▶ KnowledgeProcessingPipeline                │
│     │                              │  (Normalize, SHA-256 Dedupe, Chunk,   │
│     │                              │   Version/Supersede, Quality Gates)   │
│     │                              ▼                                       │
│     │                    KnowledgeStudioManager + Room v16                 │
│     │                      (Collections CRUD, Orphan Audit, clearAllOwner) │
│     │                              │                                       │
│     ▼                              ▼                                       │
│  DefaultYuzinBackendClient ◀── SemanticKnowledgeRetriever / HybridRagEngine│
│   (/v1/knowledge/* DTOs)           │  (BM25 + Synonyms + Trigram + RRF;    │
│                                    │   UnconfiguredEmbeddingProvider)      │
│                                    ▼                                       │
│                         ReasoningStrategyEngine                            │
│                    (<untrusted_knowledge_passage> Fence)                   │
│                                    │                                       │
│                                    ▼                                       │
│                      Gemini (Firebase AI Logic) Chat                       │
│                   + Interactive Citation Inspection Card                   │
└────────────────────────────────────┬───────────────────────────────────────┘
                                     │ HTTPS + Bearer Firebase ID Token
                                     │       + X-Firebase-AppCheck
                                     ▼
┌────────────────────────────────────────────────────────────────────────────┐
│                          PYTHON BACKEND (FastAPI / WSGI-ASGI)              │
│                                                                            │
│  RequestDispatcher (/v1/knowledge/*)                                       │
│     ├─ Fail-Closed Firebase Auth + App Check + CORS + Payload Caps         │
│     ├─ RateLimiter + Per-User Quota + UID Ownership Verification           │
│     ▼                                                                      │
│  KnowledgeEngine (`backend/app/knowledge/engine.py`)                       │
│     ├─ DocumentParserRegistry (`parsers.py`: 8 formats + HTML sanitizer)   │
│     ├─ DocumentNormalizer & DocumentChunker (`chunker.py`: 750c / 120c)    │
│     ├─ EmbeddingProviderInterface (`embeddings.py`: NOT_CONFIGURED honest) │
│     ├─ HybridRetrievalEngine & KnowledgeContextBuilder (`retrieval.py`)    │
│     └─ KnowledgeEvaluationAdapter (`evaluation.py`: dev-v1 / heldout-v1)   │
│                                    │                                       │
│                                    ▼                                       │
│  KnowledgeStoreProtocol (`backend/app/storage/knowledge_stores.py`)        │
│     ├─ InMemoryKnowledgeStore (local tests)                                │
│     ├─ SqliteKnowledgeStore (restart-safe local persistence)               │
│     └─ FirestoreKnowledgeStore (production distributed storage)            │
└────────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Core Architectural Modules

| Layer | Component | Responsibility |
|---|---|---|
| **Backend Domain Models** | `backend/app/knowledge/models.py` | `DocumentFormat`, `KnowledgeState`, `EmbeddingStatus`, `SearchMode`, `KnowledgeCollection`, `KnowledgeDocument`, `KnowledgeChunk`, `RetrievedPassage`, `KnowledgeCitation`, `KnowledgeContextBundle`, prompt-injection detector (`has_prompt_injection_signals`), log redaction (`redact_document_summary`). |
| **Backend Parsing** | `backend/app/knowledge/parsers.py` | Pure-stdlib `DocumentParserRegistry` supporting PDF (stream + `zlib.decompress`), DOCX (`word/document.xml` paragraphs + `<w:tbl>` tables), HTML (`_SafeHtmlExtractor` stripping `<script>`/`<style>`/`<noscript>`/`<iframe>`/`<svg>`/`<template>`), Markdown, TXT, CSV, JSON, and JSONL. |
| **Backend Chunking** | `backend/app/knowledge/chunker.py` | `DocumentNormalizer` + `DocumentChunker` (750-char max chunk, 120-char overlap, heading stack paths, SHA-256 content hashes, keyword extraction). |
| **Backend Embeddings** | `backend/app/knowledge/embeddings.py` | `EmbeddingProviderInterface`, `UnconfiguredEmbeddingProvider` (truthful `NOT_CONFIGURED`), `CallableEmbeddingProvider` (dimension, NaN/Inf, L2 normalization, retry validation). |
| **Backend Retrieval** | `backend/app/knowledge/retrieval.py` | `KeywordSearchEngine` (BM25 + synonyms + heading/keyword boost), optional cosine similarity when real vectors exist, Reciprocal Rank Fusion (RRF), MMR/MMR-like overlap deduplication, neighbor expansion, `KnowledgeContextBuilder` with `<untrusted_knowledge_passage>` isolation tags and anti-injection system notice. |
| **Backend Orchestration** | `backend/app/knowledge/engine.py` | `KnowledgeEngine` enforcing `KnowledgeQuotaConfig`, default collection provisioning, CRUD, document ingestion/version superseding/re-indexing, cascade deletes, index consistency audit, search, grounded query preview, and full account knowledge deletion. |
| **Backend Evaluation** | `backend/app/knowledge/evaluation.py` | `KnowledgeEvaluationAdapter` running synthetic `knowledge-dev-v1` (5 cases) and `knowledge-heldout-v1` (3 cases) in sandboxed `__eval_synthetic_knowledge_sandbox__` with zero private user data leakage. |
| **Backend Storage** | `backend/app/storage/knowledge_stores.py` | `InMemoryKnowledgeStore`, `SqliteKnowledgeStore`, and `FirestoreKnowledgeStore` sharing identical owner-isolated semantics and atomic version deactivation. |
| **Backend Routing** | `backend/app/api/dispatcher.py` | 11 `/v1/knowledge/*` endpoints gated behind Firebase Auth, App Check, rate limiting, UID checks, and body caps; account deletion hook cleans all user knowledge collections, documents, and chunks. |
| **Android Storage & Domain** | `KnowledgeStudioManager.kt`, `DocumentIngestionExtractor.kt`, `SemanticKnowledgeRetriever.kt`, `ReasoningStrategyEngine.kt` | SAF document import (incl. HTML), Collections CRUD, versioned re-index & orphan cleanup, truthful `KnowledgeEngineState`, `clearAllOwnerData(uid)`, `<untrusted_knowledge_passage>` prompt isolation. |
| **Android Backend Client & UI** | `YuzinBackendContracts.kt`, `YuzinBackendApiService.kt`, `YuzinBackendClient.kt`, `KnowledgeStudioSections.kt`, `KnowledgeStudioDialogs.kt`, `ChatMessageBubble.kt`, `YuzinViewModel.kt` | Typed DTOs + Retrofit endpoints, Collections bar/dialog, Reindex/Detail sheet, Retrieval Evaluation trigger, clickable chat citation inspection dialog. |

---

## 3. Room v16 Schema Preservation & Isolation Guarantees

- **Zero Schema Migration Risk:** Android keeps `AppDatabase` at `@Database(version = 16)` unchanged. Existing `knowledge_documents.datasetId` maps cleanly to `collectionId`, and `knowledge_documents.datasetVersion` tracks monotonic document versions (`v1`, `v2`, ...). Collection metadata resides cleanly in `KnowledgeStudioManager` with owner-scoped isolation.
- **RAG vs. Training Boundary:** `KnowledgeTrainingExporter` remains decoupled from Knowledge Library RAG indexing so imported user PDFs, DOCX files, HTML pages, and notes are grounded at query time rather than leaked into fine-tuning exports.
- **Groq & Gemini Boundary:** Production Android chat prompts continue routing through Firebase AI Logic Gemini (`ChatScreen` unchanged except tappable citation cards). Groq backend adapters remain text-only and do not fabricate embedding vectors.
