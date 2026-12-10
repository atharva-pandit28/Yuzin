# YUZIN PHASE 28.8 — ARCHITECTURE & NAVIGATION REFERENCE

## 1. Consolidated Workspace Topology

```
ChatScreen
 ├── [Settings Gear] ──▶ SettingsScreen ──▶ AdvancedStudioScreen (Overview)
 │                                              │  ▲  (Back pops straight to Settings)
 │                                              ▼  │
 │                      ┌───────────────────────┴──┴──────────────────────┐
 │                      ▼                       ▼                         ▼
 │            KnowledgeStudioScreen     TrainingLabScreen         DiagnosticsScreen
 │         (studio_nav_knowledge)    (studio_nav_training)    (studio_nav_diagnostics)
 │
 └── [chat_ai_status_pill] ─────────────────────────────────────▶ DiagnosticsScreen
                                            (StudioSectionSwitcherBar can switch to Overview/
                                             Knowledge/Training; Back pops cleanly to Chat)
```

- **NavHost Stack Replacement:** `YuzinNavHost.switchStudioSection` keeps `ADVANCED_STUDIO` cleanly at the base of any Studio visit and swaps sibling `studioSubRoutes` (`KNOWLEDGE_STUDIO`, `TRAINING_LAB`, `DIAGNOSTICS`) with `popUpTo(activeRoute) { inclusive = true }`. Switching across all four tabs never piles duplicate screens onto the back stack.
- **Navigation Rail Sync:** `YuzinAdaptiveNavigationRail` marks `rail_settings_btn` selected across `SETTINGS`, `SETTINGS_ACCOUNT`, `APPEARANCE`, `PRIVACY`, `NOTIFICATIONS`, `ADVANCED_STUDIO`, `KNOWLEDGE_STUDIO`, `TRAINING_LAB`, `DIAGNOSTICS`, and `ABOUT`.

---

## 2. Conceptual & Architectural Boundaries

1. **Knowledge & Hybrid RAG (`KnowledgeStudioScreen`) vs. Model Fine-Tuning (`TrainingLabScreen`):**
   - Knowledge Studio retrieves owner-scoped approved document chunks into `ConversationEngine` system prompts via `SemanticKnowledgeRetriever` (sparse BM25 + RRF scaffold). It never modifies model weights.
   - Training Lab curates structured training datasets, human feedback promotions, SFT/DPO behaviour examples, local RAG evaluations, and cloud worker policies.
2. **Evaluation vs. Training (`TrainingLabEvaluationsSection`):**
   - Running local retrieval probes (`runTrainingLabLocalRetrievalBenchmark`) scores `Precision@3` and P50 latency read-only; it never alters approved datasets or dispatches billable jobs.
3. **Future Teacher Council Readiness (`AdvancedStudioCatalog.teacherCouncilSpecs`):**
   - OpenAI Teacher Integration & Claude Teacher Integration are modeled as read-only governance specifications (`"Not configured"`), with documented rules: explicit human approval, blind baseline scoring, PII redaction, monthly spend caps, and zero silent weight auto-deployment.
4. **Preparation for Upcoming Intelligence Milestones (`AdvancedStudioCatalog.upcomingReadinessItems`):**
   - **Knowledge Engine (Phase 28.9+):** Hooked cleanly into `KnowledgeStudioUiState`, `KnowledgeIntelligenceSnapshot`, and `EmbeddingProviderStatus` abstractions.
   - **Emotional Intelligence (Upcoming):** Architecture note separating future empathy tuning from RAG retrieval and clinical claims.
   - **Memory Intelligence (Upcoming):** Anchored cleanly on Room v16 owner-isolated memory entities.
   - Zero production implementation of these future engines was added in Phase 28.8.

---

## 3. File Inventory & Line Counts

| File | Role | Lines |
|---|---|---:|
| `ui/screens/studio/AdvancedStudioModels.kt` | Section enums, mappers, catalogs, overview & diagnostic category builders | 437 |
| `ui/screens/studio/AdvancedStudioSharedComponents.kt` | `StudioTopAppBar`, `StudioSectionSwitcherBar`, `StudioAdaptiveBody`, badges, banners | 310 |
| `ui/screens/studio/KnowledgeStudioScreen.kt` | Standalone Knowledge Studio host & 5-tab router | 231 |
| `ui/screens/studio/KnowledgeStudioOverviewAndTesting.kt` | Overview summary, guest banner, live retrieval testing card | 290 |
| `ui/screens/studio/KnowledgeDocumentCard.kt` | Document status card & `YuzinBoundedDialog` delete confirmation | 268 |
| `ui/screens/studio/BehaviourTrainingCards.kt` | Behaviour overview, feedback triage, examples curation cards | 427 |
| `ui/screens/studio/BehaviourTrainingSecondaryCards.kt` | Personality/Multilingual alignment, curation, consent & export cards | 372 |
| `ui/screens/studio/BehaviourTrainingDialogs.kt` | Example editor, reject & dataset version dialogs | 185 |
| `ui/screens/studio/TrainingLabEvalAndGovernanceSection.kt` | Infra matrix, local evaluation, governance & Teacher Council readiness | 421 |
| `ui/screens/studio/DiagnosticsCategoriesSection.kt` | Responsive 8-category diagnostic summary grid | 105 |
| `ui/screens/BehaviourTrainingSection.kt` | Thin router wrapper delegating to `studio/BehaviourTraining*.kt` | 184 |
| `ui/screens/KnowledgeStudioSections.kt` | Knowledge Library & Ingestion/Live Feeds sections (M3 tokenized) | 490 |
| `ui/screens/KnowledgeIntelligenceSection.kt` | Embedding status, RAG config, evaluation & connector cards | 562 |
| `ui/screens/KnowledgeStudioDialogs.kt` | Import, JSONL export & live feed registration `YuzinBoundedDialog`s | 517 |
| `ui/screens/TrainingLabSections.kt` | Overview, datasets, models & jobs sections (`onNavigateToKnowledgeStudio` shortcut) | 520 |
| `ui/screens/TrainingLabDialogs.kt` | Dataset, model, job, policy & endpoint configuration dialogs | 465 |
| `ui/screens/TrainingLabScreen.kt` | Training Lab host (`FOCUSED_TABS` 8-tab + 11-tab fallback) | 564 |
| `ui/screens/DiagnosticsScreen.kt` | Diagnostics screen with compact probe row + 8-check matrix + categories | 548 |
| `ui/screens/settings/AdvancedStudioScreen.kt` | Consolidated Studio Overview + AI budget + recent activity + readiness | 664 |
| `ui/navigation/YuzinNavigationShell.kt` | Unified `KNOWLEDGE_STUDIO` route & `switchStudioSection` backstack management | 700 |
