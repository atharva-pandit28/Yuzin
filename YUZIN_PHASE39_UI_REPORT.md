# YUZIN PHASE 39: ANDROID UI & NAVIGATION REPORT

## 1. Screen & Navigation Integration
- **Screen Composable:** `app/src/main/java/com/example/ui/screens/studio/StudioModelAdaptationScreen.kt`
- **Coordinator & Models:** `app/src/main/java/com/example/domain/adaptation/ModelAdaptationModels.kt`, `ModelAdaptationCoordinator.kt`
- **ViewModel Wiring:** `app/src/main/java/com/example/ui/viewmodel/YuzinViewModel.kt`
- **Studio Hub Entry:** `app/src/main/java/com/example/ui/screens/settings/AdvancedStudioScreen.kt` (`studio_entry_model_adaptation`)
- **Navigation Route:** `YuzinDestination.MODEL_ADAPTATION` in `app/src/main/java/com/example/ui/navigation/YuzinNavigationShell.kt`

## 2. All 9 Interactive Sections (`ma_section_tabs`)
1. `Overview` — Pipeline readiness, 7 Yuzin specialization profiles, Unified vs Modular LoRA summary, Gemini chat lock indicator.
2. `Dataset Prep` — Dataset split preparation (`TRAIN`/`VALIDATION`/`EXCLUDED`), contradiction count, held-out leakage block indicator.
3. `Models` — 7 curated open-weight models with commercial license flags, VRAM requirements, known limitations, unverified markers, and selection buttons.
4. `Strategy` — Strategy advisor (`QLORA`/`LORA`/`FULL_FINE_TUNING`/`PREFERENCE_OPTIMIZATION`/`RAG_INSTEAD_OF_FINE_TUNING`) with RAG-only and Verified Preference Pair toggles.
5. `Hardware & Cost` — Measured vs estimated compute separation, mobile phone `INSUFFICIENT_RESOURCES` badge, and itemized USD estimates.
6. `Experiments` — 12-state experiment lifecycle cards, budget gate, explicit Approve Execution, Run Dry-Run Validation, Evaluate, Register Candidate, and Cancel buttons.
7. `Evaluation` — 17-dimension held-out baseline-vs-candidate scorecard, regression indicators, EN/HI/Hinglish splits, and uncertainty notices.
8. `Candidates` — 8-state candidate artifacts, lineage, SHA-256 checksum verification toggle/action, commercial clearance indicator.
9. `Approval` — Human-gated promotion, production deploy advisory, and explicit rollback control.

## 3. Architectural & Accessibility Invariants Preserved
- **5-Tab `StudioSection` Untouched:** Advanced Studio root retains its 5 tabs; Model Adaptation lives as a dedicated Studio sub-destination reachable from `studio_entry_model_adaptation`.
- **Touch Targets & Tags:** Interactive buttons, tabs, and switches use `48.dp` minimum touch targets and deterministic `Modifier.testTag("ma_*")` identifiers.
- **Room Database Version:** Preserved `AppDatabase` at `version = 16`.
