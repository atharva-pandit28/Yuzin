# Yuzin 2.0 — Phase 28 Implementation Roadmap

**Project:** Yuzin Android  
**Package:** `com.aistudio.yuzin.kmzrt`  
**Phase:** 28.1 Blueprint (Awaiting Approval Before Starting Phase 28.2)  
**Baseline Test Inventory:** 36 test classes / 686 distinct unit + Robolectric UI tests

---

## 1. Roadmap Strategy & Non-Negotiable Constraints

1. **Incremental Frontend Modernization:** Each subphase (`28.2` through `28.9`) lands cleanly, compiles, and passes targeted Robolectric regression suites before moving to the next subphase.
2. **Backend Preservation Lock:**
   - Do **not** alter Room entity schemas (`AppDatabase` stays version 16 with existing migrations `1 -> 16`).
   - Do **not** alter `firestore.rules`, `AppCheckUtil.kt`, `SafeDiagnosticsCollector` privacy redaction rules, Firebase Auth (`CredentialManager`), `ConversationEngine`, `SpeechRecognitionService`, `TextToSpeechService`, `WakePhraseService`, or `TrainingLabManager` / `KnowledgeStudioManager` / `BehaviourTrainingManager` business logic.
   - Any UI-only additions to `YuzinRepository` / `YuzinViewModel` (e.g., session rename `updateSessionTitle`, in-memory session search filter, DataStore pinned session IDs, `@Immutable` UI projection wrappers) must be purely additive and backwards-compatible.
3. **`testTag` Continuity Rule:** All `142` existing UI assertions across `11` test classes (`YuzinPhase22CoreReliabilityTest`, `YuzinHotfix22DiagnosticsNavigationTest`, `YuzinPhase24TrainingLabTest`, `YuzinPhase27BehaviourTrainingTest`, `YuzinPhase15PolishIntegrationTest`, `YuzinPhase25KnowledgeStudioTest`, `YuzinPhase26KnowledgeIntelligenceTest`, `YuzinPhase27_1VoiceAuditTest`, `YuzinPhase27_2UnifiedVoiceConversationTest`, `YuzinPhase13AccountSyncTest`, `YuzinPhase16AcceptanceAndDiagnosticsTest`) must remain green—preserving existing `testTag` strings on equivalent controls and adding new tests only for newly introduced 2.0 UI flows.

---

## 2. Subphase Execution Plan (28.1 – 28.9)

### Phase 28.1 — UI/UX Audit & Redesign Blueprint *(Current — Complete)*
- **Scope:** Full codebase inspection, screen inventory, frontend/backend dependency map, design system tokens, component/architecture blueprint, and phased roadmap.
- **Deliverables:** `YUZIN_PHASE28_UI_UX_AUDIT.md`, `YUZIN_PHASE28_DESIGN_SYSTEM.md`, `YUZIN_PHASE28_IMPLEMENTATION_ROADMAP.md`.
- **Gate:** User review and explicit approval before starting Phase 28.2.

---

### Phase 28.2 — Design System & Theme Foundation
- **Scope:**
  - Install `Plus Jakarta Sans`, `Inter`, and `JetBrains Mono` `.ttf` weights locally into `app/src/main/res/font/` using `font-util` (per `android-typography` skill; never downloadable fonts).
  - Update `ui/theme/Color.kt`, `ui/theme/Theme.kt`, `ui/theme/Type.kt`, and create `ui/theme/Shape.kt`, `ui/theme/Spacing.kt`, and `ui/theme/Motion.kt`.
  - Introduce scoped `YuzinSemanticColors` (`LocalYuzinSemanticColors`) with full light/dark polarity (`success`, `warning`, `info`, `orb*`).
  - Create shared core UI primitives in `ui/components/`: `YuzinSurfaceCard`, `YuzinPrimaryButton`, `YuzinTonalButton`, `YuzinStatusBanner`, `YuzinSectionHeader`, `YuzinBoundedDialog` (enforcing `DialogProperties(usePlatformDefaultWidth = false)` + `verticalScroll` + static field labels to prevent M3 measure crashes), `YuzinMetricTile`, and `YuzinBadge`.
  - Begin auditing & removing legacy `YuzinVoid` / `Color(0xFF001F29)` hardcoded usages from shared components (`YuzinOrb.kt`, `StateIndicatorBadge.kt`).
- **Backend Touchpoints:** None.
- **Acceptance Criteria:**
  - Light and Dark `MaterialTheme.colorScheme` + custom typography + shapes compile cleanly.
  - Existing theme tests (`theme_btn_SYSTEM`, `theme_btn_DARK`, `theme_btn_LIGHT`) pass.
  - `compile_applet` passes; baseline UI test batch (`YuzinPhase15PolishIntegrationTest`, `YuzinPhase22CoreReliabilityTest`) green.

---

### Phase 28.3 — Main Chat & Message Interface Redesign
- **Scope:**
  - Modularize `ChatScreen.kt` (`2,299` lines) into focused `<500`-line files under `ui/screens/chat/`:
    - `ChatScreen.kt` (scaffold, priority single-banner coordinator, empty state vs transcript)
    - `ChatTopBar.kt` (clean 56dp single-row bar: Drawer menu, `Yuzin` + mode pill, `+ New Chat`, Voice Mode toggle)
    - `ChatMessageList.kt` + `ChatMessageBubble.kt` (editorial assistant layout, collapsible Grounded Sources & Approved Knowledge cards, subtle local-fallback indicator + Retry, Jump-to-Latest FAB)
    - `MarkdownMessageRenderer.kt` (stateless Compose parser for bold/italic/lists/headings/inline code + copyable fenced code blocks)
    - `ChatComposerBar.kt` (floating pill composer, `+` Attachment & Quick Action BottomSheet linking reminders/timers/tasks/notes/gear/web-search, inline mic capture, stop speaking/thinking controls, recognized transcript preview)
    - `ChatContextualCards.kt` (`DueCallReminderCard`, `PendingContactResolutionCard`, `PendingFollowUpSuggestionCard`, `ConversationFeedbackDialog`)
  - Add lightweight `@Immutable data class ChatUiProjection` helper so `ChatScreen` recomposes cleanly.
- **Backend Touchpoints:** Read-only projection over `YuzinViewModel`; zero backend logic changes.
- **Critical Compatibility Guardrails:**
  - Preserve `testTag`s: `app_title_text`, `new_chat_button`, `voice_mode_toggle_pill`, `voice_mic_button`, `chat_text_input`, `chat_send_button`, `chat_transcript_list`, `message_bubble_<id>`, `thinking_bubble`, `streaming_assistant_text`, `retry_message_btn`, `replay_speech_<id>`, `feedback_pos_<id>`, `feedback_neg_<id>`, `feedback_submit_btn`, `voice_capture_banner`, `cancel_voice_button`, `stop_speaking_button`, `stop_generation_btn`, `recognized_transcript_preview`, `edit_recognized_transcript_btn`, `voice_output_toggle_btn`, `replay_last_response_btn`, `jump_to_latest_btn`, `due_call_prompt_card`, `pending_contact_resolution_card`, `pending_followup_suggestion_card`, `gear_pill_<KEY>`.
- **Acceptance Criteria:**
  - All files under `ui/screens/chat/` are `< 500` lines each.
  - Markdown code blocks render with copy button; streaming bubble updates smoothly without jitter.
  - `YuzinPhase22CoreReliabilityTest`, `YuzinPhase27_2UnifiedVoiceConversationTest`, `YuzinPhase27BehaviourTrainingTest` Test 11, and `YuzinPhase10AndContactTest` pass 100%.

---

### Phase 28.4 — Voice Experience Redesign
- **Scope:**
  - Upgrade `YuzinOrb.kt` into `YuzinOrb` 2.0 (respecting ripple/accessibility, `LocalYuzinSemanticColors`, smooth `audioLevel` harmonic response, reduced-motion mode, and paused animation when invisible).
  - Build `VoiceSessionOverlay.kt` (`ui/screens/voice/`): dedicated serene full-focus overlay/sheet for Voice Conversation Mode (`SpeechRecognitionService` + `ConversationEngine` + `TextToSpeechService`), displaying truthful pipeline stage (`Initializing microphone…`, `Listening…`, `Processing speech…`, `Thinking…`, `Speaking via <route>`), live interim transcript, last reply snippet, `Stop Speaking / Interrupt`, `Cancel`, `Retry Mic`, and `Switch to Text`.
  - Refine inline quick dictation bar inside `ChatComposerBar` so casual voice-to-text typing does not require leaving the chat scroll position.
  - Re-audit `VoiceLanguageScreen` vs overlay consistency so toggles (`voiceConversationEnabled`, `spokenResponseEnabled`, `inspectTranscriptBeforeSend`) stay synchronized.
- **Backend Touchpoints:** None (`SpeechRecognitionService`, `TextToSpeechService`, `VoiceConversationController`, `WakePhraseManager` stay untouched).
- **Critical Compatibility Guardrails:** Explicitly zero "Gemini Live" copy or claims. All `RECORD_AUDIO` permission & `ACTION_APPLICATION_DETAILS_SETTINGS` flows remain intact.
- **Acceptance Criteria:**
  - `YuzinPhase27_1VoiceAuditTest`, `YuzinPhase27_2UnifiedVoiceConversationTest`, `YuzinSpeechTest`, `YuzinVoicePipelineTest`, `YuzinWakeAndVoiceTest`, `YuzinPhase11QuickActivationTest` pass 100%.

---

### Phase 28.5 — Navigation Architecture & Conversation History Redesign
- **Scope:**
  - Uncomment `implementation(libs.androidx.navigation.compose)` and `implementation(libs.androidx.datastore.preferences)` in `app/build.gradle.kts` (and add `kotlinx-serialization` if `@Serializable` routes require it; verify Kotlin `2.2.10` compatibility via `dependency-advisor` / `libs.versions.toml` before adding any plugin). *Alternative zero-plugin option: Navigation Compose 2.8.9 typed routes work cleanly if `kotlin-serialization` plugin is already compatible or via clean `NavHost` route objects + typed route helpers.*
  - Replace `ScreenTab` + `Crossfade` in `MainActivity.kt` with `YuzinNavHost` (`ModalNavigationDrawer` on Compact, persistent `NavigationRail` / panel on Medium/Expanded `>= 720.dp`), preserving hardware Back stack behavior and all launch/notification/quick-tile intent deep links.
  - Redesign `HistoryDrawerSheet.kt` + `HistoryScreen.kt` (`ui/screens/history/`):
    - Search bar filtering session titles and message content
    - Grouped chronological sections (`Pinned`, `Today`, `Yesterday`, `Previous 7 Days`, `Older`)
    - Inline overflow menu: **Rename**, **Pin/Unpin**, **Delete** (with `ConfirmDeleteDialog`)
    - Preview snippet & active session indicator
  - Add purely additive `renameSession(sessionId, newTitle)` to `ConversationDao` / `YuzinRepository` / `YuzinViewModel` and `DataStore` pinned-session IDs (no Room DB schema version change!).
- **Backend Touchpoints:** Additive `UPDATE conversation_sessions SET title = ...` DAO query + `DataStore` pinned ID set; Room v16 schema untouched.
- **Critical Compatibility Guardrails:** Preserve `history_start_new_chat`, `history_button`, `nav_chat_tab`, `nav_tools_tab`, `nav_memories_tab`, `nav_voice_tab`, `nav_personality_tab` (or update intentionally with test verification where drawer replaces tabs cleanly). Verify `BackHandler` / NavController backstack across deep links (`Diagnostics`, `Actions`, `Talk to Yuzin`).
- **Acceptance Criteria:**
  - Creating, searching, renaming, pinning, switching, and deleting conversations work in Guest and Signed-In modes without breaking sync.
  - `YuzinAppLaunchTest`, `YuzinHotfix22DiagnosticsNavigationTest`, `YuzinPhase15PolishIntegrationTest`, `YuzinPhase13AccountSyncTest` pass 100%.

---

### Phase 28.6 — Settings, Onboarding, Account & Everyday Tools Redesign
- **Scope:**
  - Modularize `ActionsScreen.kt` (`2,263` lines) into `ui/screens/tools/` (`ToolsHubScreen.kt`, `AgendaTab.kt` combining Timers + Reminders, `TasksTab.kt`, `NotesTab.kt`, `DeviceToolsTab.kt`, isolating 1s timer ticker inside `ActiveTimerCard`).
  - Redesign `MemoriesScreen.kt` with approachable category labels, cleaner card headers, and `YuzinBoundedDialog` for `AddEditMemoryDialog`.
  - Consolidate Settings into `ui/screens/settings/`:
    - `SettingsHubScreen.kt` (single clean entry point from Drawer/Profile -> categorized rows, **removing the duplicate inline `SafeDiagnosticsPanel` and raw token numbers**)
    - `AppearancePersonalityScreen.kt` (Theme + Gears + Presets + all Personality sliders including `Formality` & `Curiosity` cleanly collapsible)
    - `VoiceActivationSettingsScreen.kt` (Language cadence, voice picker, speed, quick activation, wake phrase, honest battery disclosure)
    - `NotificationsProactiveScreen.kt` (Check-ins, Daily Summary, Quiet Hours, Spoken Reminders extracted out of `ActionsScreen`'s `Companion` tab)
    - `MemoryPrivacyScreen.kt` (Local memory switch, Export JSON/Memories, Clear data/account deletion)
    - `AccountSyncScreen.kt` (Refreshed `SignInScreen` + `AccountAndSyncSection` unified cleanly)
  - Streamline `OnboardingScreen.kt` from 9 steps to a crisp 4-step flow (`1. Welcome & Name / Google Sign-In`, `2. Language & Voice Preview`, `3. Companion Style Preset`, `4. Memory & Interests Opt-In`) with `Skip` preserved and all existing `UserProfile` defaults preserved.
- **Backend Touchpoints:** Read/write existing `UserProfile`, `YuzinRepository`, `AuthManager`, `CloudSyncEngine`, `ProactiveManager`, `ActionExecutor` methods untouched.
- **Acceptance Criteria:**
  - Every `UserProfile` preference, proactive schedule, timer, reminder, note, task, contact link, and account/sync/deletion dialog works identically.
  - `YuzinActionTest`, `YuzinProactiveTest`, `YuzinPhase12ProactiveCompanionTest`, `YuzinPhase10AndContactTest`, `YuzinPhase13AccountSyncTest`, `YuzinPersonalityTest`, `YuzinMemoryTest` pass 100%.

---

### Phase 28.7 — Advanced Tools, Knowledge Library & Diagnostics UI Redesign
- **Scope:**
  - Build `AdvancedHubScreen.kt` (`ui/screens/studio/`) accessible via `Settings -> Advanced & Developer Tools`:
    1. **Diagnostics & Connectivity (`DiagnosticsScreen.kt`):** Clean 8-check visual matrix, live Gemini probe card, mic/TTS probes, structured telemetry rows, redacted copy button.
    2. **AI Engine & Token Budget (`AiEngineSettingsScreen.kt`):** Model tier info (`gemini-3.8-flash`, `gemini-3.5-flash-lite`, `gemini-4-argon` Blaze toggle), Economy/Balanced/High selector, Web Research Grounding (`AUTO`/`ALWAYS`/`OFF`), Cloud Neural TTS vs Device System TTS.
    3. **Knowledge Library & RAG (`KnowledgeStudioScreen.kt`):** Separated cleanly from Model Training! Top-level 3 tabs (`Documents`, `Ingestion & Live Feeds`, `RAG Intelligence & Evals`).
    4. **AI Training Lab (`TrainingLabScreen.kt`):** Reorganized from 11 horizontal tabs into 5 clean grouped views (`Overview`, `Datasets & Behaviour`, `Models & Jobs`, `Evaluations`, `Infra & Governance`), eliminating 2-tier nested chip strips and wrapping all dialogs in `YuzinBoundedDialog`.
- **Backend Touchpoints:** Zero changes to `TrainingLabManager`, `KnowledgeStudioManager`, `BehaviourTrainingManager`, `SafeDiagnosticsCollector`, or `ModelConfigRegistry`.
- **Acceptance Criteria:**
  - `YuzinFirebaseAiDiagnosticsTest`, `YuzinHotfix22DiagnosticsNavigationTest`, `YuzinPhase16AcceptanceAndDiagnosticsTest`, `YuzinPhase24TrainingLabTest`, `YuzinPhase25KnowledgeStudioTest`, `YuzinPhase26KnowledgeIntelligenceTest`, `YuzinPhase27BehaviourTrainingTest` pass 100%.

---

### Phase 28.8 — Animations, Accessibility, Edge-Cases & Polish
- **Scope:**
  - Verify TalkBack semantics across every screen (`semantics(mergeDescendants = true)`, live-region announcements for voice listening/speaking/errors, explicit `stateDescription` on toggles/gears/orb).
  - Verify Dynamic Type (`fontScale = 1.5f` and `2.0f`) on compact (`320dp`/`360dp`) screens and tablet (`840dp+`) split layouts via `BoxWithConstraints`.
  - Verify IME / `WindowInsets` edge-to-edge behavior across gesture navigation, 3-button navigation, notches, and foldables.
  - Tune animations (`spring()`, `AnimatedVisibility`, reduced-motion check) and profile LazyColumn scrolling / low-memory guards (bounded image/vector work, `remember` keys, `@Immutable` state classes).
  - Polish offline/network-failure banners, empty states, and `AppLauncherHelper` action cards.
- **Acceptance Criteria:**
  - Zero clipped labels or overlapping touch targets (`< 48.dp`) at `1.5x`–`2.0x` font scale.
  - Zero `AlertDialog` measure/OOM regressions under Robolectric or multi-orientation tests.
  - All Phase 28 accessibility/polish Robolectric checks pass.

---

### Phase 28.9 — Full Frontend Regression, Build & Release Acceptance
- **Scope:**
  - Execute complete controlled regression campaign across all 36+ unit & Robolectric test classes (`--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`), inspecting fresh JUnit XMLs.
  - Verify `compile_applet`, `lint_applet` (if needed), `:app:assembleDebug` -> `yuzin-debug.apk` signature/checksums, and confirm `AppDatabase` v16, `firestore.rules`, `AppCheckUtil`, and `SafeDiagnostics` remain intact.
  - Prepare Yuzin 2.0 manual hardware verification checklist & final Phase 28 completion report.
- **Acceptance Criteria:**
  - **100%** of unit + Robolectric suites pass with 0 failures/errors/skipped tests.
  - Fresh APK compiles and verifies cleanly.

---

## 3. Risks, Compatibility Requirements & Mitigations

| Risk / Requirement | Impact | Concrete Mitigation |
|---|---|---|
| **142 Existing `testTag` Assertions Break During Redesign** | High | Maintain an explicit `testTag` registry mapping every existing tag (`voice_mic_button`, `chat_send_button`, `diagnostics_test_gemini_btn`, `training_tab_*`, etc.) to its Yuzin 2.0 composable. Update legacy nav tests (e.g., if bottom bar is replaced on mobile) only deliberately in Phase 28.5 with full suite runs. |
| **Material 3 `OutlinedTextField` Floating Label Inside `AlertDialog` OOM** | High | Ban raw `AlertDialog` + floating-label `OutlinedTextField` across the app; enforce `YuzinBoundedDialog` / `ModalBottomSheet` in Phase 28.2+. |
| **`YuzinViewModel` (`4.6k` LOC) Recomposition Storms** | Medium | Keep ViewModel business logic intact to avoid backend bugs, while introducing narrow screen-scoped `@Immutable` state slices using `.distinctUntilChanged()` + `collectAsStateWithLifecycle()`. |
| **Navigation Compose Migration Breaking Deep Links & Shortcuts** | Medium | Verify `ACTION_TALK_TO_YUZIN`, `ACTION_OPEN_CHAT`, `ACTION_OPEN_BRIEFING`, `ACTION_OPEN_FOLLOWUP_CHAT`, `EXTRA_DUE_REMINDER_ID`, `navigateToChatEvents`, and `navigateToActionsEvents` in `YuzinAppLaunchTest` & `YuzinPhase11QuickActivationTest`. |
| **Gradle Dependency Bloat / Kotlin 2.2 Compatibility** | Low–Medium | Only uncomment existing `libs.versions.toml` entries (`androidx-navigation-compose`, `androidx-datastore-preferences`); avoid adding unvetted third-party Compose Markdown libraries by using a clean, zero-dependency, unit-tested Markdown `AnnotatedString` renderer. |
| **Room Schema / Sync Regression** | Critical | Keep `AppDatabase` at `version = 16` with zero entity column additions; keep all Firestore rules & `CloudSyncEngine` transports untouched. |

---

## 4. Testing Strategy for Phase 28.2 – 28.9

1. **Zero-Regression Smoke Gate per Subphase:** Run the directly impacted Robolectric test classes immediately after each subphase (`--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`), inspecting fresh JUnit XMLs.
2. **New Unit & Robolectric Tests Added Incrementally:**
   - **28.2:** Theme light/dark token contrast + semantic color resolution test.
   - **28.3:** `MarkdownMessageRenderer` unit test (code blocks, lists, bold, malformed edge cases) + Chat composer/bubble UI tests.
   - **28.4:** `VoiceSessionOverlay` state-transition & truthful label tests (verifying no "Gemini Live" claim).
   - **28.5:** `HistoryScreen` / Drawer search, rename, pin, delete confirmation + Navigation Compose deep-link backstack tests.
   - **28.6–28.7:** Settings Hub navigation -> Diagnostics / Knowledge Library / Training Lab + bounded dialog input tests.
   - **28.8:** Large font (`1.5f`), compact (`360dp`) vs expanded (`840dp`) adaptive rail/drawer, and accessibility semantics tests.
3. **Final Campaign (28.9):** Full 8-batch controlled regression run across all existing 36 classes + new Phase 28 tests, followed by fresh `:app:assembleDebug` verification.
