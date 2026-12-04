# YUZIN PHASE 28.3.1 — TEST VERIFICATION REPORT

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`)  
**Execution Command Pattern:** `gradle :app:testDebugUnitTest --tests ... --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`  
**Total Suites Discovered & Executed:** **39 / 39** (38 pre-existing + `YuzinPhase28_3_1RemediationTest`)  
**Total Tests:** **712** | **Passed:** **712** | **Failed:** **0** | **Errors:** **0** | **Skipped:** **0**

---

## 1. Summary of Remediation Tests Added

Added `app/src/test/java/com/example/YuzinPhase28_3_1RemediationTest.kt` (5 Robolectric/Compose UI & ViewModel tests):
1. **`01 expanded history button toggles and reopens persistent sidebar without pushing duplicate HistoryScreen`**: Verifies session selection keeps `PermanentNavigationDrawer` open, tapping `history_button` toggles/collapses the persistent sidebar to `NavigationRail` without pushing `"Conversation History"`, and tapping `history_button` again reopens the persistent sidebar while preserving active session `s_exp_b`.
2. **`02 breakpoint transitions Compact Medium Expanded preserve route session scroll and avoid unexpected modal popups`**: Scrolls a 24-message chat to index 0, resizes `411.dp -> 700.dp -> 1000.dp -> 700.dp -> 411.dp`, verifies `movableContentOf` preserves scroll position (marker #1 visible), active session, and avoids modal popup when shrinking; navigates to `PRIVACY` and repeats `411 -> 700 -> 1000 -> 411` verifying route preservation.
3. **`03 transient modal drawer does not overwrite durable expanded preference and survives repeated Compact Medium resizes`**: Collapses persistent sidebar (`expanded_drawer_visible = false`), opens modal drawer in Compact, resizes `Compact <-> Medium` repeatedly while drawer stays open, closes modal, verifies DataStore `expanded_drawer_visible` remained `false`, and confirms `Expanded` respects the collapsed preference.
4. **`04 configuration change state restoration preserves active destination session and collapsed expanded sidebar`**: Uses `StateRestorationTester.emulateSavedInstanceStateRestore()` in Expanded mode with collapsed sidebar and `PRIVACY` active, verifying `Settings & Privacy`, `adaptive_navigation_rail`, collapsed sidebar state, and `currentSessionId` restore intact.
5. **`05 history search and pins are strictly owner scoped and operate cleanly offline in Room`**: Forces offline mode (`setNetworkOnlineForTest(false)`), verifies `"local_user"` and `"uid_account_b"` isolation in `historyUiState`, `searchSessions`, cross-owner rename rejection, owner-isolated DataStore pins, offline full-message Room search, and rapid clear search cancellation.

---

## 2. Execution Observations & Recovery Note

- In an initial `YuzinPhase28_3_1RemediationTest` draft, Test 05 was adjusted (pure test code fix only: collecting `vm.historyUiState` for `SharingStarted.WhileSubscribed(5000)` and calling `vm.repository` instead of a second test-local `YuzinRepository` instance) and re-executed cleanly (5/5 passed).
- In the 5-class batch containing `YuzinPhase14HardeningTest` .. `YuzinPhase18EvaluationSuiteTest`, a `jstack` trace showed `YuzinPhase14HardeningTest` (`call safety blocks dialer without contact verification`) parked in Robolectric main-thread worker teardown under 5-suite batch contention (hitting the 6-minute command deadline). Terminating that worker cleanly and executing `YuzinPhase14HardeningTest` standalone (8/8 passed in 10.968s) followed by 3-class batches (`15..17`, `18..20`, `21..23`, `24..26`, `27..27_2`) completed all remaining suites with `GRADLE_EXIT=0` and zero test changes.

---

## 3. Complete Suite-by-Suite JUnit XML Results (All 39 Classes)

All results below come directly from `app/build/test-results/testDebugUnitTest/TEST-com.example.<Class>.xml` timestamps and counters captured immediately after each sequential batch (strictly after all production source edits):

| # | Test Suite Class | Tests | Passed | Failed | Errors | Skipped | Duration (s) | XML Timestamp (UTC) |
|---|---|---|---|---|---|---|---|---|
| 1 | `ExampleRobolectricTest` | 1 | 1 | 0 | 0 | 0 | 0.049 | `2026-12-02T10:02:42.701Z` |
| 2 | `ExampleUnitTest` | 5 | 5 | 0 | 0 | 0 | 0.264 | `2026-12-02T10:02:42.755Z` |
| 3 | `YuzinActionTest` | 12 | 12 | 0 | 0 | 0 | 0.765 | `2026-12-02T10:02:43.033Z` |
| 4 | `YuzinAppLaunchTest` | 7 | 7 | 0 | 0 | 0 | 10.707 | `2026-12-02T09:59:54.995Z` |
| 5 | `YuzinConversationIntelligenceTest` | 7 | 7 | 0 | 0 | 0 | 1.097 | `2026-12-02T10:04:52.531Z` |
| 6 | `YuzinFirebaseAiDiagnosticsTest` | 11 | 11 | 0 | 0 | 0 | 0.573 | `2026-12-02T10:04:53.673Z` |
| 7 | `YuzinHotfix22DiagnosticsNavigationTest` | 7 | 7 | 0 | 0 | 0 | 8.810 | `2026-12-02T10:00:05.721Z` |
| 8 | `YuzinMemoryTest` | 6 | 6 | 0 | 0 | 0 | 0.340 | `2026-12-02T10:04:54.272Z` |
| 9 | `YuzinPersonalityTest` | 8 | 8 | 0 | 0 | 0 | 0.009 | `2026-12-02T10:02:43.801Z` |
| 10 | `YuzinPhase10AndContactTest` | 17 | 17 | 0 | 0 | 0 | 13.268 | `2026-12-02T10:06:20.039Z` |
| 11 | `YuzinPhase11QuickActivationTest` | 9 | 9 | 0 | 0 | 0 | 2.314 | `2026-12-02T10:06:33.323Z` |
| 12 | `YuzinPhase12ProactiveCompanionTest` | 12 | 12 | 0 | 0 | 0 | 5.016 | `2026-12-02T10:06:35.653Z` |
| 13 | `YuzinPhase13AccountSyncTest` | 8 | 8 | 0 | 0 | 0 | 4.051 | `2026-12-02T10:06:40.697Z` |
| 14 | `YuzinPhase14HardeningTest` | 8 | 8 | 0 | 0 | 0 | 10.968 | `2026-12-02T10:14:46.184Z` |
| 15 | `YuzinPhase15PolishIntegrationTest` | 6 | 6 | 0 | 0 | 0 | 17.149 | `2026-12-02T10:15:32.320Z` |
| 16 | `YuzinPhase16AcceptanceAndDiagnosticsTest` | 6 | 6 | 0 | 0 | 0 | 2.216 | `2026-12-02T10:15:49.482Z` |
| 17 | `YuzinPhase17IntelligenceTest` | 9 | 9 | 0 | 0 | 0 | 1.505 | `2026-12-02T10:15:51.721Z` |
| 18 | `YuzinPhase18EvaluationSuiteTest` | 11 | 11 | 0 | 0 | 0 | 9.373 | `2026-12-02T10:16:25.901Z` |
| 19 | `YuzinPhase19ResearchEngineTest` | 31 | 31 | 0 | 0 | 0 | 1.406 | `2026-12-02T10:16:35.322Z` |
| 20 | `YuzinPhase20KnowledgeEngineTest` | 55 | 55 | 0 | 0 | 0 | 1.985 | `2026-12-02T10:16:36.820Z` |
| 21 | `YuzinPhase21ConversationIntelligenceTest` | 65 | 65 | 0 | 0 | 0 | 13.423 | `2026-12-02T10:17:12.957Z` |
| 22 | `YuzinPhase22CoreReliabilityTest` | 84 | 84 | 0 | 0 | 0 | 19.214 | `2026-12-02T10:17:26.480Z` |
| 23 | `YuzinPhase23UniversalIntelligenceTest` | 105 | 105 | 0 | 0 | 0 | 3.127 | `2026-12-02T10:17:45.797Z` |
| 24 | `YuzinPhase24TrainingLabTest` | 9 | 9 | 0 | 0 | 0 | 15.294 | `2026-12-02T10:18:19.399Z` |
| 25 | `YuzinPhase25KnowledgeStudioTest` | 17 | 17 | 0 | 0 | 0 | 4.777 | `2026-12-02T10:18:34.724Z` |
| 26 | `YuzinPhase26KnowledgeIntelligenceTest` | 16 | 16 | 0 | 0 | 0 | 2.588 | `2026-12-02T10:18:39.540Z` |
| 27 | `YuzinPhase27BehaviourTrainingTest` | 11 | 11 | 0 | 0 | 0 | 15.996 | `2026-12-02T10:19:15.061Z` |
| 28 | `YuzinPhase27_1VoiceAuditTest` | 7 | 7 | 0 | 0 | 0 | 2.287 | `2026-12-02T10:19:31.074Z` |
| 29 | `YuzinPhase27_2UnifiedVoiceConversationTest` | 12 | 12 | 0 | 0 | 0 | 2.521 | `2026-12-02T10:19:33.377Z` |
| 30 | `YuzinPhase28_2DesignSystemTest` | 6 | 6 | 0 | 0 | 0 | 1.108 | `2026-12-02T10:00:14.540Z` |
| 31 | `YuzinPhase28_3NavigationAndHistoryTest` | 15 | 15 | 0 | 0 | 0 | 9.009 | `2026-12-02T10:00:15.669Z` |
| 32 | `YuzinPhase28_3_1RemediationTest` | 5 | 5 | 0 | 0 | 0 | 17.944 | `2026-12-02T10:04:34.578Z` |
| 33 | `YuzinProactiveTest` | 10 | 10 | 0 | 0 | 0 | 0.552 | `2026-12-02T10:04:54.630Z` |
| 34 | `YuzinResearchTest` | 16 | 16 | 0 | 0 | 0 | 11.140 | `2026-12-02T10:05:31.502Z` |
| 35 | `YuzinSecurityAndReliabilityTest` | 6 | 6 | 0 | 0 | 0 | 0.925 | `2026-12-02T10:05:42.657Z` |
| 36 | `YuzinSpeechTest` | 9 | 9 | 0 | 0 | 0 | 0.016 | `2026-12-02T10:05:43.586Z` |
| 37 | `YuzinUniversalKnowledgeTest` | 65 | 65 | 0 | 0 | 0 | 0.887 | `2026-12-02T10:05:43.614Z` |
| 38 | `YuzinVoicePipelineTest` | 10 | 10 | 0 | 0 | 0 | 1.766 | `2026-12-02T10:05:44.523Z` |
| 39 | `YuzinWakeAndVoiceTest` | 8 | 8 | 0 | 0 | 0 | 0.014 | `2026-12-02T10:06:44.752Z` |
| **TOTAL** | **39 Test Suites** | **712** | **712** | **0** | **0** | **0** | **204.267** | — |
