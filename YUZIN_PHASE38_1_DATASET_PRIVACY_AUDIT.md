# YUZIN PHASE 38.1 — DATASET CURATION & PRIVACY AUDIT

## 1. Audited Files
- `backend/app/teacher_council/dataset_curation.py` (`DatasetCurationEngine`)
- `backend/app/teacher_council/coordinator.py` (`TeacherRequestCoordinator`)
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilCoordinator.kt`
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilModels.kt`

## 2. Category, Provenance & Privacy Controls
- **13 Curated Categories Verified (`models.py` & `TeacherCouncilModels.kt`):** All 13 categories (`general_conversation`, `reasoning`, `coding`, `research`, `knowledge_retrieval`, `memory_aware_assistance`, `emotional_intelligence`, `hindi`, `english`, `hinglish`, `tool_planning`, `instruction_following`, `safety_refusal`) exist in parity between Python `DatasetCategory` and Android `DatasetCurationCategory`.
- **Private Conversation Opt-In Default Off:** `TeacherBudgetConfig.allow_private_conversation_learning = False` by default. `TeacherRequestCoordinator.execute_task()` requires BOTH `task.includes_private_conversation == True` and BOTH flags (`task.explicit_user_opt_in == True` AND owner policy `allow_private_conversation_learning == True`); otherwise raises `ForbiddenError("PRIVATE_CONVERSATION_LEARNING_BLOCKED")`. `DatasetCurationEngine.curate_candidate()` independently enforces `includes_private_conversation && not explicit_user_opt_in -> ForbiddenError`.
- **Raw PII Blocking Before Transmission:** `TeacherRequestCoordinator.sanitize_learning_prompt()` evaluates `_PII_REJECT_PATTERNS` on raw unredacted input (`sk-*`, `gsk_*`, `AIza*`, emails, phone numbers) so prompts containing PII are rejected cleanly (`PII_DETECTED_IN_TEACHER_PROMPT`) instead of silently mutated and sent externally.
- **No Teacher-Authored Dataset Approval:** `DatasetCurationEngine.review_candidate()` rejects `*_teacher`, `openai_teacher`, `claude_teacher`, and `groq_teacher` as reviewers (`TEACHER_REVIEWER_FORBIDDEN`), blocks approving `QUARANTINED`, `DUPLICATE`, or `RESTRICTED_NO_TRAINING` records, and requires explicit `human_reviewed = True`.

## 3. Phase 38.1 Remediations Applied
1. **Multi-Phase Held-Out Benchmark Leakage Prevention (`dataset_curation.py` lines 53–87 & `TeacherCouncilCoordinator.kt` lines 66–81):**
   - Previously checked only Phase 31 `heldout-v1`.
   - Updated to load held-out prompts/responses from **four benchmark sources**: Phase 31 (`EvaluationDatasetRegistry`), Phase 36 (`_build_orchestration_heldout_cases()`), Phase 37 (`ResearchEvaluationEngine._heldout_cases()`), and Phase 38 (`_PHASE38_HELDOUT_PROMPTS`), using token Jaccard overlap (`>= 0.65` prompt, `>= 0.70` response). Android mirror list expanded to match.
2. **Mandatory Provenance & Restricted-License Quarantine (`dataset_curation.py` lines 128–157, 219–223):**
   - Empty `provenance` is rejected with `INVALID_PROVENANCE`.
   - `DatasetLicenseClass.RESTRICTED_NO_TRAINING` forces `initial_status = QualityStatus.QUARANTINED` on curation and triggers `RESTRICTED_LICENSE_CANNOT_APPROVE` if approval is attempted.
3. **Deterministic Manifest SHA-256 & Export Filtering (`dataset_curation.py` lines 277–333, `dispatcher.py` lines 1805–1807):**
   - Added `get_dataset_manifest()` and `export_approved_jsonl()` exposed via `GET /v1/teacher-council/datasets/export`.
   - Exports include only items where `quality_status == APPROVED`, `human_reviewed == True`, non-restricted license, and held-out leakage check passes, computing a canonical `manifest_sha256` across sorted rows.

## 4. Verification Status
- **Verified:** Held-out leakage blocking across Phase 31/36/37/38, quarantine/duplicate/restricted-license approval blocks, provenance check, PII blocking, private-conversation default exclusion, deterministic `manifest_sha256`, and JSONL export exclusions all passed in `test_teacher_council.py` (`12/12`) and `YuzinPhase38TeacherCouncilTest` (`6/6`).
