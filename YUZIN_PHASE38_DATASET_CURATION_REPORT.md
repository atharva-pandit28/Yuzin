# YUZIN PHASE 38 — DATASET CURATION REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/dataset_curation.py` (`DatasetCurationEngine`) and Android `DatasetCurationCategory` / `TeacherCouncilCoordinator`.

## 2. All 13 Curated Training Categories Supported
1. `GENERAL_CONVERSATION` (`general_conversation`)
2. `EMOTIONAL_SUPPORT` (`emotional_support`)
3. `MEMORY_AWARE_ASSISTANCE` (`memory_aware_assistance`)
4. `KNOWLEDGE_RETRIEVAL` (`knowledge_retrieval`)
5. `RESEARCH_SYNTHESIS` (`research_synthesis`)
6. `CODING` (`coding`)
7. `DEBUGGING` (`debugging`)
8. `TASK_PLANNING` (`task_planning`)
9. `SAFETY_REFUSAL` (`safety_refusal`)
10. `UNCERTAINTY_HANDLING` (`uncertainty_handling`)
11. `MULTILINGUAL` (`multilingual`)
12. `HINGLISH` (`hinglish`)
13. `SUMMARIZATION` (`summarization`)

## 3. Deduplication, Held-Out Leakage Guard, and Human Review Workflow
- **Deduplication:** Canonical SHA-256 over normalized `(prompt_text, target_response)` rejects duplicate training candidates cleanly.
- **Held-Out Benchmark Leakage Guard:** Prompts matching Phase 31 (`heldout-v1`), Phase 37, or Phase 38 held-out evaluation cases are rejected from training dataset ingestion (`ValueError` / `IllegalArgumentException`).
- **Knowledge Engine Isolation:** Any candidate originating from `knowledge_engine_raw_doc` or Knowledge Engine document storage is blocked from auto-curation.
- **Human Review States:** Operators approve (`APPROVED`), reject (`REJECTED`), or request edits (`NEEDS_CORRECTION` / `UNDER_REVIEW`) with explicit `reviewer_uid`, preserving owner isolation across Firebase accounts.
- **Approved Export:** `export_approved_jsonl()` exports strictly `APPROVED`, non-quarantined, `VERIFIED_PERMISSIVE` examples for the requested owner workspace.
