# Yuzin Phase 45 — Android Integration

## ViewModel Wiring
`YuzinViewModel.kt` instantiates `advancedReasoningEngine` (reusing `unifiedKnowledgeCoordinator`, `researchIntelligenceCoordinator`, `memoryIntelligenceStatus`, and `clockMillisProvider`) and exposes:
- `reasoningCodingDiagnostics: StateFlow<ReasoningCodingDiagnosticsSnapshot>`
- `lastReasoningResult: StateFlow<ReasoningPlanResult?>`
- `reasoningEvalDev: StateFlow<ReasoningEvalReport?>`
- `reasoningEvalHeldOut: StateFlow<ReasoningEvalReport?>`
- `refreshReasoningCoding()`
- `runReasoningCodingEvaluationsAsync()` / `suspend fun runReasoningCodingEvaluations()`
- `suspend fun analyzeReasoningAndCoding(...)`

Normal Gemini Firebase AI Logic chat routing is completely untouched.

## Advanced Studio UI
- New component: `ReasoningCodingPhase45Card.kt` placed inside `AdvancedStudioScreen.kt` directly below `SpecializedIntelligencePhase44Card`.
- Reuses `YuzinSurfaceCard`, `YuzinSectionHeader`, `YuzinBadge(label = ...)`, `minimumInteractiveComponentSize()`, `Modifier.testTag(...)`, and accessible `contentDescription`s.
- Primary Chat screen remains uncluttered.
- Displays Reasoning, Coding, Static Scan, Math Verify, Sandbox (`Not Configured`), Validation, run/finding/abort metrics, isolated `DEV`/`HELD_OUT` eval trigger, and expandable 9-capability Phase 45 list.
