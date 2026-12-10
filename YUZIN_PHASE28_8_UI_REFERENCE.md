# YUZIN PHASE 28.8 — UI & COMPONENT REFERENCE

All Advanced Studio screens share the Phase 28.2 Calm Companion Canvas design tokens (`YuzinTheme.colors`, `YuzinTheme.spacing`, `YuzinTheme.typography`, `YuzinComponentShapes`), Material 3 dynamic light/dark surfaces, `>= 48.dp` interactive touch targets, and responsive `YuzinWindowSize` layouts (`COMPACT`, `MEDIUM`, `EXPANDED`).

---

## 1. Shared Studio Chrome (`com.example.ui.screens.studio`)

| Component | File | Purpose & TestTags |
|---|---|---|
| `StudioTopAppBar` | `AdvancedStudioSharedComponents.kt` | Unified M3 `TopAppBar` with title (`titleTestTag`), optional subtitle, back button (`backTestTag`, `minimumInteractiveComponentSize()`), and slot actions. |
| `StudioSectionSwitcherBar` | `AdvancedStudioSharedComponents.kt` | Horizontal `FilterChip` bar (`studio_section_switcher`) switching across `studio_nav_overview`, `studio_nav_knowledge`, `studio_nav_training`, and `studio_nav_diagnostics` (`heightIn(min = 48.dp)`). |
| `StudioAdaptiveBody` | `AdvancedStudioSharedComponents.kt` | `BoxWithConstraints` responsive wrapper (`640dp` compact, `780dp` medium, `920dp` expanded) with `WindowInsets.navigationBars` padding. |
| `StudioHealthBadge` | `AdvancedStudioSharedComponents.kt` | Semantic status pill for `HEALTHY`, `DEGRADED`, `UNAVAILABLE`, `UNKNOWN`. |
| `StudioRoleBadge` | `AdvancedStudioSharedComponents.kt` | Displays `Guest`, `Owner`, or `Admin` RBAC role badge. |
| `StudioBoundaryBanner` | `AdvancedStudioSharedComponents.kt` | Merged accessibility informational card clarifying Retrieval vs. Training and Evaluation vs. Weight Updates. |

---

## 2. Consolidated Overview (`AdvancedStudioScreen.kt`)

- **Top bar:** `"Advanced Studio"` (`advanced_studio_screen_title`), back button (`advanced_studio_back_btn`).
- **Workspace Status Grid (`studio_overview_status_grid`):**
  - 1-column stack on `COMPACT`, 2-column Knowledge + Training row + full-width Diagnostics card on `MEDIUM`/`EXPANDED`.
  - Cards: `studio_entry_knowledge_studio`, `settings_training_lab_entry`, `settings_ai_diagnostics_entry`.
- **Recent Activity (`studio_recent_activity_card`):** Displays up to 5 timestamp-sorted events from Knowledge ingestion, Training jobs, Governance audits, and live Diagnostics probes (or `studio_recent_activity_empty` when zero events exist).
- **AI Budget & Telemetry (`ai_budget_card`):** Mode selector (`ai_budget_btn_ECONOMY`, `ai_budget_btn_BALANCED`, `ai_budget_btn_HIGH`), usage progress bar, live search counters, `toggle_deep_blaze_model`, `reset_ai_usage_btn`.
- **Upcoming Intelligence Readiness (`studio_future_readiness_card`):** Read-only readiness items `studio_future_knowledge_engine`, `studio_future_emotional_intelligence`, `studio_future_memory_intelligence`.

---

## 3. Standalone Knowledge Studio (`KnowledgeStudioScreen.kt`)

- **Top bar:** `"Knowledge Studio"` (`knowledge_studio_title`), back (`knowledge_studio_back_btn`), role (`knowledge_studio_role_badge`), refresh (`knowledge_studio_refresh_btn`).
- **5 Focused Tabs:**
  1. `Overview` (`knowledge_tab_overview`): `knowledge_rag_boundary_banner`, `knowledge_overview_card`, storage quota, import/export actions (`knowledge_overview_import_btn`, `knowledge_overview_export_btn`).
  2. `Sources & Docs` (`knowledge_tab_sources`): Search/domain/language filters + `KnowledgeDocumentCard` (`knowledge_doc_card_<id>`, `knowledge_approve_btn_<id>`, `knowledge_reject_btn_<id>`, `knowledge_reprocess_btn_<id>`, `knowledge_delete_btn_<id>` opening `YuzinBoundedDialog` with `knowledge_confirm_delete_btn_<id>`).
  3. `Retrieval Testing` (`knowledge_tab_testing`): Live local `SemanticKnowledgeRetriever` query bar (`knowledge_search_input`) + chunk preview results (`knowledge_search_results`).
  4. `Indexing & Config` (`knowledge_tab_indexing`): `rag_embedding_status_card` (`EMBEDDING_PROVIDER_NOT_CONFIGURED`), `rag_config_card`, `rag_run_eval_btn`, `rag_eval_card`, `rag_connectors_card`.
  5. `Ingestion & Feeds` (`knowledge_tab_ingestion`): 12-stage ingestion queue + read-only live info feeds (`knowledge_live_empty_card`).

---

## 4. Focused Training Lab (`TrainingLabScreen.kt`)

- **Focused Studio Mode (`onNavigateToKnowledgeStudio != null`):** 8 tabs (`Overview`, `Datasets`, `Examples`, `Evaluation`, `Experiments`, `Models & Config`, `Cloud Infra`, `Governance`). Omits `training_tab_knowledge`, `training_tab_intelligence`, `training_tab_ingestion` and links via `training_open_knowledge_studio_btn`.
- **Legacy Standalone Mode (`onNavigateToKnowledgeStudio == null`):** Retains all 11 `TrainingLabTab` entries for backward test/caller compatibility.
- **Modular Sections:**
  - `BehaviourTrainingCards.kt` / `BehaviourTrainingSecondaryCards.kt` / `BehaviourTrainingDialogs.kt`: Overview (`behaviour_readiness_status`), Feedback triage (`feedback_card_*`), Examples curation (`create_behaviour_example_btn`), Personality/Multilingual guides, Dataset Curation, Privacy Consent, and JSONL Export (`export_behaviour_jsonl_btn`, `behaviour_export_preview`).
  - `TrainingLabEvalAndGovernanceSection.kt`: Infra status matrix (`training_infra_summary_card`, `training_infra_check_*`), Local RAG Evaluation (`training_run_local_eval_btn`), Governance policy (`training_policy_card`), and `Future Teacher Council Readiness` (`training_teacher_council_card`, `teacher_council_teacher_openai`, `teacher_council_teacher_claude`).

---

## 5. Categorized Diagnostics (`DiagnosticsScreen.kt` & `DiagnosticsCategoriesSection.kt`)

- **Top bar:** `"AI Connectivity & Diagnostics"` (`diagnostics_screen_title`), back (`diagnostics_back_btn`).
- **Live Probes Card (`safe_diagnostics_card`):** Guest/Signed-in mode notice (`diagnostics_guest_banner`), `TEST LIVE GEMINI` (`diagnostics_test_gemini_btn`), side-by-side `Test Voice` (`diagnostics_test_voice_btn`) and `Test Mic` (`diagnostics_test_mic_recognition_btn`), probe result card (`diagnostics_live_probe_card`), all 8 `diagnostic_check_<id>` rows, and PII-redacted export (`copy_safe_diagnostics_btn`).
- **8 Categorized Health Cards (`DiagnosticsCategoriesSection.kt`):**
  - 1-col on `COMPACT`, 2-col grid on `MEDIUM`/`EXPANDED`: `diag_category_app_health`, `diag_category_backend_providers`, `diag_category_auth_sync`, `diag_category_knowledge_system`, `diag_category_voice_audio`, `diag_category_database_storage`, `diag_category_permissions`, `diag_category_recent_errors`.
