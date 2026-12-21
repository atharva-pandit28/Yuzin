# Yuzin Phase 46 — Architecture

## Reused Subsystems (No Duplication)
- **Phase 33 Memory:** Reuses `MemoryItem`, `MemoryLayer`, and `MemoryPrivacyFilter` directly (`duplicateMemoryStoreCreated = false`).
- **Phase 34 Emotional & Conversation Intel:** Reuses `EmotionAnalysisResult`, `EmotionAssessmentState`, and `EmotionCategory`.
- **Phase 42 Personal Assistant:** Reuses `PersonalAssistantCoordinator`, `RichTaskItem`, `PersonalGoal`, and `ScheduleConflict`.
- **Phase 43 Knowledge & Sanitizer:** Reuses `RetrievedContentSanitizer` and `UnifiedKnowledgeCoordinator`.
- **Phase 44/45 Capability Registry:** Extends `SpecializedCapabilityRegistry` additively (`12` -> `21` -> `27`).

## Android Files
- `app/src/main/java/com/example/domain/personalization/PersonalizationModels.kt`
- `app/src/main/java/com/example/domain/personalization/PreferenceLearningEngine.kt`
- `app/src/main/java/com/example/domain/personalization/ProactiveGovernanceEngine.kt`
- `app/src/main/java/com/example/domain/personalization/PersonalizedRecallAndFeedback.kt`
- `app/src/main/java/com/example/domain/personalization/PersonalizationIntelligenceCoordinator.kt`
- `app/src/main/java/com/example/ui/screens/studio/PersonalizationPhase46Card.kt`
- Wired in `YuzinViewModel.kt`, `AdvancedStudioScreen.kt`, and `SpecializedCapabilityRegistry.kt`.

## Python Backend Files
- `backend/app/personalization/__init__.py`
- `backend/app/personalization/models.py`
- `backend/app/personalization/preferences.py`
- `backend/app/personalization/proactive.py`
- `backend/app/personalization/recall_feedback.py`
- `backend/app/personalization/engine.py`
- `backend/tests/test_personalization.py`
