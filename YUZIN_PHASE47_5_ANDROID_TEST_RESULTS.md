# YUZIN PHASE 47.5 — ANDROID TEST RESULTS

**Execution Tool:** `./gradlew :app:testDebugUnitTest --console=plain` (Robolectric SDK 36, local JVM)
**Overall Result:** **231 / 231 unique tests PASSED** (`0` failures, `0` errors, `0` skipped) across **12 test suites**.

## Focused Phase 47.5 & Gemini Diagnostics Batch
| Test Suite | Tests | Failures | Errors | Skipped | Status |
| --- | ---: | ---: | ---: | ---: | --- |
| `com.example.YuzinPhase47_5RecoveryTest` | 14 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinFirebaseAiDiagnosticsTest` | 11 | 0 | 0 | 0 | `VERIFIED` |

### Coverage in `YuzinPhase47_5RecoveryTest` (14 tests)
- `testRecommendedThinkingLevelsPreventUnboundedDefaults`
- `testResolveProfileSetsExplicitThinkingAndSufficientCasualTokens`
- `testClassifyExceptionDistinguishesServiceDisabled403FromAppCheck403`
- `testClassifyExceptionCoversAllCoreFailureModes`
- `testTransientRetryableRules`
- `testNormalizeMultilingualConversationHistory`
- `testAllBundledRawAudioAssetsExistAndResolve`
- `testSoundPreferencesPersistAcrossReload`
- `testChannelRoutingMatchesSelectedTonesAndSilentState`
- `testEnsureNotificationChannelsCreatesDistinctSoundChannels`
- `testSilentPreviewReturnsFalseAndStopIsIdempotent`
- `testAlarmVoiceCommandsAndAmbiguityClarification`
- `testActionExecutorBlocksAmbiguousAlarmAndExecutesStopAlarm`
- `testRecurrenceCalculationAdvancesCleanly`

## Regression Batches Executed
| Test Suite | Tests | Failures | Errors | Skipped | Status |
| --- | ---: | ---: | ---: | ---: | --- |
| `com.example.YuzinPhase40VoiceRemindersReliabilityTest` | 9 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinPhase42PersonalAssistantTest` | 13 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinPhase47FullSystemIntegrationTest` | 22 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinActionTest` | 12 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinProactiveTest` | 10 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinPhase28_7ActionsTimerAnnouncementTest` | 26 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinPhase22CoreReliabilityTest` | 84 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinPhase36ModelOrchestrationTest` | 7 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinHotfix22DiagnosticsNavigationTest` | 7 | 0 | 0 | 0 | `VERIFIED` |
| `com.example.YuzinPhase48SecurityReliabilityTest` | 16 | 0 | 0 | 0 | `VERIFIED` |

## Total Executed in Phase 47.5
- **Unique Android Suites:** 12
- **Unique Android Tests:** 231 (`9 + 13 + 22 + 187`)
- **Passed:** 231
- **Failed:** 0
- **Errors:** 0
- **Skipped:** 0

## Test Issues Encountered & Resolved During Recovery
1. First draft of `YuzinPhase47_5RecoveryTest.kt` used outdated names (`confidence`/`rationale`, `history`, `YuzinDatabase`, `ActionExecutor.execute`). Fixed to match production signatures (`TaskClassification`, `conversationHistory`, in-memory `AppDatabase`, `ActionExecutor.executeAction`).
2. First Robolectric run used `@Config(sdk = [34])`, which failed with `LocalDependencyResolver.java:50` because only SDK 36 is cached locally in this container. Updated to `@Config(sdk = [36])` and all 14 tests passed.

## Honest Scope Boundary
- These are **local JVM / Robolectric** tests. They verify logic, classification, persistence, channel setup, resource resolution, and error handling.
- They do **NOT** constitute live Firebase AI Logic inference tests, real Android Doze alarm tests, or physical speaker/vibration tests.
