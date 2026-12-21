# Yuzin Phase 46 — Android Integration

## ViewModel Wiring
`YuzinViewModel.kt` instantiates `personalizationCoordinator` (reusing `personalAssistantCoordinator`, `unifiedKnowledgeCoordinator`, `researchIntelligenceCoordinator`, `memoryIntelligenceStatus`, and `clockMillisProvider`) and exposes:
- `personalizationDiagnostics`, `personalizationPreferences`, `proactiveGovernancePrefs`, `governedSuggestions`, `trackedGoalsAndCommitments`, `personalizationFeedbackEvents`, `personalizationEvalDev`, `personalizationEvalHeldOut`
- `refreshPersonalization()`, `updateProactiveGovernancePrefs(...)`, `dismissGovernedSuggestion(...)`, `snoozeGovernedSuggestion(...)`, `submitPersonalizationFeedback(...)`, `runPersonalizationEvaluations()`

Normal Gemini Firebase AI Logic chat routing is completely untouched.

## Advanced Studio UI
- New component: `PersonalizationPhase46Card.kt` rendered in `AdvancedStudioScreen.kt` directly below `ReasoningCodingPhase45Card`.
- Reuses `YuzinSurfaceCard`, `YuzinSectionHeader`, `YuzinBadge(label = ...)`, `FilterChip`, `Switch`, `minimumInteractiveComponentSize()`, `Modifier.testTag(...)`, and accessible `contentDescription`s.
- Primary Chat screen remains uncluttered.
- Displays Room v16 reuse, proactive/quiet-hours toggles, suggestion dismissal/snooze/explanation (`Why: ...`), feedback chips, expandable prefs & goals list, empty state guidance, and isolated `DEV`/`HELD_OUT` eval trigger.
