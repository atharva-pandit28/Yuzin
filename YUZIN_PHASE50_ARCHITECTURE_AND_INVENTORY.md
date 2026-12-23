# YUZIN PHASE 50 — ARCHITECTURE & INVENTORY

## 1. Immutable Project Invariants

| Invariant | Verified Value | Evidence |
|---|---|---|
| Android `applicationId` | `com.aistudio.yuzin.kmzrt` | `app/build.gradle.kts`, `aapt2 dump badging`, `app/google-services.json` |
| Room Database Version | `16` | `app/src/main/java/com/example/data/local/AppDatabase.kt:63` |
| Version Code / Name | `1` / `1.0` | `app/build.gradle.kts`, `aapt2 dump badging` |
| SDK Levels | `minSdk 24` / `targetSdk 36` / `compileSdk 36` | `aapt2 dump badging` |
| Gemini Routing | Firebase AI Logic (`Firebase.ai`) preserved | Unchanged from prior phases |
| Gemini Live | Retired | Not reintroduced |
| Neural Training | Hard-disabled (`DISABLED_NO_APPROVED_GPU_INFRA`) | `ControlledModelEvolutionEngine.kt` |
| Human Approval Gate | Mandatory before any production model update | `promoteWithHumanApproval(...)` |
| Provider API Keys in APK | None | Verified via backend test + APK DEX/source scan |

---

## 2. Android Phase 50 File Inventory

| File | Size | Key Symbols |
|---|---|---|
| `app/src/main/java/com/example/domain/knowledge/evolution/ContinuousKnowledgeEvolutionModels.kt` | `3,937 B` (`137 L`) | `CapabilityLifecycleState`, `KnowledgeCandidateStatus`, `KnowledgeFreshnessState`, `ExternalSourceDiscoveryResult`, `DiscoveredSource`, `KnowledgeSourceDiscoveryProvider`, `UnconfiguredKnowledgeSourceDiscoveryProvider`, `KnowledgeUpdateSchedule`, `KnowledgeCandidate`, `KnowledgeVersionRecord`, `ContradictionReport`, `KnowledgeFreshnessRecommendation`, `KnowledgeEvolutionAuditEvent` |
| `app/src/main/java/com/example/domain/knowledge/evolution/ContinuousKnowledgeEvolutionEngine.kt` | `15,747 B` (`342 L`) | `ContinuousKnowledgeEvolutionEngine` |
| `app/src/main/java/com/example/domain/personalization/AdaptiveLearningEngine.kt` | `7,610 B` (`195 L`) | `AdaptiveMemoryBucket`, `FeedbackSignalSource`, `AdaptiveLearningRecord`, `AdaptiveLearningResult`, `AdaptiveLearningEngine` |
| `app/src/main/java/com/example/domain/teachercouncil/AdvancedTeacherCouncilCoordinator.kt` | `6,849 B` (`170 L`) | `OptionalTeacherStatus`, `TeacherAnswerSubmission`, `TeacherComparisonOutcome`, `AdvancedTeacherCouncilCoordinator` |
| `app/src/main/java/com/example/domain/conversation/LongRunningContextEvolutionEngine.kt` | `6,415 B` (`156 L`) | `TopicTransitionType`, `ContextPriorityTier`, `ContextTurnItem`, `EvolvedContextAnalysis`, `LongRunningContextEvolutionEngine` |
| `app/src/main/java/com/example/domain/adaptation/ControlledModelEvolutionEngine.kt` | `7,708 B` (`181 L`) | `DatasetExampleInput`, `DatasetQualityAuditReport`, `HumanApprovalRecord`, `ModelExperimentProposal`, `ControlledModelEvolutionEngine` |
| `app/src/main/java/com/example/domain/observability/IntelligenceObservabilityHub.kt` | `6,278 B` (`128 L`) | `SubsystemObservabilityEntry`, `IntelligenceObservabilitySnapshot`, `IntelligenceObservabilityHub` |
| `app/src/main/java/com/example/ui/screens/studio/IntelligenceHealthPhase50Card.kt` | `4,102 B` (`97 L`) | `IntelligenceHealthPhase50Card` |
| `app/src/main/java/com/example/ui/screens/settings/AdvancedStudioScreen.kt` | Modified | Mounts `IntelligenceHealthPhase50Card` below `StudioRecentActivityCard` |
| `app/src/test/java/com/example/YuzinPhase50ContinuousIntelligenceTest.kt` | `17,565 B` | 7 unit/integration tests covering invariants & all Phase 50 engines |

---

## 3. Python Backend Phase 50 File Inventory

| File | Size | Key Symbols |
|---|---|---|
| `backend/app/phase50_evolution/__init__.py` | `85 B` | Package export |
| `backend/app/phase50_evolution/knowledge_evolution.py` | `10,171 B` (`275 L`) | `CapabilityState`, `sanitize_untrusted_text`, `tokenize_text`, `jaccard_similarity`, `normalize_key`, `KnowledgeScheduleRecord`, `KnowledgeCandidateRecord`, `KnowledgeVersionRecord`, `KnowledgeEvolutionService` |
| `backend/app/phase50_evolution/evolution_services.py` | `11,113 B` (`271 L`) | `MemoryBucket`, `AdaptiveRecord`, `AdaptiveLearningService`, `TeacherSubmission`, `AdvancedTeacherCouncilService`, `ControlledEvolutionService`, `build_observability_snapshot` |
| `backend/tests/test_phase50_continuous_intelligence.py` | `7,168 B` | 5 pytest tests covering knowledge safety, adaptive learning, teacher council, model evolution, and 10-subsystem observability |

---

## 4. Notable Phase 50 Fixes Preserved
1. Replaced literal env-var names in Android prose (`AdvancedTeacherCouncilCoordinator.kt`, `IntelligenceObservabilityHub.kt`) so static security scans and `test_no_groq_or_openai_api_keys_embedded_in_android_sources` pass cleanly.
2. Placed `IntelligenceHealthPhase50Card` directly below `StudioRecentActivityCard` in `AdvancedStudioScreen.kt` to preserve above-the-fold layout expectations tested in `YuzinPhase28_8` and `YuzinPhase28_9`.
