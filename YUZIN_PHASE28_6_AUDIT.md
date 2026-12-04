# YUZIN PHASE 28.6 — SETTINGS HUB, PERSONALITY, MEMORIES & ACCOUNT/ONBOARDING AUDIT

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`, source namespace `com.example`)  
**Phase:** 28.6 — Settings Hub, Personality, Memories, Privacy & Data, Account/Sync & Onboarding Polish  
**Audit Date:** 2026-12-04  
**Baseline:** Phase 28.5 Complete (Voice Mode Overlay & YuzinOrb 2.0)

---

## 1. Executive Summary

Yuzin's core backend persistence (Room v16, 25 entities, 13 DAOs), Firebase Auth + Google Credential Manager, Firestore owner-isolated sync, Firebase AI Logic + App Check, ConversationEngine, PersonalityProfile, layered Memory system, Voice/TTS/Speech pipeline, and Notifications/Proactive engine are mature and production-tested.

However, the **user-facing Settings, Privacy, Account, Memories, Personality, Voice, and Onboarding surfaces** predate Phase 28.2–28.5 and show architectural fragmentation:

1. **Overloaded `PrivacyScreen` ("Settings & Privacy"):** Everyday `settings_button`, `rail_settings_btn`, `drawer_settings_btn`, and `quick_tool_settings` all route into `PrivacyScreen.kt`, which mixes:
   - Top-level developer entries (`settings_ai_diagnostics_entry`, `settings_training_lab_entry`) directly on the main settings screen.
   - Account & Multi-Device Sync (`AccountAndSyncSection`).
   - Theme switcher (`theme_btn_SYSTEM`, `theme_btn_DARK`, `theme_btn_LIGHT`).
   - Privacy & local data actions (`export_data_btn`, `clear_followups_btn`, `purge_data_btn`).
   - Developer AI token telemetry & budget controls (`AiBudgetAndTelemetrySection` / `ai_budget_card`, `gemini-4-argon` tier toggle).
   - Full `SafeDiagnosticsPanel` (8 technical readiness checks, live probe, redacted diagnostics copy).
2. **Missing Unified Settings Hub:** No categorized, searchable everyday Settings landing screen exists; users cannot easily browse Appearance, Notifications, Account, Voice & Language, Personality, Memories, Privacy & Data, Advanced Studio, or About Yuzin from one calm home.
3. **Notification Controls Buried Inside `ActionsScreen`:** Users have no Settings-level Notifications screen wrapping `proactiveEnabled`, `globalNotificationsPaused`, `reminderNotificationsEnabled`, `spokenRemindersEnabled`, `followUpNotificationsEnabled`, `briefingNotificationsEnabled`, `checkInsEnabled`, `dailySummaryEnabled`, and `quietHoursEnabled`.
4. **Memories Safety & Clarity Gaps (`MemoriesScreen.kt`):**
   - Individual memory deletion (`onDelete = { viewModel.deleteMemory(memory.id) }`) currently deletes immediately **without confirmation**.
   - Missing visible **Account Owner badge** (Guest vs signed-in email) and explanation distinguishing **Saved Memories** from **Conversation History**.
   - Heavy legacy `LocalYuzinColors` usage rather than Phase 28.2 `YuzinTheme` tokens.
5. **Personality Clarification & Integration Gaps (`PersonalityScreen.kt`):**
   - Does not display an active personality summary header or clarify that changes apply strictly to **future turns** (never rewriting existing history).
   - Does not surface preferred language / voice response links cleanly alongside tone/pacing/code-switching/research.
   - Needs Phase 28.2 token & `>= 48.dp` touch target polish.
6. **Onboarding Gaps (`OnboardingScreen.kt`):**
   - Starts directly with `"What should I call you?"` without a clear Welcome + concise Yuzin introduction or **Theme selection** (`System`, `Dark`, `Light`).
   - Uses legacy `LocalYuzinColors` tokens and small Progress/Card spacing instead of `YuzinTheme` semantic tokens and `YuzinBrandLogo` / `YuzinOrb`.
   - Must keep `RECORD_AUDIO` strictly unrequested at launch (preserving `autoListenOnOpen = false` and never auto-launching Android permission dialogs on onboarding start).
7. **Missing `About Yuzin` Surface:** No concise version + architecture transparency view showing `BuildConfig.VERSION_NAME`, `YuzinBrandLogo`, and honest on-device vs Firebase AI Logic / optional Cloud Sync boundaries.

---

## 2. Current Implementation Inventory

| Area | Current File(s) | Reusable ViewModel / Domain Contracts | Key Issues Identified |
|---|---|---|---|
| **Navigation Shell** | `ui/navigation/YuzinNavigationShell.kt` (`YuzinDestination`), `ui/navigation/YuzinNavigationDrawer.kt`, `ChatTopBar.kt`, `ChatQuickToolsSheet.kt` | `navController`, `BackHandler`, `YuzinAdaptiveNavigationRail`, `YuzinNavigationDrawerContent` | All Settings triggers go to `PRIVACY` ("Settings & Privacy"); missing `SETTINGS`, `ADVANCED_STUDIO`, `NOTIFICATIONS`, `ABOUT` routes. |
| **Settings & Privacy** | `ui/screens/PrivacyScreen.kt` (681 lines) | `setThemeMode`, `clearAllFollowUps`, `clearAllData`, `setAiBudgetPolicy`, `resetAiUsageStats`, `refreshSafeDiagnostics`, `testLiveGeminiConnectivity`, `buildSafeDiagnosticsReport` | Mixes everyday privacy, appearance, account, AI budget/telemetry, diagnostics, and Training Lab into one cluttered screen. Needs clean split: **Settings Hub** -> **Privacy & Data** + **Advanced Studio** + **Appearance** + **About**. |
| **Personality** | `ui/screens/PersonalityScreen.kt` (420 lines) | `setConversationGear`, `applyPreset`, `updatePersonalitySlider`, `setConversationTone`, `setAdaptivePacing`, `setCodeSwitchingStyle`, `setResearchMode`, `selectLanguage`, `toggleAutoSpeakResponse` | Legacy colors; lacks active summary banner, future-turns clarity, and quick Voice & Language link; some FilterChips below `48.dp` interactive height. |
| **Memories** | `ui/screens/MemoriesScreen.kt` (737 lines) | `memories`, `userProfile.memoryEnabled`, `updateProfile`, `addMemory`, `updateMemory`, `confirmMemory`, `deleteMemory`, `clearAllMemories`, `MemoryPrivacyFilter` | Individual memory delete has **no confirmation dialog**; lacks explicit owner scope badge (`ownerId` / Guest vs email) and Saved Memories vs Conversation History explainer; `AlertDialog` with `OutlinedTextField` should use `YuzinBoundedDialog` pattern. |
| **Voice & Language** | `ui/screens/VoiceLanguageScreen.kt` (924 lines) | `setVoiceConversationEnabled`, `toggleAutoSpeakResponse`, `setSpokenRemindersEnabled`, `selectLanguage`, `selectVoicePresentation`, `selectSpecificVoice`, `clearSpecificVoice`, `setSpeakingSpeed`, `setTtsEngineMode`, `setAutoListenOnOpen`, `setNotificationShortcutEnabled`, `setWakeWordEnabled`, `setBackgroundListeningEnabled`, `setAiNickname`, `setWakeWordPhrase`, `setInspectTranscriptBeforeSend`, `testVoice`, `stopAllListeningImmediately` | Oversized single file (924 lines) mixing legacy `LocalYuzinColors`; should adopt Phase 28.2 tokens & `>= 48.dp` targets while preserving every voice/language tag used by tests. |
| **Account & Sync** | `ui/screens/SignInScreen.kt` (481 lines), `ui/screens/AccountDialogs.kt` (995 lines) | `authState`, `syncSummary`, `connectedDevices`, `syncConflicts`, `accountStatusMessage`, `accountDeletionState`, `signInWithGoogle`, `syncCloudNow`, `triggerManualGuestMigrationReview`, `resolveSyncConflict`, `removeConnectedDevice`, `exportAccountDataJson`, `signOut`, `deleteAccountAndData` | Functional Google Credential Manager + Firebase Auth + deletion/migration dialogs already strong; needs visual alignment with `YuzinTheme` tokens, `>= 48.dp` targets, clear Guest vs Signed-In explanations, and Settings Hub integration (`Your Account`). |
| **Onboarding** | `ui/screens/OnboardingScreen.kt` (609 lines) | `userProfile`, `buttonTestStatuses`, `authState`, `setThemeMode`, `applyPreset`, `selectVoicePresentation`, `testVoice`, `updateProfile`, `addMemory`, `completeOnboarding`, `signInWithGoogle` | Missing dedicated Welcome explanation & Theme selection (`System`/`Dark`/`Light`), legacy colors; must preserve `totalSteps = 9` progression contract (with Step 7 disagreement choice & `"Meet Yuzin"` finish) and never auto-request `RECORD_AUDIO`. |
| **Diagnostics & Training** | `ui/screens/DiagnosticsScreen.kt` (569 lines), `ui/screens/TrainingLabScreen.kt` (650 lines) | `SafeDiagnosticsPanel`, `trainingLabState`, `KnowledgeStudioTab` inside Training Lab | Already solid dedicated screens; need to be entered cleanly via **Advanced Studio** (`Settings -> Advanced Studio -> Diagnostics / Training Lab`) as well as Chat diagnostic indicator shortcut. |
| **Notifications** | `ActionsScreen.kt` (proactive controls), `YuzinViewModel.kt` | `setProactiveEnabled`, `setGlobalNotificationsPaused`, `setCheckInsEnabled`, `setCheckInFrequency`, `setDailySummaryEnabled`, `setDailySummaryPreferences`, `setQuietHours`, `setGranularNotificationControls`, `setSpokenRemindersEnabled` | Needs a clean dedicated `NotificationsSettingsScreen` reachable from the Settings Hub without breaking `ActionsScreen`. |

---

## 3. Existing Persistence & Backend Contracts (Untouched / Reused)

- **Room v16 (`AppDatabase.kt`, 25 entities, 13 DAOs):** Preserved untouched. No schema changes, no new entities, no migrations needed.
- **DataStore (`ConversationPreferencesStore.kt`) & `UserProfile` Entity:**
  - `themeMode`: `"SYSTEM"`, `"DARK"`, `"LIGHT"` via `viewModel.setThemeMode(mode)` -> observed in `MainActivity.kt` cleanly.
  - `memoryEnabled`: Boolean via `userProfile.memoryEnabled` (add convenience `viewModel.setMemoryEnabled(Boolean)` delegating to `updateProfile(...)` if desired, without changing schema).
  - All notification, voice, language, personality, wake word, and AI budget settings already persist via `YuzinRepository` + `AppDatabase` + Firestore cloud sync when signed in.
- **Firebase Auth + Credential Manager + App Check + Firestore Rules:** Preserved untouched. `AccountDeletionState` reauthentication flow and `firestore.rules` owner-only isolation remain unchanged.
- **Play Policy & Microphone Safety:**
  - `autoListenOnOpen` defaults to `false`.
  - Onboarding never calls `SpeechService.startListening` or `RequestPermission(RECORD_AUDIO)` automatically. Voice preview on Onboarding Step 4 uses local TTS (`viewModel.testVoice()`).

---

## 4. Phase 28.2–28.5 Design & Accessibility Audit

- **Theme System (`ui/theme/`):**
  - `Theme.kt` exposes `YuzinTheme.colors`, `YuzinTheme.typography`, `YuzinTheme.spacing`, `YuzinTheme.motion`, plus `MaterialTheme.colorScheme` and `YuzinComponentShapes`.
  - Shared primitives in `ui/components/YuzinDesignPrimitives.kt`: `YuzinSurfaceCard`, `YuzinPrimaryButton`, `YuzinTonalButton`, `YuzinOutlinedButton`, `YuzinDestructiveButton`, `YuzinStatusBanner`, `YuzinSectionHeader`, `YuzinMetricTile`, `YuzinBadge`, `YuzinBoundedDialog`.
  - `YuzinBrandLogo.kt` provides crisp app branding alongside `YuzinOrb`.
- **Responsive Window Classes (`YuzinWindowSize`):**
  - `COMPACT` (`< 600.dp`), `MEDIUM` (`600..839.dp`), `EXPANDED` (`>= 840.dp`).
  - Settings Hub & sub-screens should use `YuzinTheme.spacing.readingMaxWidth(windowSize)` / `widthIn(max = 840.dp)` centered layouts (or List-Detail on `EXPANDED` Settings Hub!) so tablets/foldables do not stretch edge-to-edge.
- **Accessibility & Typography:**
  - Every interactive row, chip, switch row, icon button, and button must maintain `>= 48.dp` height / `minimumInteractiveComponentSize()`.
  - `fontScale` 1.5x–2.0x must never clip labels or overflow buttons (`maxLines` avoided on wrapping labels or paired with ellipsis/lineHeight).

---

## 5. Test Coupling & Compatibility Impact Analysis

Inspecting all 41 existing test files revealed **6 pre-28.6 test suites** whose navigation or direct-mount assertions assume the old monolithic `PrivacyScreen` ("Settings & Privacy"):

| Test File | Impacted Test(s) | Old Assumption | Phase 28.6 Resolution |
|---|---|---|---|
| `YuzinHotfix22DiagnosticsNavigationTest.kt` | Tests `01`, `02` | Mounts `PrivacyScreen` directly expecting `settings_ai_diagnostics_entry`; taps `settings_button` expecting immediate `settings_ai_diagnostics_entry` and back-to-`"Settings & Privacy"`. | Isolate Diagnostics inside `AdvancedStudioScreen`. Update Test `01` to verify `AdvancedStudioScreen` exposes `settings_ai_diagnostics_entry`; update Test `02` to traverse `settings_button` -> Settings Hub -> `Advanced Studio` -> `Diagnostics` -> Back (`Advanced Studio`) -> Back (`Settings`). Keep `03`–`07` (Chat status pill, 8 checks, PII redaction, failure guidance, genuine probe) 100% intact. |
| `YuzinPhase28_3NavigationAndHistoryTest.kt` | Test `12` | Navigates `settings_button` -> `settings_ai_diagnostics_entry` -> Back -> `"Settings & Privacy"`. | Update Test `12` step 2 to traverse `settings_button` -> Settings Hub (`"Settings"`) -> `settings_item_advanced_studio` -> `settings_ai_diagnostics_entry` -> Back -> `"Advanced Studio"` -> Back -> `"Settings"` -> Back -> Chat. |
| `YuzinPhase28_3_1RemediationTest.kt` | Tests `02`, `04` | Taps `settings_button` / `rail_settings_btn` and asserts `"Settings & Privacy"` title across resize & config restoration. | Update expected top-level Settings title from `"Settings & Privacy"` to `"Settings"` (destination `YuzinDestination.SETTINGS`), preserving all resize/state-restoration assertions. |
| `YuzinPhase24TrainingLabTest.kt` | Test `08` | Mounts `PrivacyScreen` directly and clicks `settings_training_lab_entry`. | Update Test `08` to mount `AdvancedStudioScreen` (where `settings_training_lab_entry` now cleanly lives), preserving the Training Lab navigation verification. |
| `YuzinPhase22CoreReliabilityTest.kt` | Tests `75`, `76`, `78` | Mounts `PrivacyScreen` directly expecting 8 `diagnostic_check_*`, `diagnostics_test_gemini_btn`, `diagnostics_test_voice_btn`, and `open_dedicated_signin_btn`. | Move `75`/`76` to mount `DiagnosticsScreen` (which hosts `SafeDiagnosticsPanel` without Account/Settings clutter) and move `78` to mount `AccountAndSyncSection` / `Settings` Account entry (or `PrivacyScreen` if still hosting or `SettingsAccount`), verifying `open_dedicated_signin_btn` callback identically. Keep `30`–`35`, `55`–`56`, `77` 100% intact. |
| `YuzinPhase16AcceptanceAndDiagnosticsTest.kt` | `privacy screen renders safe diagnostics card...` | Mounts `PrivacyScreen` directly expecting `safe_diagnostics_card` & `copy_safe_diagnostics_btn`. | Update that test to mount `DiagnosticsScreen` (where `SafeDiagnosticsPanel` lives), preserving redacted clipboard export checks identically. |

Preserved untouched contracts verified in:
- `YuzinPhase15PolishIntegrationTest.kt`:
  - `OnboardingScreen`: keeps `repeat(6)` `"Next"` -> `onboarding_back_button` -> `"Next"` -> Step 7 `"Mostly listen and support, debate only when I ask"` -> `"Next"` x2 -> `"Meet Yuzin"`, `onboarding_user_name_input`, `onboarding_ai_nickname_input`, `onboarding_google_signin_btn`, `skip_onboarding_button`, `preview_voice_btn`.
  - `MemoriesScreen`: keeps `"What Yuzin Remembers"`, `"add_memory_button"`, `"clear_memories_button"`, `"memory_search_input"`.
  - `PersonalityScreen`: keeps `"gear_card_*"`, `"preset_*"`, `"slider_sarcasm"`, `"slider_dark_humor"`, `"tone_chip_*"`, `"pacing_chip_*"`, `"code_switch_chip_*"`, `"research_mode_*"`.
  - `VoiceLanguageScreen`: keeps `"lang_chip_*"`, `"tts_engine_mode_*"`, spoken reminders switch, natural voice picker, wake controls.
- `YuzinPhase13AccountSyncTest.kt` & `YuzinPhase22CoreReliabilityTest.kt` (`30`–`35`):
  - `SignInScreenContent` tags (`signin_screen`, `signin_google_button`, `signin_continue_guest_button`, `signin_status_banner`, `signin_error_text`, `signin_account_name`, `signin_account_email`, `signin_sync_now_button`, `signin_signout_button`, `signin_return_chat_button`).
  - `AccountAndSyncSection` tags (`account_google_signin_btn`, `open_dedicated_signin_btn`, `sync_now_btn`, `review_guest_migration_btn`, etc.).

---

## 6. Modular Architecture Plan for Phase 28.6

1. **Navigation (`YuzinNavigationShell.kt`, `YuzinNavigationDrawer.kt`, `ChatTopBar.kt`, `ChatQuickToolsSheet.kt`):**
   - Add `YuzinDestination.SETTINGS` (`settings`), `YuzinDestination.APPEARANCE` (`appearance`), `YuzinDestination.NOTIFICATIONS` (`notifications`), `YuzinDestination.ADVANCED_STUDIO` (`advanced_studio`), `YuzinDestination.ABOUT` (`about`).
   - Route `settings_button`, `rail_settings_btn`, `drawer_settings_btn`, `quick_tool_settings` to `YuzinDestination.SETTINGS`.
2. **New `ui/screens/settings/` Package (< 500 lines/file):**
   - `SettingsScreen.kt`: Unified, searchable Settings Hub with 9 categories (`Your Account`, `Appearance`, `Voice & Language`, `Personality`, `Memories`, `Privacy & Data`, `Notifications`, `Advanced Studio`, `About Yuzin`), live truthful subtitles, responsive `EXPANDED` two-pane preview/detail OR centered reading rail, and zero developer/diagnostic clutter.
   - `AppearanceSettingsScreen.kt`: Dedicated clean Theme Mode (`System Auto`, `Dark Mode`, `Light Mode`) + live preview card showing calm canvas tokens + immediate persistence.
   - `NotificationsSettingsScreen.kt`: Clean user-friendly toggles wired directly to `UserProfile` proactive/reminder/briefing/check-in/summary/quiet-hours preferences.
   - `AdvancedStudioScreen.kt`: Clean isolation container housing `AI Connectivity & Diagnostics` (`settings_ai_diagnostics_entry`), `AI Training Lab & Knowledge Studio` (`settings_training_lab_entry`), and `AI Usage & Budget Controls` (`AiBudgetAndTelemetrySection` / `ai_budget_card`).
   - `AboutYuzinScreen.kt`: Displays `YuzinBrandLogo`, real `BuildConfig.VERSION_NAME` & `BuildConfig.VERSION_CODE`, truthful local vs Firebase AI Logic & optional Cloud Sync explanation, and links to Privacy & Data / Advanced Studio.
   - `SettingsAccountScreen.kt` (or clean `Your Account` route reusing `AccountAndSyncSection` + `SignOutConfirmDialog` + `AccountDeletionDialog` + `SyncConflictsDialog` so `Your Account` works directly from Settings Hub without leaving stale `PrivacyScreen` cluttered!).
3. **Polished Existing Screens:**
   - `PrivacyScreen.kt` -> Focused **Privacy & Data** screen (`"Privacy & Data"`): Microphone permission guidance (revoking Android mic permission), honest separation of local device history/memories vs cloud sync vs saved memory deletion vs account sign-out vs account deletion, `export_data_btn`, `clear_followups_btn`, `purge_data_btn` (with confirmation), plus quick link to `Your Account` and `Memories`. Zero AI telemetry, zero diagnostics panel, zero Training Lab entry on this everyday screen.
   - `PersonalityScreen.kt`: Phase 28.2 tokens, `>= 48.dp` targets, active summary header, future-turns-only explanation, and quick Voice & Language link.
   - `MemoriesScreen.kt`: Phase 28.2 tokens, `>= 48.dp` targets, active account owner indicator (`Guest (on this device)` vs signed-in email), Saved Memories vs Conversation History explainer card, pause/resume switch, confirmation dialog for **individual memory delete** AND **Clear All**, and `YuzinBoundedDialog` for Add/Edit.
   - `VoiceLanguageScreen.kt`: Phase 28.2 token alignment & `>= 48.dp` touch target polish while preserving all voice/language/wake features and tags.
   - `SignInScreen.kt` & `AccountDialogs.kt`: Phase 28.2 token alignment, `>= 48.dp` touch targets, crisp confirmation flows and Google Sign-In state feedback.
   - `OnboardingScreen.kt`: Welcome + short Yuzin explanation + inline Theme picker (`System`, `Dark`, `Light`) on Step 1 alongside Name & optional Google Sign-In, preserving Steps 2–9 progression, Skip button, Voice Preview (TTS only, no auto mic permission), and `YuzinTheme` semantic styling.
