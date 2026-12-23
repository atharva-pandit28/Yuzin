# Yuzin Phase 49.1 — Android Tests & APK Verification Report

## Android Robolectric SDK 36 Regression Suite (27 Suites)
- **Command:** `./gradlew :app:testDebugUnitTest --tests ... --console=plain` (single unified invocation)
- **Result:** **`382 / 382 passed`** (`FAIL=0, ERR=0, SKIP=0`) — **BUILD SUCCESSFUL in 2m 10s**

| Test Suite | Tests | Fail | Err | Skip | Time |
|---|---:|---:|---:|---:|---:|
| `YuzinActionTest` | 12 | 0 | 0 | 0 | 0.859s |
| `YuzinConversationIntelligenceTest` | 7 | 0 | 0 | 0 | 1.179s |
| `YuzinFirebaseAiDiagnosticsTest` | 11 | 0 | 0 | 0 | 0.635s |
| `YuzinMemoryTest` | 6 | 0 | 0 | 0 | 0.329s |
| `YuzinPhase22CoreReliabilityTest` | 84 | 0 | 0 | 0 | 24.463s |
| `YuzinPhase32KnowledgeEngineTest` | 7 | 0 | 0 | 0 | 2.94s |
| `YuzinPhase33MemoryEngineTest` | 9 | 0 | 0 | 0 | 6.081s |
| `YuzinPhase34ConversationIntelTest` | 9 | 0 | 0 | 0 | 1.375s |
| `YuzinPhase35AgentOrchestrationTest` | 9 | 0 | 0 | 0 | 1.517s |
| `YuzinPhase36ModelOrchestrationTest` | 7 | 0 | 0 | 0 | 1.642s |
| `YuzinPhase37ResearchIntelligenceTest` | 10 | 0 | 0 | 0 | 1.878s |
| `YuzinPhase38TeacherCouncilTest` | 6 | 0 | 0 | 0 | 1.048s |
| `YuzinPhase39ModelAdaptationTest` | 4 | 0 | 0 | 0 | 1.025s |
| `YuzinPhase40VoiceRemindersReliabilityTest` | 9 | 0 | 0 | 0 | 2.159s |
| `YuzinPhase41VoiceIntelligenceTest` | 12 | 0 | 0 | 0 | 1.532s |
| `YuzinPhase42PersonalAssistantTest` | 13 | 0 | 0 | 0 | 0.785s |
| `YuzinPhase43KnowledgeIntelTest` | 10 | 0 | 0 | 0 | 0.541s |
| `YuzinPhase44SpecializedIntelTest` | 9 | 0 | 0 | 0 | 0.321s |
| `YuzinPhase45ReasoningCodingTest` | 10 | 0 | 0 | 0 | 0.336s |
| `YuzinPhase46PersonalizationTest` | 6 | 0 | 0 | 0 | 0.184s |
| `YuzinPhase47FullSystemIntegrationTest` | 22 | 0 | 0 | 0 | 0.817s |
| `YuzinPhase47_5RecoveryTest` | 14 | 0 | 0 | 0 | 0.511s |
| `YuzinPhase48SecurityReliabilityTest` | 16 | 0 | 0 | 0 | 0.691s |
| `YuzinPhase49LaunchEvaluationTest` | 2 | 0 | 0 | 0 | 0.148s |
| `YuzinPhase49_1AppCheckDiagnosticsTest` | 7 | 0 | 0 | 0 | 8.703s |
| `YuzinSecurityAndReliabilityTest` | 6 | 0 | 0 | 0 | 0.222s |
| `YuzinUniversalKnowledgeTest` | 65 | 0 | 0 | 0 | 0.573s |
| **TOTAL** | **382** | **0** | **0** | **0** | — |

## Fresh Debug APK Build & 3-Way Synchronization
- **Build Artifact Size:** **`35,635,792` bytes**
- **Exact 3-Way SHA-256:** `5425ad0fc85e925b5824e1d11e6eb39310b1e876afb5db8b2b52bdc3da905e2d`
  - `app/build/outputs/apk/debug/app-debug.apk`
  - `app/build/outputs/apk/debug/yuzin-debug.apk`
  - `./yuzin-debug.apk`
- **Badging (`aapt2`):** `package: com.aistudio.yuzin.kmzrt`, `versionCode=1`, `versionName=1.0`, `minSdkVersion=24`, `targetSdkVersion=36`, `compileSdkVersion=36`.
- **Signature (`apksigner`):** V2 verified (`CN=Android Debug, O=Android, C=US`), SHA-1 `61820c687f6072e60e6287fb2db80bf7fd2d38bb` (matches `app/google-services.json`), SHA-256 `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`.
- **Sound Assets:** 5 WAV files verified (`res/raw/hello.wav`, `res/raw/yuzin_alarm_classic.wav`, `res/raw/yuzin_alarm_tune.wav`, `res/raw/yuzin_reminder_chime.wav`, `res/raw/yuzin_reminder_soft.wav`).
- **DEX Count / Secret Scan:** 20 DEX files, `0` real secrets.
