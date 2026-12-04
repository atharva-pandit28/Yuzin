# YUZIN PHASE 28.5 — TEST REPORT

**Package:** `com.aistudio.yuzin.kmzrt`  
**Execution Mode:** Sequential Gradle (`--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`) in controlled batches after the final production/test edit.  

---

## 1. Aggregate Summary

| Metric | Result |
| :--- | :--- |
| Total Test Suites Executed | **41** |
| Total Test Cases Executed | **740** |
| Passed | **740** |
| Failed | **0** |
| Errors | **0** |
| Skipped | **0** |

---

## 2. New Phase 28.5 Suite (`YuzinPhase28_5VoiceOverlayTest`)

13/13 tests passed in `24.228s`:
1. `01 YuzinOrb 2_0 renders all 8 required states with distinct semantics and minimum touch target` — **PASS**
2. `02 audioLevelFlow reactivity isolates parent recompositions and ignores silence or non-listening states` — **PASS**
3. `03 enter and exit VoiceModeOverlay from ChatTopBar pill and QuickToolsSheet and BackHandler` — **PASS**
4. `04 YuzinNavigationShell hosts full-screen VoiceModeOverlay cleanly across Compact Medium Expanded Light and Dark` — **PASS**
5. `05 voice turn lifecycle Listening partial live transcript Stop Listening Processing and single session submit` — **PASS**
6. `06 speaking state and interruption via Stop Speech and orb tap halt TTS cleanly` — **PASS**
7. `07 cancel active voice capture transitions to CANCELLED and ignores stale results` — **PASS**
8. `08 mute voice output toggle disables auto-speak and stops active speech` — **PASS**
9. `09 recoverable recognition error enters ERROR state and Retry restarts listening cleanly` — **PASS**
10. `10 permission denial and permanent denial surface RequestingPermission error and Open Settings CTA` — **PASS**
11. `11 overlay state and active listening session survive configuration resize without duplication` — **PASS**
12. `12 large font scales 1_5x and 2_0x preserve 48dp targets and visibility with reduced motion` — **PASS**
13. `13 closing overlay cancels in-flight mic capture cleanly while preserving session history` — **PASS**

---

## 3. Complete Suite Breakdown (All 41 Suites / 740 Tests)

| Suite | Tests | Failures | Errors | Skipped | Time (s) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.example.ExampleRobolectricTest` | 1 | 0 | 0 | 0 | 11.165 |
| `com.example.ExampleUnitTest` | 5 | 0 | 0 | 0 | 0.451 |
| `com.example.YuzinActionTest` | 12 | 0 | 0 | 0 | 1.683 |
| `com.example.YuzinAppLaunchTest` | 7 | 0 | 0 | 0 | 0.636 |
| `com.example.YuzinConversationIntelligenceTest` | 7 | 0 | 0 | 0 | 0.756 |
| `com.example.YuzinFirebaseAiDiagnosticsTest` | 11 | 0 | 0 | 0 | 10.648 |
| `com.example.YuzinHotfix22DiagnosticsNavigationTest` | 7 | 0 | 0 | 0 | 20.766 |
| `com.example.YuzinMemoryTest` | 6 | 0 | 0 | 0 | 0.347 |
| `com.example.YuzinPersonalityTest` | 8 | 0 | 0 | 0 | 0.005 |
| `com.example.YuzinPhase10AndContactTest` | 17 | 0 | 0 | 0 | 4.721 |
| `com.example.YuzinPhase11QuickActivationTest` | 9 | 0 | 0 | 0 | 1.953 |
| `com.example.YuzinPhase12ProactiveCompanionTest` | 12 | 0 | 0 | 0 | 6.899 |
| `com.example.YuzinPhase13AccountSyncTest` | 8 | 0 | 0 | 0 | 6.342 |
| `com.example.YuzinPhase14HardeningTest` | 8 | 0 | 0 | 0 | 1.653 |
| `com.example.YuzinPhase15PolishIntegrationTest` | 6 | 0 | 0 | 0 | 4.075 |
| `com.example.YuzinPhase16AcceptanceAndDiagnosticsTest` | 6 | 0 | 0 | 0 | 1.770 |
| `com.example.YuzinPhase17IntelligenceTest` | 9 | 0 | 0 | 0 | 1.430 |
| `com.example.YuzinPhase18EvaluationSuiteTest` | 11 | 0 | 0 | 0 | 11.840 |
| `com.example.YuzinPhase19ResearchEngineTest` | 31 | 0 | 0 | 0 | 1.631 |
| `com.example.YuzinPhase20KnowledgeEngineTest` | 55 | 0 | 0 | 0 | 1.833 |
| `com.example.YuzinPhase21ConversationIntelligenceTest` | 65 | 0 | 0 | 0 | 4.585 |
| `com.example.YuzinPhase22CoreReliabilityTest` | 84 | 0 | 0 | 0 | 15.591 |
| `com.example.YuzinPhase23UniversalIntelligenceTest` | 105 | 0 | 0 | 0 | 3.432 |
| `com.example.YuzinPhase24TrainingLabTest` | 9 | 0 | 0 | 0 | 3.113 |
| `com.example.YuzinPhase25KnowledgeStudioTest` | 17 | 0 | 0 | 0 | 4.747 |
| `com.example.YuzinPhase26KnowledgeIntelligenceTest` | 16 | 0 | 0 | 0 | 2.816 |
| `com.example.YuzinPhase27BehaviourTrainingTest` | 11 | 0 | 0 | 0 | 3.076 |
| `com.example.YuzinPhase27_1VoiceAuditTest` | 7 | 0 | 0 | 0 | 18.136 |
| `com.example.YuzinPhase27_2UnifiedVoiceConversationTest` | 12 | 0 | 0 | 0 | 3.321 |
| `com.example.YuzinPhase28_2DesignSystemTest` | 6 | 0 | 0 | 0 | 1.349 |
| `com.example.YuzinPhase28_3NavigationAndHistoryTest` | 15 | 0 | 0 | 0 | 10.208 |
| `com.example.YuzinPhase28_3_1RemediationTest` | 5 | 0 | 0 | 0 | 3.463 |
| `com.example.YuzinPhase28_4ChatRedesignTest` | 15 | 0 | 0 | 0 | 4.966 |
| `com.example.YuzinPhase28_5VoiceOverlayTest` | 13 | 0 | 0 | 0 | 24.228 |
| `com.example.YuzinProactiveTest` | 10 | 0 | 0 | 0 | 0.484 |
| `com.example.YuzinResearchTest` | 16 | 0 | 0 | 0 | 2.559 |
| `com.example.YuzinSecurityAndReliabilityTest` | 6 | 0 | 0 | 0 | 0.604 |
| `com.example.YuzinSpeechTest` | 9 | 0 | 0 | 0 | 0.017 |
| `com.example.YuzinUniversalKnowledgeTest` | 65 | 0 | 0 | 0 | 0.986 |
| `com.example.YuzinVoicePipelineTest` | 10 | 0 | 0 | 0 | 1.075 |
| `com.example.YuzinWakeAndVoiceTest` | 8 | 0 | 0 | 0 | 0.012 |
