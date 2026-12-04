# Yuzin 2.0 — Phase 28.1 Complete UI/UX Audit & Redesign Blueprint

**Project:** Yuzin Android  
**Package:** `com.aistudio.yuzin.kmzrt`  
**Phase:** 28.1 (Audit & Blueprint Only — Zero Production Changes)  
**Baseline:** Phase 27 Software Complete (`36/36` test classes, `686/686` tests passing, Room v16, Firebase AI Logic + App Check + Owner-Scoped Firestore Rules)

---

## 1. Executive Summary

Yuzin's backend engine across Phases 1–27 is feature-rich and thoroughly verified: dual-mode Gemini generation + grounded web search + offline fallback (`ConversationEngine`), 5-layer Room memory with privacy blacklisting (`MemoryFormationEngine`), hybrid RAG + Knowledge Studio + Training Lab (`KnowledgeStudioManager`, `TrainingLabManager`, `BehaviourTrainingManager`), Google Credential Manager auth + conflict-aware Firestore sync (`CloudSyncEngine`), reminders/follow-ups/contacts/timers/app actions (`ProactiveManager`, `ActionExecutor`), and guarded Android voice capture + chunked TTS (`SpeechRecognitionService`, `TextToSpeechService`, `WakePhraseService`).

However, the **frontend architecture evolved screen-by-screen** across 27 phases rather than from a unified design system. The result is:
- **Chrome Overload on the Primary Chat Screen:** A multi-row header (5 top-bar icons, 4 horizontally scrollable status pills, 4 gear pills), a permanent hero `YuzinOrb` + `StateIndicatorBadge`, always-visible quick prompt chips, and up to 4 stacked notice/prompt banners leave less than half the viewport for actual conversation on compact phones.
- **Fragmented Navigation:** A 10-destination `ScreenTab` enum uses `Crossfade` over a 5-tab `NavigationBar` (`Chat`, `Tools`, `Memories`, `Voice`, `Personality`), while `History`, `Sign In`, `Settings/Privacy`, `Diagnostics`, and `Training Lab` sit outside primary tabs in ad-hoc icon buttons or buried inside `PrivacyScreen`.
- **Unfinished Design System:** `Type.kt` defines only `bodyLarge`; `Shapes.kt` does not exist; `Color.kt` exposes global legacy dark-only aliases (`YuzinSuccess`, `YuzinWarning`, `YuzinVoid`) directly used across **18 UI files** (`118+` hardcoded/legacy color references), breaking semantic Material 3 theming.
- **Oversized Monolithic State & Screens:** `YuzinViewModel.kt` (`4,679` lines) exposes ~30 independent `StateFlow`s directly to screens; `ChatScreen.kt` (`2,299` lines) and `ActionsScreen.kt` (`2,263` lines) mix screen layout, cards, and complex dialogs into single files.
- **Missing Everyday Conversation Essentials:** `HistoryScreen.kt` (`166` lines) lacks search, rename, pin/favorite, and session grouping; `ChatScreen` lacks rich Markdown/code-block formatting and attachment/prompt-action sheet ergonomics; `PrivacyScreen` conflates everyday user settings with developer AI budget telemetry and Training Lab entry points.

**Redesign Direction (Yuzin 2.0):**  
Transform the frontend into **one calm, modern, ChatGPT-inspired unified assistant** with clean edge-to-edge typography, roomy breathing space, distraction-free reading, a dedicated conversational voice experience (truthfully backed by `SpeechRecognitionService` + `TextToSpeechService`, without claiming Gemini Live), an accessible drawer/sheet for Conversation History, a consolidated Settings hub, and a cleanly separated **Advanced & Developer Studio** for Training Lab, Knowledge Library, Diagnostics, and Token Budgets—while keeping all Phase 1–27 backend engines, schemas, and security rules untouched.

---

## 2. Complete Existing Frontend Inventory

### 2.1 Root, Theme & Reusable Components (`ui/` + `MainActivity.kt`)
| File | Lines | Role & Responsibility | Current Issues |
|---|---:|---|---|
| `MainActivity.kt` | 441 | `ComponentActivity`, App Check init, `enableEdgeToEdge()`, launch/reminder/wake intent routing, runtime mic permission launcher, `ScreenTab` state switching + `BackHandler`, adaptive `NavigationBar` vs `NavigationRail` (`>=720.dp`) | Uses enum `Crossfade` instead of type-safe Navigation Compose; `NavigationBar` mixes `Chat`, `Tools`, `Memories`, `Voice`, `Personality` (`5` tabs); `History`/`Settings`/`SignIn`/`Diagnostics`/`TrainingLab` have inconsistent `BackHandler` depth; hardcodes `720.dp` width threshold |
| `ui/viewmodel/YuzinViewModel.kt` | 4,679 | Single `AndroidViewModel` owning `AppDatabase`, `YuzinRepository`, `AuthManager`, `CloudSyncEngine`, `GeminiApiService`, `ConversationEngine`, `SpeechRecognitionService`, `TextToSpeechService`, `TrainingLabManager`, `KnowledgeStudioManager`, `BehaviourTrainingManager` | Monolithic (`4.6k` lines); exposes ~30 independent `StateFlow`s causing every screen to collect 8–18 flows separately (`PrivacyScreen` collects 16 flows, `ChatScreen` collects 21 flows); lacks UI-scoped state holder slices |
| `ui/theme/Color.kt` | 59 | `Dark*`, `Light*`, `State*` tokens + `Yuzin*` aliases | Contains `YuzinVoid`..`YuzinOrbCore` aliases that bypass light/dark polarity (`YuzinSuccess`, `YuzinWarning`, `YuzinVioletGlow`) |
| `ui/theme/Theme.kt` | 128 | `MyApplicationTheme(themeMode)` + `LocalYuzinColors` (`YuzinExtendedColors`) + `DarkM3ColorScheme` / `LightM3ColorScheme` | Custom `LocalYuzinColors` duplicates Material 3 `colorScheme` roles; misses `Shapes`, `surfaceContainerLow/High/Highest` tonal hierarchy |
| `ui/theme/Type.kt` | 36 | `Typography(bodyLarge = ...)` only | All other 14 M3 type roles fall back to stock `FontFamily.Default`; dozens of screens hardcode `fontSize = 9.sp..22.sp` inline |
| `ui/components/YuzinOrb.kt` | 221 | Canvas animated orb (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `ERROR`) | Hardcodes `YuzinVioletGlow` (`0xFFC084FC`) and `Color.White`; clickable sets `indication = null` (no ripple feedback); runs 4 `infiniteRepeatable` animations continuously even when `IDLE` in minimal bar |
| `ui/components/StateIndicatorBadge.kt` | 173 | `AnimatedContent` pill mapping `OrbState` + `SpeechRecognitionState` to icon & text | Redundant with `ChatBottomInputBar` status banners (`voice_capture_banner`, `stop_speaking_button`, `chat_ai_status_pill`) |

### 2.2 Screens, Sections & Dialog Files (`ui/screens/`)
| File | Lines | Destination / Parent | UI Elements & Purpose | Audit Findings |
|---|---:|---|---|---|
| `ChatScreen.kt` | 2,299 | `ScreenTab.CHAT` | TopBar (5 icon buttons), 4-pill status strip, 4-pill Gear selector, `YuzinOrb` hero + badge, Due Call / Contact / Follow-Up cards, QuickPromptChips (`LazyRow`), `LazyColumn` transcript + `MessageBubble` + `ThinkingBubble`, `JumpToLatest` FAB, `ChatBottomInputBar` + banners + `ConversationFeedbackDialog` | **Overcrowded vertical stack** (~260–340dp of non-message chrome above the transcript when idle). `18` legacy color refs. Plain `Text()` without Markdown/code-block formatting. Raw diagnostic tags (`LIVE GEMINI • UNVERIFIED`, `LOCAL KNOWLEDGE`) feel developer-centric. |
| `ActionsScreen.kt` | 2,263 | `ScreenTab.ACTIONS` | 7 horizontal tabs (`Quick Tools`, `Reminders`, `Companion`, `To-Do List`, `Notes`, `Activity Log`, `Voice Commands`), active timer ticker, quick timers, device app/intent launchers, daily summary, CRUD lists | **2,263 lines** in one file with **7 sub-tabs**. Mixes quick device shortcuts, task/note/reminder CRUD, proactive daily check-in settings, and debug/activity logs. |
| `ActionsDialogs.kt` | 635 | Dialogs for `ActionsScreen` & `ChatScreen` | `ConfirmDeleteDialog`, `CustomTimerDialog`, `ReminderEditorDialog` (with Contact picker), `NoteEditorDialog`, `TaskEditorDialog`, `WebSearchDialog`, `ShareTextDialog` | Functional and reusable, though inconsistent dialog shapes/padding (`Color.White` hardcoded) and duplicate `ConfirmDeleteDialog` pattern compared to `PrivacyScreen`/`MemoriesScreen`. |
| `HistoryScreen.kt` | 166 | `ScreenTab.HISTORY` | `TopAppBar` + `+ New Chat`, flat `LazyColumn` of `ConversationSession` cards with timestamp + delete icon | **Too bare-bones:** no search bar, no rename session, no date-bucket grouping (`Today`, `Yesterday`, `Previous 7 Days`), no delete confirmation dialog, no message preview snippet, no session pin/archive. |
| `MemoriesScreen.kt` | 733 | `ScreenTab.MEMORIES` | Master Room memory lock switch, search bar, 5 `FilterChip` layer tabs (`All`, `Project`, `Semantic`, `Episodic`, `Interaction`), `LayeredMemoryCard` (confirm/edit/delete), `AddEditMemoryDialog`, `ClearAll` dialog | Well-structured domain UI, but dense badge rows (Layer + Category + Confidence + 3 action icons per card) and exposed technical terms (`Semantic`, `Episodic`, `Room SQLite`). |
| `VoiceLanguageScreen.kt` | 923 | `ScreenTab.VOICE` | 4 dense cards: Voice Conversation toggle & TTS status/buttons (`Speak Now`, `Replay Last`, `Stop`), Quick Activation (Auto-listen, Persistent notification, Home Shortcut, Quick Tile, Panic Stop), Wake Phrase & Background Service + battery button + nickname/phrase fields, Voice Output & TTS Engine (`feminine/masculine/neutral`, voice picker, speed slider, Device vs Cloud Neural) | `923` lines mixing everyday voice preferences (language, speed, voice style) with power-user background wake service controls, battery optimization intent, and developer TTS engine selection. Duplicates `aiNickname` editing from Onboarding and "Voice: ON/OFF" / "Auto-speak" toggles from Chat. |
| `PersonalityScreen.kt` | 419 | `ScreenTab.PERSONALITY` | 4 Conversation Gear radio cards, horizontal `Presets` `LazyRow`, 7 fine-tuning sliders (`Humor`, `Directness`, `Debate`, `Emotional Support`, `Verbosity`, `Sarcasm`, `Dark Humor`), Adaptive Style & Web Grounding card (`Tone`, `Pacing`, `Code Switching`, `Research Mode`) | Cleanest settings screen, though `Formality` and `Curiosity` sliders from `PersonalityProfile` are omitted while `Research Mode` (technical) lives inside Personality. Also duplicates `Gear` selector from `ChatScreen`. |
| `PrivacyScreen.kt` | 673 | `ScreenTab.PRIVACY` (labeled "Settings & Privacy") | Prominent entry cards for `AI Connectivity & Diagnostics` & `AI Training Lab`, embedded `AccountAndSyncSection`, Appearance theme selector (`SYSTEM`/`DARK`/`LIGHT`), Privacy Guarantee card, Export Memories, Clear Follow-Ups, `AiBudgetAndTelemetrySection` (tokens, deep Blaze model toggle), **full embedded `SafeDiagnosticsPanel`**, Purge Local Data | **Severe information architecture mismatch:** mixes top-level Settings, Account management, Theme switcher, Privacy controls, AI Token Budget/Telemetry, **and a duplicate copy of `SafeDiagnosticsPanel`** (which also has its own `DiagnosticsScreen`). Uses `16` separate `collectAsState()` calls. |
| `DiagnosticsScreen.kt` | 567 | `ScreenTab.DIAGNOSTICS` | Guest-mode banner + `SafeDiagnosticsPanel` (`TEST LIVE GEMINI`, `Test Voice Output`, `Test Mic & Speech Recognition`, `8-Check Readiness Matrix`, 10 `DiagnosticStatusLine` blocks, `Copy Diagnostics Report (Redacted)`) | Well-engineered diagnostic tool, but **100% duplicated inline inside `PrivacyScreen`**, and uses dense raw `key=val • key=val` strings instead of structured status rows. |
| `TrainingLabScreen.kt` | 648 | `ScreenTab.TRAINING_LAB` | `TopAppBar` with role badge (`Guest`/`Owner`/`Admin`), 11 horizontally scrollable `FilterChip` tabs (`Overview`, `Knowledge Library`, `RAG Intelligence`, `Behaviour`, `Ingest & Feeds`, `Datasets`, `Models`, `Training Jobs`, `Cloud Infra`, `Evaluations`, `Governance & Logs`), 8 modal dialogs | **11 top-level tabs** in a single horizontal chip strip, plus Behaviour has **8 nested sub-tabs** (`BehaviourTrainingSection`), creating a 2-tier horizontal chip maze. Very powerful for developer/studio workflows, but needs dedicated Advanced Studio navigation instead of chip-strip overload. |
| `TrainingLabSections.kt` | 559 | Tabs inside `TrainingLabScreen` | `TrainingLabOverviewSection`, `TrainingLabDatasetsSection`, `TrainingLabModelsSection`, `TrainingLabJobsSection`, `TrainingLabInfraSection`, `TrainingLabEvaluationsSection`, `TrainingLabGovernanceSection`, `MetricTile`, `StatusChip` | `MetricTile` and `StatusChip` are helpful primitives that can be generalized into Design System metric/status components; dense technical copy fits Advanced Studio well. |
| `TrainingLabDialogs.kt` | 716 | Dialogs for `TrainingLabScreen` | `RegisterDatasetDialog`, `RegisterModelDialog`, `CreateTrainingJobDialog`, `EditTrainingPolicyDialog`, `ConfigureCloudEndpointsDialog` | Large `AlertDialog` forms (check `OutlinedTextField` inside `AlertDialog` risk seen in Batch 4D Test 11!). |
| `KnowledgeStudioSections.kt` | 588 | `KNOWLEDGE` & `INGESTION` tabs | `KnowledgeLibrarySection`, `KnowledgeIngestionAndFeedsSection` (doc cards, chunk preview, live source feeds, approve/reject/delete) | Reuses `MetricTile`/`StatusChip` from `TrainingLabSections.kt`; belongs cleanly in separated Knowledge Library / Studio area. |
| `KnowledgeIntelligenceSection.kt` | 537 | `INTELLIGENCE` tab | Hybrid RAG embedding readiness card, Top-K / RRF / Parent-Child / Multilingual config, RAG Eval runner, Knowledge Gap list | Technical developer controls; strong content, needs cleaner section grouping. |
| `KnowledgeStudioDialogs.kt` | 533 | Dialogs for Knowledge Studio | `ImportKnowledgeDocumentDialog`, `ExportKnowledgeCorpusDialog`, `RegisterLiveInfoSourceDialog` | Functional; check `OutlinedTextField` scrolling inside `AlertDialog`. |
| `BehaviourTrainingSection.kt` | 931 | `BEHAVIOUR` tab | 8 nested sub-tabs (`Overview`, `Feedback`, `Examples`, `Personality`, `Multilingual`, `Curation`, `Privacy`, `Export`) + 2 dialogs (`BehaviourExampleEditorDialog`, `CreateBehaviourDatasetDialog`) | `13` legacy color refs. Nested horizontal sub-tabs inside `TrainingLabScreen`'s horizontal tabs create awkward 2D scrolling. |
| `OnboardingScreen.kt` | 608 | Root pre-onboarding gate | 9-step wizard (`User Name + Google Sign-In`, `AI Nickname`, `Language`, `Voice Gender + Preview`, `Preset`, `Sarcasm Slider`, `Debate Choice`, `Interests`, `Initial Memory Note`) | 9 sequential steps is high friction for first-time users (many skip). Step 6 (`Sarcasm Level`) and Step 7 (`Disagree/Debate`) over-index on niche sliders compared to quick core setup. `9-step -> streamlined 3–4 step or progressive setup` with preserved profile fields improves Day-1 activation. |
| `SignInScreen.kt` | 481 | `ScreenTab.SIGN_IN` | Hero card explaining Cloud Sync vs Guest mode, `Sign in with Google` (`CredentialManager`), `Continue as Guest`, signed-in profile + `Sync Now` / `Switch Account` / `Sign Out` / `Return to Chat` | Good clean layout (actually one of the nicest-looking screens in the app!), uses `widthIn(max = 560.dp)` centered column, though `SignOutConfirmDialog` and `Sync` controls duplicate `AccountAndSyncSection` in `PrivacyScreen`. |
| `AccountDialogs.kt` | 987 | Shared in `PrivacyScreen`, `ChatScreen`, `SignInScreen`, `MainActivity` | `AccountAndSyncSection`, `SyncBadgeChip`, `ConnectedDeviceCard`, `GuestMigrationDialog`, `SyncConflictsDialog`, `SignOutConfirmDialog`, `AccountDeletionDialog` | `AccountAndSyncSection` duplicates `SignInScreen` actions; `17` legacy color refs (`YuzinSuccess`, `YuzinWarning`, `StateError`). Contains critical Phase 13 safety dialogs that **must be preserved**. |

---

## 3. Deep UX & Structural Problem Analysis

### 3.1 Navigation & Information Architecture Issues
1. **Ununified "Settings" Entry Point:** Users tap a Gear icon in `ChatScreen` labeled `"Settings"` (`settings_button`) which navigates to `ScreenTab.PRIVACY` (`"Settings & Privacy"`). Voice settings sit on a separate bottom tab (`Voice`), Personality sits on another bottom tab (`Personality`), Sign-In sits on a top-bar avatar button (`chat_account_signin_btn`), and History sits on another top-bar clock button (`history_button`). There is **no coherent mental model**.
2. **Everyday vs Advanced Mixing:**
   - Top-level bottom bar gives equal weight (`20%` each) to `Chat`, `Tools`, `Memories`, `Voice`, and `Personality`. Most users open an AI assistant 90% of the time to **converse** (text or voice), occasionally check **History** or **Reminders/Tasks**, and rarely touch 7 personality sliders or wake-word service settings.
   - `PrivacyScreen` promotes **AI Training Lab** (11-tab ML ops studio) and **AI Connectivity & Diagnostics** (8-check developer probe) as the very first two hero cards above Theme and Account controls.
3. **Custom State-Switching Instead of Type-Safe Navigation Compose:** `MainActivity.kt` uses `var currentTab by remember { mutableStateOf(ScreenTab.CHAT) }` and `Crossfade`, losing per-screen scroll/nav state and forcing brittle `BackHandler` rules (e.g., `DIAGNOSTICS`/`TRAINING_LAB` hardcode returning to `PRIVACY` even when `Diagnostics` was opened from `ChatScreen`'s `chat_ai_status_pill`!). Note: `libs.versions.toml` already includes `androidx-navigation-compose = "2.8.9"` (currently commented out in `app/build.gradle.kts`).

### 3.2 Home & Main Chat Experience Issues
1. **Vertical Viewport Compression:** On a standard `360x780dp` phone screen:
   - `TopAppBar` + Status Strip + `ConversationGearSelector` ≈ `136dp`
   - `YuzinOrb` hero (`105dp` empty / `56dp` active) + `StateIndicatorBadge` ≈ `90–145dp`
   - `QuickPromptChips` (`LazyRow`) ≈ `44dp` *(stays visible even during active multi-turn chat!)*
   - `ChatBottomInputBar` ≈ `76dp`
   - **Result:** ~`390dp` (`50%+` of screen height) is consumed by chrome before banners appear, leaving narrow space for messages (`widthIn(max = 310.dp)` bubble constraint wastes horizontal space on medium/large screens).
2. **Assistant Message Visual Clutter:** Every assistant bubble renders:
   - An uppercase developer pill (`LIVE GEMINI`, `LIVE GEMINI • UNVERIFIED`, `LOCAL KNOWLEDGE`, `ACTION`) above the text
   - Unformatted plain `Text` (Markdown headers, bold, lists, inline code, and fenced code blocks render as raw `**`, ```` ``` ````, `#`)
   - Grounding URLs + Knowledge Citations + Evidence Notes + Fallback hints + Retry button + Timestamp + **4 icon buttons** (`Replay`, `Copy`, `ThumbUp`, `ThumbDown`) unconditionally visible on every single bubble (each `48dp` wide = `192dp` of action icons per message!).
3. **Top-Bar Icon Density:** 5 `48dp` icon buttons (`240dp`) share one row with `profile.aiNickname`, squeezing long nicknames and crowding primary actions (`New Chat`, `History`, `Settings`, `Theme Toggle`, `Account`).
4. **No Attachments / Tool Entry Sheet Inside Composer:** Reminders, notes, tasks, and quick tools live on a separate `Tools` tab rather than being smoothly accessible from a compact `+` / tools sheet or inline composer menu alongside voice.

### 3.3 Voice Experience Audit (Strictly Truthful)
- **What works cleanly in backend:** `SpeechRecognitionService` (8 explicit `VoicePipelineState`s, availability check, timeouts, fallbacks, `en-IN`/`hi-IN`), `TextToSpeechService` (synchronous stop-before-speak, chunked playback, audio focus + noisy receiver), `WakePhraseService` (optional background Android `SpeechRecognizer` loop, default OFF), and `VoiceConversationController` (`utteranceToken` duplicate protection, `ConversationInputNormalizer`).
- **UI Problems:**
  1. Voice states are **split across 3 conflicting surfaces**: the top-bar status pill (`Wake: Off`, `Voice: ON`), the hero `YuzinOrb` + `StateIndicatorBadge`, and 3 stacked expanding banners inside `ChatBottomInputBar` (`recognized_transcript_preview`, `voice_capture_banner`, `stop_speaking_button`, `stop_generation_btn`).
  2. There is no dedicated, calm **Voice Conversation Mode overlay/sheet** when tapping into live hands-free voice turns—the user just stares at a compressed list with small banners sliding around the keyboard area.
  3. **Truthfulness Constraint:** Yuzin does **not** use Gemini Live / WebRTC bidirectional native audio streaming. It uses sequential `SpeechRecognizer` STT -> `ConversationEngine` (Gemini/Local) -> `TextToSpeechService` TTS. Yuzin 2.0 UI must label Voice Mode honestly (e.g., *"Voice Conversation"*, *"Listening..."*, *"Thinking..."*, *"Speaking..."*) without claiming Gemini Live real-time audio interruption over the network.

### 3.4 Visual System & Code Quality Audit
- **Hardcoded & Legacy Colors (`118` occurrences):**
  - `ChatScreen.kt` (18), `AccountDialogs.kt` (17), `BehaviourTrainingSection.kt` (13), `Theme.kt` (11), `TrainingLabScreen.kt` (8), `KnowledgeStudioSections.kt` (8), `KnowledgeIntelligenceSection.kt` (8), `TrainingLabSections.kt` (7), `DiagnosticsScreen.kt` (7), `SignInScreen.kt` (6), `TrainingLabDialogs.kt` (5), `PrivacyScreen.kt` (5), `OnboardingScreen.kt` (3), `YuzinOrb.kt` (2), `VoiceLanguageScreen.kt` (1), `MemoriesScreen.kt` (1), `KnowledgeStudioDialogs.kt` (1).
  - Hardcoded `Color(0xFF001F29)` button text checks `if (colors.isDark)` inline in 6+ files instead of reading `MaterialTheme.colorScheme.onPrimary`.
  - Direct references to `YuzinSuccess`, `YuzinWarning`, `StateError`, and `Color.White` break adaptive light/dark contrast.
- **Typography & Shapes:**
  - `Type.kt` defines only 1 of 15 Material 3 styles (`bodyLarge`). All `headline*`, `title*`, `label*` styles are inline `fontSize = X.sp, fontWeight = ...`.
  - No `Shapes.kt`; rounded corners vary inconsistently between `3.dp`, `6.dp`, `8.dp`, `10.dp`, `12.dp`, `14.dp`, `16.dp`, `18.dp`, `20.dp`, `24.dp`, `27.dp`.
- **Recomposition & State Bottlenecks:**
  - `YuzinViewModel.kt` (`4,679` lines) triggers broad ViewModel lookups and requires screens to subscribe to dozens of independent `StateFlow`s.
  - `ActionsScreen.kt` runs a `1000ms` timer ticker loop directly in the top composable (`tickerNow`), recomposing the entire `ActionsScreen` `Scaffold` every second when a timer is active instead of isolating the ticker inside the active timer badge/card.
  - `PrivacyScreen.kt` embeds `SafeDiagnosticsPanel` without `widthIn(max = ...)` centering, while `PersonalityScreen`, `SignInScreen`, and `VoiceLanguageScreen` have varying max widths (`560.dp` vs `840.dp` vs unbounded).
- **Keyboard & Dialog Risks:**
  - Remember the Batch 4D Test 11 failure: Material 3 `OutlinedTextField` with a floating `label` inside an unconstrained `AlertDialog` triggered infinite measure recursion. Phase 28 must mandate a single shared `YuzinModalDialog` / `ModalBottomSheet` wrapper with bounded widths/heights and static field labels or standard M3 containers across `Memory`, `Action`, `TrainingLab`, `KnowledgeStudio`, `Account`, and `Feedback` dialogs.

---

## 4. Proposed Yuzin 2.0 Experience & Screen-by-Screen Redesign

### 4.1 Core UX Principle: One Unified Assistant
Everyday Yuzin revolves around **Chat + Voice** as the hero canvas. Secondary utilities (`Reminders/Tasks/Notes`, `History`, `Settings`) live one tap away cleanly, while power-user workflows (`AI Training Lab`, `Knowledge Library & RAG`, `Connectivity Diagnostics`, `Token Budgets`) live in a clearly separated **Advanced & Studio** section inside Settings.

### 4.2 Navigation Architecture (Yuzin 2.0)
Replace the 5-tab bar + ad-hoc icon mix with a clean, adaptive shell using **Type-Safe Navigation Compose (`@Serializable` routes)**:

- **On Compact Screens (`< 600dp`):**
  - **Chat Home** is a clean, full-bleed conversational workspace (no permanent bottom navigation bar stealing `80dp` of vertical chat height!).
  - **Left Drawer / Sheet (History & Switcher):** Hamburger / sidebar icon at top-left opens a sleek **History & Companion Drawer** (`ModalNavigationDrawer` on medium/expanded, sheet/drawer on compact):
    - Search conversations
    - `+ New Chat` primary pill
    - Grouped conversation history (`Today`, `Yesterday`, `Previous 7 Days`, `Older`) with contextual **Rename**, **Pin**, and **Delete** (with confirmation)
    - Quick jumps to **Assistant Tools** (`Reminders, Timers, Tasks & Notes`) and **Memories**
    - Bottom compact **User Account & Settings Card** (Avatar / Guest pill -> opens Settings Hub or Sign-In)
  - **Compact `Tools` / `Memories` / `Settings` screens** use clean top-bar Back navigation (and optional persistent left `NavigationRail` on `Medium/Expanded >= 720dp` tablets/foldables linking `Chat`, `History`, `Tools`, `Memories`, `Settings`).
- **Route Map (`YuzinRoute` sealed `@Serializable` routes):**
  1. `OnboardingRoute` (streamlined 4-step first-run flow, skippable)
  2. `ChatRoute` (Unified text & voice workspace + Mode/Model subtle header pill + `+` composer utility sheet)
  3. `VoiceSessionRoute` *(or full-height Voice Overlay Sheet hosted in Chat)* (Focused listening/processing/speaking interface)
  4. `HistoryRoute` (Full search, filter, rename, pin, delete view on mobile/tablet; mirrored by Drawer quick list)
  5. `ToolsRoute` (Consolidated Everyday Organizer: Active Timers + Reminders + Tasks + Notes + Quick Device Launchers — streamlined from 7 tabs into 4 clean segments: `Agenda (Timers & Reminders)`, `Tasks`, `Notes`, `Device Tools`)
  6. `MemoriesRoute` (Friendly "What Yuzin Knows About You" cards with plain-English filters: `All`, `Projects`, `Facts`, `Moments`, `Style`)
  7. `SettingsHubRoute` (Unified categorized Settings root replacing scattered Voice/Personality/Privacy/Theme entry points):
     - `AccountSyncRoute` (`SignInScreen` + connected devices + conflicts + guest migration)
     - `AppearanceAndBehaviorRoute` (Theme `System`/`Dark`/`Light`, Conversation Gear & Personality Presets/Sliders)
     - `VoiceAndLanguageSettingsRoute` (Language, Voice Style, Speed, Auto-Speak, Quick Activation/Wake Phrase)
     - `NotificationsAndProactiveRoute` (Check-ins, Daily Summary, Quiet Hours, Spoken Reminders)
     - `MemoryAndPrivacyRoute` (Local memory toggle, Export memories/account archive, Clear follow-ups, Clear local data, Delete account)
     - `AdvancedHubRoute` (Separated developer/power-user portal):
       - `DiagnosticsRoute` (Single canonical home for `SafeDiagnosticsPanel` — removed as duplicate from Settings root!)
       - `AiEngineSettingsRoute` (Model selection telemetry, Budget mode `Economy`/`Balanced`/`High`, Deep Tier toggle, Web Research Grounding, Cloud Neural TTS vs Device TTS)
       - `KnowledgeLibraryRoute` (Dedicated entry into Knowledge Documents, Ingestion Feeds, & RAG Intelligence)
       - `TrainingLabRoute` (Datasets, Models, Jobs, Cloud Infra, Evals, Governance, Behaviour Training)

*(Note: Preserving deep-link intents like `ACTION_TALK_TO_YUZIN`, `ACTION_OPEN_BRIEFING`, `ACTION_OPEN_FOLLOWUP_CHAT`, and `navigateToActionsEvents` cleanly maps into `ChatRoute` / `VoiceOverlay` / `ToolsRoute`.)*

---

### 4.3 Visual Reference & Layout Wireframes (Main Screens)

#### A. Main Chat Screen (`ChatRoute`)
```text
+--------------------------------------------------+
| [=]   Yuzin  [Adaptive v]          [+]  [Voice]  |  <- Clean single-row TopAppBar (56dp)
|       Online • Local Fallback / Account dot      |     Subtle subtitle only on state change
+--------------------------------------------------+
| (Optional single-slot contextual card/banner:    |
|  Pending Call / Follow-Up / Sync Conflict / Err) |
+--------------------------------------------------+
|                                                  |
|   [ Empty State — centered & spacious ]          |
|        ( YuzinOrb 88dp )                         |
|     "Hey Atharva, how can I help?"               |
|   [2x2 Starter Suggestion Cards]                 |
|                                                  |
|   --- OR Active Conversation LazyColumn ---      |
|                                                  |
|                       +-----------------------+  |
|                       | Explain quantum       |  |  <- User pill (primaryContainer,
|                       | computing simply      |  |     right-aligned, 24dp/4dp radii)
|                       +-----------------------+  |
|                                                  |
|  [Y]  Quantum computing uses qubits...           |  <- Assistant editorial block:
|       ```python                                  |     full-width readable measure (max 680dp),
|       # Formatted code block + [Copy]            |     rendered Markdown (bold, lists, code),
|       ```                                        |     collapsible Sources/Citations pill
|       [Web Sources (2)]  [Copy] [Speak] [More]   |  <- Compact subtle action row (or long-press)
|                                                  |
+--------------------------------------------------+
|  [Jump to latest v] (floating pill when scrolled)|
+--------------------------------------------------+
|  (Recognized preview chip if inspect-mode ON)    |
| +----------------------------------------------+ |
| | [+]  Ask Yuzin anything...       [Mic] [O]   | |  <- Unified Floating Pill Composer
| +----------------------------------------------+ |     [+]=Attach/Tool Sheet, [Mic]=Dictate,
|                                                  |     [O]=Waveform / Voice Mode OR [Send ^]
+--------------------------------------------------+
```
**Key Improvements over Yuzin 1.x:**
1. Removes 4 top-bar icons + 4 status pills + permanent Gear strip + permanent Orb bar + permanent QuickPromptChips row during active chats — **reclaiming ~250dp+ of vertical reading space**.
2. Moves `Tools`, `Memories`, `Settings`, `History`, `Theme`, and `New Chat` into predictable places (`[=]` History/Nav Drawer, `[+]` New Chat, `[+]` Composer Tools Sheet).
3. Replaces noisy uppercase `LIVE GEMINI` / `LOCAL KNOWLEDGE` headers on every bubble with subtle, expandable provenance chips (only highlighted clearly when offline/local fallback occurs with a clean inline `Retry` button).
4. Adds lightweight Compose **Markdown rendering** (headings, bold/italic, bullet/numbered lists, inline code spans, and styled fenced code blocks with one-tap copy).
5. **Attachment & Action Controls (`[+]` Composer Sheet):** Opens a crisp bottom sheet with **supported** capabilities: *Create Reminder*, *Start Timer*, *Add Task/Note*, *Pick Contact Action*, *Import Knowledge Doc*, and *Switch Gear / Web Search Mode*.

#### B. Voice Experience (`VoiceSessionOverlay` + Inline Dictation)
Yuzin 2.0 separates two distinct, natural voice flows:
1. **Quick Dictation (Inline Mic in Composer):** Tap `[Mic]` -> composer morphs smoothly into a compact waveform pill (`Listening...` + real-time `liveTranscript` + `Cancel` `X` and `Stop/Done` checkmark). Respects `inspectTranscriptBeforeSend` cleanly.
2. **Hands-Free Voice Conversation (`[Voice Mode]` Waveform Button):** Opens a serene, full-focus **Voice Conversation Sheet / Canvas** over Chat:
```text
+--------------------------------------------------+
|  Voice Conversation • en-IN             [Settings]|
|  [x]                                             |
+--------------------------------------------------+
|                                                  |
|                 (   (  (O)  )   )                |  <- Responsive YuzinOrb 2.0 (160dp)
|              Animated Audio Rings                |     Reacting smoothly to audioLevel
|                                                  |
|        "Listening… speak naturally"              |  <- Honest state label:
|   "Can you remind me to call Mom at 6 PM?"       |     INITIALIZING / LISTENING /
|                                                  |     PROCESSING / GENERATING / SPEAKING
|   --- Last assistant snippet while speaking ---  |
|   "Sure, I've set a reminder for 6:00 PM."       |
|   [Route: Bluetooth / Speaker]                   |
+--------------------------------------------------+
|                                                  |
|   [ X Cancel ]   (  Interrupt / Mic  )  [ Text ] |  <- Large 56dp+ tactile controls
|                                                  |     Switches cleanly back to Text
+--------------------------------------------------+
```
**Truthfulness Guarantee:** Never displays `"Gemini Live"` or implies bidirectional audio streaming. Explicitly reflects `SpeechRecognitionService` (`Initializing` -> `Listening` -> `Processing`), `ConversationEngine` (`Thinking`), and `TextToSpeechService` (`Speaking`), with deterministic `Stop Speaking` / `Cancel Mic` / `Retry` buttons wired to existing `ViewModel` controls.

#### C. Conversation History (`HistoryDrawer` + `HistoryRoute`)
```text
+------------------------------------------+
|  [ + New Chat ]                          |
|  [ Q  Search conversations...       (x) ]|
|------------------------------------------|
|  PINNED                                  |
|  * Kotlin Coroutines Architecture   ...  |  <- Overflow (...) -> Rename, Pin, Delete
|  TODAY                                   |
|  > Phase 28 UI/UX Blueprint         ...  |  <- Highlighted active session
|    "Let's review the settings..."        |     1-line subtitle snippet + relative time
|  PREVIOUS 7 DAYS                         |
|    Weekend Grocery List & Reminders ...  |
|------------------------------------------|
|  [Assistant Tools]   [Memories]          |
|  [A] Atharva Pandit (Synced)   [Settings]|
+------------------------------------------+
```

#### D. Settings Hub vs Advanced Studio
- **Settings Hub (`SettingsHubRoute`):** Clean grouped list tiles (single line title + concise subtitle + trailing chevron/value):
  1. **Account & Cloud Sync** (Avatar/Guest status + `AccountSyncRoute`)
  2. **Appearance** (`System / Dark / Light` inline segmented selector)
  3. **Personality & Conversation Style** (`Adaptive / Friend / Assistant / Debate` + Presets & Sliders)
  4. **Voice, Language & Activation** (Spoken responses, primary language, voice picker, speed, quick shortcuts/wake phrase)
  5. **Notifications & Proactive Companion** (Daily summaries, check-ins, quiet hours, spoken reminders)
  6. **Memory & Privacy** (Local Room memory toggle, Export data, Clear data/account deletion)
  7. **Advanced & Developer Tools** *(clearly separated footer group)* -> `AdvancedHubRoute`
- **Advanced & Developer Studio (`AdvancedHubRoute`):**
  1. **AI Engine & Token Budget** (`ModelConfigRegistry` active model, Economy/Balanced/High, `gemini-4-argon` opt-in, Web Grounding mode, Cloud Neural TTS toggle)
  2. **Diagnostics & Connectivity** (Single unified `DiagnosticsScreen` — removes redundant duplicate panel from Settings!)
  3. **Knowledge Library & RAG** (Documents, Ingestion Feeds, Live Sources, Hybrid RAG evaluation — elevated out of Training Lab's 11-tab strip into its own clean tabbed workspace)
  4. **AI Training Lab & Behaviour Curation** (Datasets, Models, Jobs, Cloud Infra, Behaviour Examples, Governance Logs — organized into 5 top-level sections instead of 11 horizontal chips + 8 sub-chips).

---

## 5. Complete Frontend-to-Backend Dependency Map

### 5.1 Screen -> ViewModel -> Repository / Service Matrix
| Screen / UI Area | `YuzinViewModel` StateFlows Consumed | `YuzinViewModel` Commands Called | Backend Repositories / Managers / Services |
|---|---|---|---|
| **Root (`MainActivity`)** | `userProfile`, `bypassOnboardingForVoiceEntry`, `pendingGuestMigration`, `isMigrationInProgress`, SharedFlows (`navigateToChatEvents`, `navigateToActionsEvents`, `requestMicPermissionEvents`) | `trySilentAutoSignIn`, `onAppForegrounded`, `onAppBackgrounded`, `handleQuickActivationIntent`, `onReminderNotificationOpened`, `onFollowUpNotificationOpened`, `onMicrophonePermissionResult`, `executeGuestMigration` | `YuzinRepository`, `AuthManager`, `CloudSyncEngine`, `QuickActivationHelper`, `WakePhraseService`, `AppCheckUtil` |
| **Chat (`ChatScreen`)** | `userProfile`, `messages`, `orbState`, `speechState`, `voiceConversationUiState`, `liveTranscript`, `recognizedTranscriptPreview`, `audioLevel`, `errorMessage`, `micPermissionDeniedPermanently`, `isSpeaking`, `ttsService.statusNotice`, `ttsService.audioOutputRoute`, `WakePhraseManager.status`, `pendingContactResolution`, `dueCallReminderPrompt`, `pendingFollowUpSuggestion`, `authState`, `syncSummary`, `syncConflicts`, `isNetworkOnline`, `isThinking`, `streamingAssistantText`, `accountStatusMessage`, `latestDiagnostic`, `behaviourTrainingState`, `composerText` | `sendMessage`, `updateComposerText`, `stopAiGeneration`, `retryLastPrompt`, `toggleVoiceInput`, `cancelVoiceInput`, `interruptSpeaking`, `replaySpeech`, `replayLastResponse`, `toggleAutoSpeakResponse`, `setVoiceConversationEnabled`, `editRecognizedTranscriptInComposer`, `clearRecognizedTranscriptPreview`, `startNewChat`, `setThemeMode`, `setConversationGear`, `submitConversationFeedback`, Contact/Call/FollowUp confirm/dismiss handlers | `ConversationEngine`, `GeminiApiService`, `OfflineKnowledgeBase`, `PersonalityPromptBuilder`, `ResearchCoordinator`, `HybridRagEngine`, `MemoryFormationEngine`, `SpeechRecognitionService`, `TextToSpeechService`, `WakePhraseManager`, `ProactiveManager`, `ContactLookupService`, `BehaviourTrainingManager`, `YuzinRepository` |
| **History (`HistoryScreen`)** | `allSessions`, `currentSessionId` | `startNewChat`, `selectSession`, `deleteSession` *(New for 2.0: `renameSession`, `pinSession`, `searchSessions`)* | `YuzinRepository` (`ConversationDao`), `CloudSyncEngine` |
| **Tools (`ActionsScreen`)** | `actionHistory`, `allNotes`, `allTasks`, `allReminders`, `activeTimers`, `userProfile`, `allFollowUps`, `requestedActionsTab`, `pendingAction`, `latestActionFeedback`, `dailySummaryPreview` | `executeManualAction`, `addNote`/`updateNote`/`deleteNote`, `addTask`/`toggleTask`/`deleteTask`, `addReminder`/`updateReminder`/`deleteReminder`/`snoozeReminder`/`completeReminder`, `startTimer`/`stopTimer`, `confirmFollowUp`/`completeFollowUp`, proactive check-in/summary/quiet hours setters | `YuzinRepository` (`NoteDao`, `TaskDao`, `ReminderDao`, `TimerDao`, `ActionHistoryDao`, `ProactiveFollowUpDao`), `ActionExecutor`, `ActionRegistry`, `AppLauncherHelper`, `ProactiveManager`, `ProactiveCheckInEngine`, `ProactiveFollowUpEngine`, `ContactLookupService` |
| **Memories (`MemoriesScreen`)** | `memories`, `userProfile` | `addMemory`, `updateMemory`, `deleteMemory`, `confirmMemory`, `clearAllMemories`, `updateProfile` | `YuzinRepository` (`MemoryDao`), `MemoryFormationEngine`, `MemoryPrivacyFilter`, `ContextualMemoryRetriever` |
| **Personality (`PersonalityScreen`)** | `userProfile` | `setConversationGear`, `applyPreset`, `updatePersonalitySlider`, `setConversationTone`, `setAdaptivePacing`, `setCodeSwitchingStyle`, `setResearchMode` | `YuzinRepository` (`UserProfileDao`), `PersonalityProfile`, `PersonalityPromptBuilder` |
| **Voice (`VoiceLanguageScreen`)** | `userProfile`, `ttsService` flows (`hindiVoiceStatus`, `engineInitState`, `audioOutputRoute`, `activeVoiceQualityLabel`, `availableVoices`), `speechState`, `isSpeaking`, `inspectTranscriptBeforeSend`, `messages`, `WakePhraseManager.status` | `setVoiceConversationEnabled`, `toggleVoiceInput`, `replayLastResponse`, `stopSpeech`, `setInspectTranscriptBeforeSend`, `setAutoListenOnOpen`, `setNotificationShortcutEnabled`, `stopAllListeningImmediately`, `setWakeWordEnabled`, `setBackgroundListeningEnabled`, `setAiNickname`, `setWakeWordPhrase`, `toggleAutoSpeakResponse`, `setSpokenRemindersEnabled`, `selectLanguage`, `selectVoicePresentation`, `clearSpecificVoice`, `selectSpecificVoice`, `setSpeakingSpeed`, `setTtsEngineMode`, `testVoice` | `SpeechRecognitionService`, `TextToSpeechService`, `NeuralCloudTtsProvider`, `SpeechSynthesizer`, `WakePhraseManager`, `WakePhraseDetector`, `WakePhraseService`, `QuickActivationHelper`, `YuzinQuickTileService`, `YuzinRepository` |
| **Settings & Privacy (`PrivacyScreen`)** | `userProfile`, `memories`, `allFollowUps`, `authState`, `syncSummary`, `connectedDevices`, `syncConflicts`, `isNetworkOnline`, `accountStatusMessage`, `accountDeletionState`, `safeDiagnostics`, `aiUsageSnapshot`, `liveProbeStatus`, `latestDiagnostic`, `buttonTestStatuses`, `micRecognitionProbeStatus`, `trainingLabState` | `setThemeMode`, `signInWithGoogle`, `syncCloudNow`, `triggerManualGuestMigrationReview`, `resolveSyncConflict`, `removeConnectedDevice`, `exportAccountDataJson`, `signOut`, `deleteAccountAndData`, `clearAllFollowUps`, `setAiBudgetPolicy`, `resetAiUsageStats`, `clearAllData`, `refreshSafeDiagnostics`, `testLiveGeminiConnectivity`, `testVoice`, `testSpeechRecognitionDiagnostic`, `buildSafeDiagnosticsReport` | `YuzinRepository`, `AuthManager`, `CloudSyncEngine`, `FirestoreCloudSyncTransport`, `AiCostAndCacheEngine`, `SafeDiagnosticsCollector`, `TrainingLabManager` |
| **Diagnostics (`DiagnosticsScreen`)** | `authState`, `safeDiagnostics`, `liveProbeStatus`, `micRecognitionProbeStatus`, `latestDiagnostic`, `buttonTestStatuses` | `refreshSafeDiagnostics`, `testLiveGeminiConnectivity`, `testVoice`, `testSpeechRecognitionDiagnostic`, `buildSafeDiagnosticsReport` | `SafeDiagnosticsCollector`, `GeminiApiService`, `SpeechRecognitionService`, `TextToSpeechService`, `AppCheckUtil` |
| **Training Lab & Knowledge (`TrainingLabScreen` + Sections)** | `trainingLabState`, `knowledgeStudioState`, `behaviourTrainingState` | Dataset/Model/Job/Policy/Endpoint CRUD (`trainingLabManager`), Knowledge Document/RAG/Ingestion/LiveSource CRUD (`knowledgeStudioManager`), Feedback/Example/Dataset/Consent CRUD (`behaviourTrainingManager`) | `TrainingLabManager`, `FirestoreTrainingLabTransport`, `TrainingGovernanceAndSecurity`, `KnowledgeStudioManager`, `KnowledgeProcessingPipeline`, `HybridRagEngine`, `BehaviourTrainingManager`, `AppDatabase` (`trainingLabDao`, `knowledgeStudioDao`, `behaviourTrainingDao`) |
| **Onboarding (`OnboardingScreen`)** | `userProfile`, `buttonTestStatuses`, `authState`, `accountStatusMessage` | `completeOnboarding`, `signInWithGoogle`, `selectVoicePresentation`, `testVoice`, `applyPreset`, `updateProfile`, `addMemory` | `YuzinRepository`, `AuthManager`, `TextToSpeechService` |
| **Sign In (`SignInScreen`)** | `authState`, `syncSummary`, `isNetworkOnline`, `accountStatusMessage` | `signInWithGoogle`, `syncCloudNow`, `signOut`, `clearAccountStatusMessage` | `AuthManager` (`CredentialManager`), `CloudSyncEngine`, `FirestoreErrorHandler` |

### 5.2 Backend Preservation Classification
- **Must Remain 100% Untouched:**
  - `AppDatabase.kt` (Room v16 entities & `MIGRATION_1_2` .. `MIGRATION_15_16`), `firestore.rules`, `AppCheckUtil.kt`, `SafeDiagnostics.kt` redaction policy
  - `ConversationEngine`, `GeminiApiService`, `OfflineKnowledgeBase`, `HybridRagEngine`, `UniversalKnowledgeEngine`, `ResearchCoordinator`, `SourceEvaluationEngine`, `MemoryFormationEngine`, `MemoryPrivacyFilter`, `SpeechRecognitionService`, `TextToSpeechService`, `WakePhraseService`, `ProactiveManager`, `ActionExecutor`, `AuthManager`, `CloudSyncEngine`, `TrainingLabManager`, `KnowledgeStudioManager`, `BehaviourTrainingManager`
- **Minimal UI-Supporting ViewModel / DAO Additions Allowed (No Schema Changes!):**
  - **Session Rename / Search (No DB schema change needed!):** `ConversationSession` already has `title`, `summary`, `lastUpdated`, `ownerId`, `isDeleted`, and `updatedAt` / `syncStatus`. `ConversationDao` / `YuzinRepository` / `YuzinViewModel` only need an `updateSessionTitle(sessionId, newTitle)` query/method and an in-memory/DAO `LIKE` filter across `title` & `message.text`—zero Room entity or migration changes! *(Pinning/archiving can either use lightweight `DataStore` Preferences or wait until explicit schema work; using `DataStore` keeps Room v16 100% untouched!)*
  - **ViewModel UI State Slices:** Wrap existing `StateFlow`s via `combine(...)` / `@Immutable data class ChatUiState(...)` / `SettingsUiState(...)` inside modular UI state mapper files or ViewModel extension helpers, without rewriting backend `YuzinViewModel` business logic.
  - **Pure-Kotlin Markdown Parser Utility (`ui/components/markdown/`):** Stateless parser turning assistant strings into styled `AnnotatedString` + fenced code blocks for copyable UI rendering—zero backend modifications.

---

## 6. Component Reuse vs Replacement Matrix

| Classification | Existing Assets | Phase 28 Decision |
|---|---|---|
| **Keep & Refine (Design Token Pass)** | `SignInScreen.kt`, `AccountDialogs.kt` (`GuestMigrationDialog`, `SyncConflictsDialog`, `AccountDeletionDialog`, `SignOutConfirmDialog`), `ActionsDialogs.kt`, `YuzinOrb.kt` | Keep core flows intact; swap legacy `Yuzin*` / `Color(0xFF...)` refs for Material 3 `colorScheme` tokens, add ripple & reduced-motion support to `YuzinOrb`. |
| **Keep Behind Advanced Gate (De-clutter)** | `DiagnosticsScreen.kt` (`SafeDiagnosticsPanel`), `TrainingLabScreen.kt` + `*Sections.kt` / `*Dialogs.kt` | Remove duplicate `SafeDiagnosticsPanel` from Settings; group Knowledge Library separately from Model Training; unify metric cards & dialogs under Design System components. |
| **Restructure & Modularize** | `ChatScreen.kt` (`2,299` lines), `ActionsScreen.kt` (`2,263` lines), `PrivacyScreen.kt` (`673` lines), `VoiceLanguageScreen.kt` (`923` lines), `OnboardingScreen.kt` (`608` lines) | Split into focused feature packages (`ui/chat/`, `ui/voice/`, `ui/history/`, `ui/tools/`, `ui/settings/`, `ui/studio/`) with `< 500` lines per file. Replace 7-tab `ActionsScreen` and 11-tab `TrainingLab` strip overload with cleaner IA. |
| **Replace / Upgrade** | `MainActivity.kt` `ScreenTab` + `Crossfade`, `HistoryScreen.kt` (`166` lines), `StateIndicatorBadge.kt`, `Type.kt` (empty scale), `YuzinVoid`/`YuzinSuccess` global aliases | Replace with type-safe `@Serializable` Navigation Compose + adaptive Drawer/Rail, full searchable/renamable `HistoryDrawer` & `HistoryScreen`, unified `VoiceSessionOverlay`, complete M3 `Typography` + `Shapes`, and strict `MaterialTheme.colorScheme` semantic tokens. |

---

## 7. Performance, Accessibility, & Risk Register

1. **`testTag` Contract Preservation (CRITICAL):** **142 UI assertions** across **11 Robolectric test files** (`YuzinPhase22CoreReliabilityTest`, `YuzinPhase24TrainingLabTest`, `YuzinHotfix22DiagnosticsNavigationTest`, `YuzinPhase27BehaviourTrainingTest`, `YuzinPhase15PolishIntegrationTest`, etc.) target exact `testTag(...)` identifiers (`voice_mic_button`, `chat_text_input`, `chat_send_button`, `nav_chat_tab`, `settings_button`, etc.). **Every Phase 28 subphase must preserve existing primary `testTag`s or update only intentionally redesigned navigation tests after explicit verification.**
2. **Material 3 `OutlinedTextField` Inside `AlertDialog` Bug:** Proven in Batch 4D Test 11 (`OutlinedTextFieldMeasurePolicy` infinite measure / OOM). Every redesigned dialog in Phase 28 must use bounded `DialogProperties(usePlatformDefaultWidth = false)` + `heightIn` + `verticalScroll` + static labels or `ModalBottomSheet` instead of raw `AlertDialog` with floating labels.
3. **1-Second Timer Ticker Recomposition (`ActionsScreen`):** Isolating `tickerNow` inside `ActiveTimersRow` prevents full-screen recomposition on every second tick.
4. **Monolithic `YuzinViewModel` (`4,679` lines):** Avoid refactoring backend methods out of `YuzinViewModel` during Phase 28 (high regression risk); instead, provide `@Immutable` UI projection helpers and collect only screen-relevant flows per composable (`collectAsStateWithLifecycle`).
5. **Low-Memory & Keyboard Handling:** Keep `windowSoftInputMode="adjustResize"`, `imePadding()`, `LazyColumn` stable `key = { it.id }` with `contentType`, and guard `YuzinOrb` continuous animations behind `Lifecycle` / `animateFloat` visibility checks so backgrounded orbs do not burn CPU/GPU frames.
