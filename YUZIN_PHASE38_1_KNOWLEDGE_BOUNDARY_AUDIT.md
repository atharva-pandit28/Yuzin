# YUZIN PHASE 38.1 — KNOWLEDGE, MEMORY & PRODUCTION CHAT BOUNDARY AUDIT

## 1. Audited Files
- `backend/app/teacher_council/coordinator.py` (`_PII_REJECT_PATTERNS`, `execute_task`)
- `backend/app/teacher_council/dataset_curation.py` (`_BLOCKED_TRAINING_ORIGINS`, `curate_candidate`)
- `backend/app/teacher_council/engine.py` (`review_response` hook & `get_status`)
- `backend/app/teacher_council/registry.py` (`TeacherRegistry.register_teacher`)
- `app/src/main/java/com/example/domain/orchestration/ModelOrchestrationCoordinator.kt`
- `app/src/main/java/com/example/domain/orchestration/TaskRoutingPolicyEngine.kt`
- `app/src/main/java/com/example/data/local/AppDatabase.kt`
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilCoordinator.kt`

## 2. Verified Isolation Boundaries

| Boundary | Enforcement Mechanism | Verification Evidence | Status |
| :--- | :--- | :--- | :--- |
| **Knowledge Engine (Phase 32) vs. Training Data** | Both `TeacherRequestCoordinator.execute_task()` (`coordinator.py` lines 275–285) and `DatasetCurationEngine.curate_candidate()` (`dataset_curation.py` lines 24–30, 122–127) plus Android `TeacherCouncilCoordinator.submitCandidateForCuration()` (`TeacherCouncilCoordinator.kt` lines 83–89, 188–190) reject `source_origin` in `{"knowledge_engine_raw_doc", "rag_chunk", "knowledge_library", "research_unapproved", "memory_private_unapproved"}`. | `test_coordinator_partial_failure_dedupe_privacy_and_kb_isolation`, `test_phase38_1_dataset_export_manifest_multi_phase_leakage_and_license`, `phase38_1_expanded_heldout_and_origin_boundaries` | Verified |
| **Memory Intelligence (Phase 33) vs. External Teachers** | `ExistingRegistryTeacherAdapter` forces `ContextLimits(max_history_turns=0)`. `TeacherRequestCoordinator` blocks `memory_private_unapproved` origin, rejects unopted private chats (`allow_private_conversation_learning=False`), and rejects raw PII (`PII_DETECTED_IN_TEACHER_PROMPT`). | `test_coordinator_partial_failure_dedupe_privacy_and_kb_isolation`, `adapters.py` lines 850–856 | Verified |
| **Phase 36 Model Orchestration & Gemini Production Lock** | `TeacherRegistry.register_teacher()` (`registry.py` lines 98–106) bridges an adapter into Phase 36 `ProviderCapabilityRegistry._adapters` ONLY if `is_configured()[0]` is `True` and `pid != "gemini"`, always with `make_default=False` and `ProviderDeploymentRole.STAGING`. Unconfigured `"openai"` remains in `planned_providers`. Android `ModelOrchestrationCoordinator.kt` (`lines 398, 629`) locks `allowAutomaticSwitching = false`. | `test_unified_orchestration_and_routing.py` (`8/8`), `YuzinPhase36ModelOrchestrationTest`, `YuzinPhase38TeacherCouncilTest` | Verified |
| **Phase 37 Research vs. Teacher Consensus** | `TeacherComparisonEngine` requires `ResearchIntelligenceEngine` claim verification on `requires_factual_verification=True` and prevents teacher consensus from overriding unverified claims (`majority_is_not_truth_enforced=True`). | `test_comparison_majority_is_not_truth_and_self_approval_blocked`, `YuzinPhase37ResearchIntelligenceTest` | Verified with mocks |
| **Room Database Schema Integrity** | `AppDatabase.kt` line 63 remains `version = 16`. Teacher Council adds zero Room entities or migrations, keeping schema intact. | Verified via APK / Robolectric test `db.openHelper.readableDatabase.version == 16` | Verified |
| **Studio 5-Tab Navigation & Voice/TTS** | `StudioSection.entries.size == 5` preserved; Teacher Council is routed cleanly via `YuzinDestination.TEACHER_COUNCIL` from `AdvancedStudioScreen`. Voice/TTS tests pass untouched. | `YuzinPhase28_8AdvancedStudioConsolidationTest`, `YuzinVoicePipelineTest`, `YuzinPhase38TeacherCouncilTest` | Verified |

## 3. Daily Scheduler Boundary on Knowledge Engine
- `DailyLearningScheduler` records `knowledge_updates_proposed = 0` during cycles; it produces only training candidates inside `DatasetCurationEngine` (requiring human review) and never writes directly into Phase 32 Knowledge Engine chunks or stores.
