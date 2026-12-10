# YUZIN PHASE 28.8 — ADVANCED STUDIO CONSOLIDATION AUDIT

**Date:** 2026-12-06  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Scope:** Pre-implementation architectural & UX audit of Advanced Studio (`AdvancedStudioScreen`, Knowledge Studio, `TrainingLabScreen`, `DiagnosticsScreen`, `BehaviourTrainingSection`, `YuzinNavigationShell`, and underlying managers).

---

## 1. Current Architecture & Duplicated / Oversized Surface Inventory

1. **`AdvancedStudioScreen.kt` (447 lines)**
   - Currently presents 2 entry cards (`settings_ai_diagnostics_entry` and `settings_training_lab_entry`) plus `AiBudgetAndTelemetrySection`.
   - Knowledge Studio has no dedicated top-level entry or route; users must open `TrainingLabScreen` and hunt through 11 horizontal tabs to locate `Knowledge Library`, `RAG Intelligence`, and `Ingest & Feeds`.
   - No unified section switcher across Overview, Knowledge Studio, Training Lab, and Diagnostics.
   - No live activity feed aggregating recent ingestion jobs, training experiments, governance audit events, and diagnostic probes.
   - No informational readiness section for upcoming **Knowledge Engine**, **Emotional Intelligence**, and **Memory Intelligence** phases.

2. **`TrainingLabScreen.kt` (650 lines) + Sub-Sections**
   - Uses legacy `LocalYuzinColors` / manual `Surface` styling alongside newer `YuzinTheme` tokens.
   - 11 horizontal tabs (`Overview`, `Knowledge Library`, `RAG Intelligence`, `Behaviour`, `Ingest & Feeds`, `Datasets`, `Models`, `Training Jobs`, `Cloud Infra`, `Evaluations`, `Governance & Logs`), mixing **RAG/Document Knowledge** concerns into **Model Fine-Tuning / Training** concerns.
   - **Legacy compatibility requirement:** Existing tests (`YuzinPhase25KnowledgeStudioTest`, `YuzinPhase26KnowledgeIntelligenceTest`, `YuzinPhase27BehaviourTrainingTest`, `YuzinPhase24TrainingLabTest`) instantiate `TrainingLabScreen(viewModel, onBack)` directly without a navigation callback and click `training_tab_knowledge`, `training_tab_intelligence`, `training_tab_ingestion`, `training_tab_behaviour`, etc.
   - **Consolidation solution:** Add optional `onNavigateToKnowledgeStudio: (() -> Unit)? = null` and `onSelectStudioSection: ((StudioSection) -> Unit)? = null`. When `onNavigateToKnowledgeStudio != null` (used in `YuzinNavigationShell`), `TrainingLabScreen` renders the focused 8-tab fine-tuning/evaluation/governance workspace (`Overview`, `Datasets`, `Behaviour`, `Evaluations`, `Experiments`, `Models & Config`, `Cloud Infra`, `Governance`); when `null`, all 11 tabs remain available for direct unit test compatibility.

3. **`KnowledgeStudioSections.kt`, `KnowledgeIntelligenceSection.kt`, `KnowledgeStudioDialogs.kt`**
   - Already partially modularized and upgraded to `YuzinSurfaceCard` / `YuzinBoundedDialog` / `YuzinTheme` tokens, referencing `com.example.ui.screens.studio.KnowledgeDocumentCard` and `AdvancedStudioMapper`.
   - Needs dedicated `KnowledgeStudioScreen` (`com.example.ui.screens.studio`) with 5 clear tabs (`Overview`, `Sources & Docs`, `Ingestion & Feeds`, `Indexing & Config`, `Retrieval Testing`), RAG-vs-Training boundary banner, and `KnowledgeDocumentCard` confirmation dialog before secure deletion.

4. **`BehaviourTrainingSection.kt` (185 lines)**
   - Cleanly slimmed coordinator referencing `BehaviourTrainingCards.kt`, `BehaviourTrainingSecondaryCards.kt`, and `BehaviourTrainingDialogs.kt` in `com.example.ui.screens.studio`.

5. **`DiagnosticsScreen.kt` (569 lines)**
   - Still uses `LocalYuzinColors` / manual cards and lacks categorized health grouping or `StudioSectionSwitcherBar`.
   - Must preserve all 8 `diagnostic_check_*` tags, `diagnostics_test_gemini_btn`, `diagnostics_test_voice_btn`, `diagnostics_test_mic_recognition_btn`, `diagnostics_live_probe_card`, `copy_safe_diagnostics_btn`, and PII redaction guarantees (`SafeDiagnosticsCollector`).

6. **Future Multi-Provider Teacher Council & Phase Boundaries**
   - `TrainingLab` governance section should display a transparent, non-simulated **Future Teacher Council Readiness** panel listing `OpenAI Teacher Integration` and `Claude Teacher Integration` explicitly as **Not configured** with governance guardrails (human approval, blind evaluation, cost caps, zero silent weight auto-deployment).
   - Upcoming **Knowledge Engine**, **Emotional Intelligence**, and **Memory Intelligence** milestones must appear strictly as informational readiness cards without implementing those engines in Phase 28.8.

---

## 2. Preserved Backend & Security Invariants

- **Room Database Version:** Locked at `v16` (25 entities, 13 DAOs). Zero schema/migration edits.
- **Firebase & Auth:** Google Sign-In via `CredentialManager`, `AppCheckStatusTracker`, `firestore.rules`, and `CloudSyncEngine` remain untouched.
- **Owner Isolation:** Every Registry, Document, Chunk, Job, Live Feed, Feedback, and Preference remains isolated by `ownerId` (`"local_user"` Guest Read-Only vs signed-in Firebase `uid`).
- **Truthful Unconfigured Statuses:** `EMBEDDING_PROVIDER_NOT_CONFIGURED`, `WORKER_NOT_CONFIGURED`, `TRAINING_PROVIDER_NOT_CONFIGURED`, and `LiveFeedStatus.NOT_CONNECTED` never emit fake success, simulated metrics, or synthetic progress.

---

## 3. Target Phase 28.8 Modular Structure

| File | Package | Responsibility |
|---|---|---|
| `AdvancedStudioModels.kt` | `ui.screens.studio` | Shared Studio sections, truthful health states, recent activity aggregation, 8 diagnostic category mappers, Teacher Council specs, future readiness catalog |
| `AdvancedStudioSharedComponents.kt` | `ui.screens.studio` | `StudioTopAppBar`, `StudioSectionSwitcherBar`, `StudioAdaptiveBody`, `StudioHealthBadge`, `StudioRoleBadge`, `StudioBoundaryBanner` |
| `KnowledgeDocumentCard.kt` | `ui.screens.studio` | Reusable document card with chunk preview, provenance metadata, `YuzinBoundedDialog` delete confirmation |
| `KnowledgeStudioOverviewAndTesting.kt` | `ui.screens.studio` | RAG-vs-Training overview card & Retrieval Testing section |
| `KnowledgeStudioScreen.kt` | `ui.screens.studio` | Dedicated 5-tab Knowledge Studio route |
| `BehaviourTrainingDialogs.kt`, `BehaviourTrainingCards.kt`, `BehaviourTrainingSecondaryCards.kt` | `ui.screens.studio` | Extracted `< 450`-line sub-cards and `YuzinBoundedDialog` editors for `BehaviourTrainingSection` |
| `TrainingLabEvalAndGovernanceSection.kt` | `ui.screens.studio` | Cloud Infra, Evaluations (Evaluation vs Training banner), Cost/Privacy Governance & Teacher Council Readiness |
| `DiagnosticsCategoriesSection.kt` | `ui.screens.studio` | Responsive 1/2-column grid of 8 categorized diagnostic cards |
| `AdvancedStudioScreen.kt` | `ui.screens.settings` | Consolidated Studio Overview (Overview cards, Recent Activity, AI Budget, Upcoming Readiness) |
| `TrainingLabScreen.kt` | `ui.screens` | Consolidated Training Lab (`FOCUSED_TABS` 8-tab + 11-tab legacy compat mode) |
| `DiagnosticsScreen.kt` | `ui.screens` | Modernized Diagnostics screen with `StudioTopAppBar`, `StudioSectionSwitcherBar`, and `DiagnosticsCategoriesSection` |
| `YuzinNavigationShell.kt` | `ui.navigation` | Adds `KNOWLEDGE_STUDIO` route and stack-clean `switchStudioSection` helper |
