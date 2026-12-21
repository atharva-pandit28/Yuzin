# YUZIN Phase 44 — Android Integration

## Modified & Added Files
- **Added Domain Package:** `app/src/main/java/com/example/domain/specialized/`
  - `SpecializedModels.kt`
  - `SpecializedCapabilityRegistry.kt`
  - `DomainClassifierAndPolicy.kt`
  - `DomainReasoningStrategies.kt`
  - `SpecializedQualityController.kt`
  - `SpecializedIntelligenceEngine.kt`
- **Modified `YuzinViewModel.kt`:** Instantiated `specializedIntelligenceEngine`, exposed `StateFlow`s (`specializedDiagnostics`, `lastSpecializedPlan`, `specializedEvalDev`, `specializedEvalHeldOut`), and added thin delegators (`refreshSpecializedIntelligence()`, `runSpecializedEvaluations()`, `planSpecializedTurn(...)`). Normal Gemini Firebase AI Logic chat routing is completely untouched.
- **Added UI Card:** `app/src/main/java/com/example/ui/screens/studio/SpecializedIntelligencePhase44Card.kt`
  - Uses existing M3 primitives (`YuzinSurfaceCard`, `YuzinBadge(label = ...)`, `YuzinSectionHeader`).
  - `minimumInteractiveComponentSize()` on all buttons, meaningful `contentDescription`s, `snake_case` `testTag`s.
  - Displays honest shared-model badge, 7-state registry counts, expandable 12-capability list with limitations/fallbacks, last turn routing/quality summary, and `Run Phase 44 Eval` button showing isolated `DEV` / `HELD-OUT` results.
- **Modified `AdvancedStudioScreen.kt`:** Rendered `SpecializedIntelligencePhase44Card` inside the Overview scroll column (zero duplicate navigation destinations; zero specialist mode switches in primary Chat).
- **Added Tests:** `app/src/test/java/com/example/YuzinPhase44SpecializedIntelTest.kt`.
