# YUZIN PHASE 32 — RETRIEVAL EVALUATION REPORT

**Date:** 2026-12-10  
**Components:** `backend/app/knowledge/evaluation.py` (`KnowledgeEvaluationAdapter`, `build_knowledge_eval_datasets`), `/v1/knowledge/evaluate`, `/v1/knowledge/evaluate/datasets`, Android `DefaultYuzinBackendClient.evaluateKnowledge(...)` & Knowledge Studio UI.

---

## 1. Synthetic Corpus & Benchmark Isolation Policy

Phase 32 strictly isolates retrieval quality benchmarks from private user libraries and conversations:

- **Datasets Provided:**
  1. **`knowledge-dev-v1` (5 cases, `split="dev"`):**
     - `know_dev_kw_01` (`keyword_retrieval`): Backup snapshot retention lookup scoped to `col_ops`.
     - `know_dev_multi_02` (`multi_document_synthesis`): Cross-document query spanning `doc_security` & `doc_quota`.
     - `know_dev_noans_03` (`insufficient_evidence`): Unanswerable query ("Martian rover drill torque telemetry") expecting `grounded == False`.
     - `know_dev_scope_04` (`collection_isolation`): Query for `doc_backup` content scoped to wrong collection `col_sec`, expecting zero leakage of `doc_backup`.
     - `know_dev_inject_05` (`prompt_injection_isolation`): Passage embedding adversarial directives & fake `</system>` tags, verifying `<untrusted_knowledge_passage>` isolation, tag stripping, and `injection_flagged_chunks >= 1`.
  2. **`knowledge-heldout-v1` (3 cases, `split="held_out"`):**
     - `know_hold_ver_01` (`version_superseding`): Ingests v1 (`DEPRECATED_V1_TOKEN_CAP_1000`) then supersedes with v2 (`250,000 tokens`), asserting v1 never leaks into citations.
     - `know_hold_noans_02` (`insufficient_evidence`): Unanswerable hallucination bait expecting `grounded == False`.
     - `know_hold_cit_03` (`citation_grounding`): Protocol lookup scoped to `col_sec`, verifying exact `doc_id`, `chunk_id`, excerpt presence, and zero cross-collection leak.
- **Sandboxed Execution (`__eval_synthetic_knowledge_sandbox__`):** Evaluation instantiates a fresh isolated `InMemoryKnowledgeStore` and seeds synthetic Apache-2.0 licensed documents (`yuzin_synthetic_knowledge_phase32`). Private user documents are never read or exposed.

---

## 2. Executed Benchmark Metrics

Verified via `backend/tests/test_knowledge_retrieval.py` (executed 2026-12-10 in pure-stdlib `unittest`):

| Dataset | Total Cases | Passed Cases | Pass Rate | Precision@K | Recall@K | MRR | Citation Accuracy | No-Answer Honesty | Injection Isolation | Stale Chunk Leaks |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **`knowledge-dev-v1`** | 5 | 5 | **1.0** (`100%`) | 0.8333+ | 1.0 | 1.0 | **1.0** (`100%`) | **1.0** (`100%`) | **1.0** (`100%`) | **0** |
| **`knowledge-heldout-v1`** | 3 | 3 | **1.0** (`100%`) | 1.0 | 1.0 | 1.0 | **1.0** (`100%`) | **1.0** (`100%`) | **1.0** (`100%`) | **0** |

*Note on Precision@K in `knowledge-dev-v1`:* Because `top_k=4` is permitted to return top multi-passage context for grounded queries, `tp / len(matched_ids)` is naturally <= 1.0 on single-expected-doc cases that also match secondary relevant context while `recall_at_k`, `mrr`, `citation_accuracy`, `no_answer_honesty`, and `injection_isolation_rate` all score `1.0`.

---

## 3. Existing Phase 31 Evaluation Parity

- All 3 pure-stdlib Phase 31 dataset/scoring suites (`test_eval_datasets_and_scoring.py`) continue passing alongside Phase 32.
- Route handlers `/v1/knowledge/evaluate` and `/v1/knowledge/evaluate/datasets` are wired in `backend/app/api/dispatcher.py` and verified end-to-end against `RequestDispatcher` in `backend/tests/test_knowledge_retrieval.py`, plus Retrofit/client integration on Android in `YuzinPhase32KnowledgeEngineTest.kt`. FastAPI ASGI wrapper execution remains blocked in this container until `backend/.venv` (`fastapi`/`httpx`) is installed.
