# YUZIN PHASE 39: DATASET PIPELINE REPORT

## 1. Implementation Summary
- **Backend Module:** `backend/app/model_adaptation/dataset_pipeline.py` (`AdaptationDatasetPipeline`)
- **Android Counterpart:** `ModelAdaptationCoordinator.prepareDatasetFromCandidates(...)` in `app/src/main/java/com/example/domain/adaptation/ModelAdaptationCoordinator.kt`
- **Reuse Boundary:** Wraps Phase 38/38.1 `DatasetCurationEngine` and `IndependentQualityController` (`backend/app/teacher_council/quality_control.py`) rather than duplicating held-out leakage rules, provenance tracking, or PII/secret scanners.

## 2. Dataset Lifecycle & Controls
1. **License & Provenance Filtering:**
   - Rejects `DatasetLicenseClass.RESTRICTED_NO_TRAINING` rows during preparation and JSONL import.
   - Requires non-empty `provenance`, valid prompt (`>= 4` chars) and target response (`>= 6` chars).
2. **PII / Secrets / Unsafe Filtering:**
   - Uses `IndependentQualityController.contains_pii_or_secrets()` (detects OpenAI `sk-`, Groq `gsk_`, Google `AIza`, and email addresses) and `IndependentQualityController.contains_unsafe_content()`.
3. **Deduplication & Held-Out Leakage Protection:**
   - Reuses `DatasetCurationEngine` held-out leakage guards across Phase 31/36/37/38 benchmarks and duplicate content hash checks.
4. **Cross-Candidate Contradiction Detection:**
   - Groups approved candidates by subject key (`_subject_key`) and compares affirmative vs negative response polarity (`_polarity`), recording structured `ContradictionFinding` records and preventing contradictory conflicts from polluting training splits silently.
5. **Deterministic Train / Validation Separation & Checksums:**
   - Deterministically partitions curated examples into `AdaptationSplit.TRAIN`, `AdaptationSplit.VALIDATION`, and `AdaptationSplit.EXCLUDED` stratified across categories, emitting canonical `train_manifest_sha256` and `validation_manifest_sha256` hashes in `PreparedDatasetBundle`.
6. **Path-Traversal-Safe JSONL Export / Import:**
   - `resolve_safe_path()` confines file exports/imports to `allowed_io_root` via canonical `Path.resolve()` boundary checks, rejecting `..` traversal, symlinks escaping root, disallowed extensions (non-`.jsonl`), and payloads > 1 MiB (`_MAX_IMPORT_BYTES`).

## 3. Verified Endpoints & Tests
- `GET /v1/model-adaptation/datasets/prepare`
- `GET /v1/model-adaptation/datasets/export`
- `POST /v1/model-adaptation/datasets/import`
- Verified by `YuzinPhase39ModelAdaptationTests.test_1_dataset_provenance_dedup_contradictions_leakage_and_split_checksums` and `test_2_path_traversal_and_unsafe_file_ingestion_blocked` (both PASSED).
