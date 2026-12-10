# YUZIN PHASE 28.9 — FINAL UI/UX REFERENCE

## 1. Unified Design System & Token Coverage

- **Theme Modes (`MyApplicationTheme`):** `SYSTEM` (default), `LIGHT` (warm ivory canvas `#FAF9F6`), and `DARK` (deep charcoal canvas `#0B0E14`).
- **Semantic Tokens (`YuzinTheme.colors`, `YuzinTheme.spacing`, `YuzinTheme.motion`, `YuzinComponentShapes`):**
  - `100%` of active UI screens and dialogs consume `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `YuzinTheme`, and `YuzinComponentShapes` (`LocalYuzinColors` has **0** remaining UI consumers).
  - Status & voice semantics provide paired container/onContainer tokens (`voiceListening`, `voiceProcessing`, `voiceSpeaking`, `success`, `warning`, `error`, `info`).

---

## 2. Navigation Architecture (17 Destinations + Adaptive Shell)

- **Breakpoints (`resolveYuzinWindowSize(maxWidth)`):**
  - `COMPACT` (`< 600.dp`): `ModalNavigationDrawer` + top bar history menu trigger (`history_button`).
  - `MEDIUM` (`600.dp..839.dp`): Persistent `YuzinAdaptiveNavigationRail` (`nav_chat_tab`, `nav_tools_tab`, `nav_memories_tab`, `nav_voice_tab`, `rail_settings_btn`) + `ModalNavigationDrawer`.
  - `EXPANDED` (`>= 840.dp`): `PermanentNavigationDrawer` (`280.dp..330.dp`) alongside centered `NavHost` pane.
- **Drawer vs Rail Parity:** Both `YuzinNavigationDrawerContent` (`drawer_settings_btn`) and `YuzinAdaptiveNavigationRail` (`rail_settings_btn`) highlight consistently across `SETTINGS` and all 9 Settings-hub child destinations (`SETTINGS_ACCOUNT`, `APPEARANCE`, `PRIVACY`, `NOTIFICATIONS`, `ADVANCED_STUDIO`, `KNOWLEDGE_STUDIO`, `TRAINING_LAB`, `DIAGNOSTICS`, `ABOUT`).

---

## 3. Screen-by-Screen Reference Baseline

| Screen / Overlay | Primary Layout & Key Components |
|---|---|
| `OnboardingScreen` | First-run personalization (nickname, theme, spoken mode), bypassable via launcher/quick-activation intents. |
| `ChatScreen` | Minimal `ChatTopBar` (brand logo + drawer/rail status pills), virtualized `ChatMessageList` with isolated `ChatMessageBubble` streaming & `MarkdownMessageRenderer`, `ChatContextualCards`, and `ChatComposerBar` (`imePadding` + `navigationBars`). |
| `VoiceModeOverlay` | Full-screen `AnimatedVisibility` overlay (`BackHandler` dismissible), `YuzinOrb` 2.0 + `StateIndicatorBadge`, live transcript & assistant preview cards (`VoiceOverlayContentPanes`), and `VoiceOverlayControlsBar`. |
| `ActionsScreen` | `ActionsTopBar`, `ActionsTabStrip` (`QUICK_TOOLS`, `TIMERS`/`REMINDERS`/`NOTES`/`TASKS`, `PROACTIVE`, `HISTORY`, `GUIDE`), 1–2 column adaptive card grid, monotonic elapsedRealtime `TimerCard`s, spoken-badge `ReminderCard`s, and `ActionsDialogs`. |
| `SettingsScreen` | Searchable unified hub across 9 categories (`Account`, `Appearance`, `Voice & Language`, `Personality`, `Memories`, `Privacy & Data`, `Notifications`, `Advanced Studio`, `About Yuzin`) with `SettingsAccountScreen`, `AppearanceSettingsScreen`, `NotificationsSettingsScreen`, and `AboutYuzinScreen`. |
| `VoiceLanguageScreen` | Lifecycle-collected controls (`Voice Conversation Mode`, `Quick Activation`, `Custom Wake Phrase`, `Voice Output & TTS`), `BoxWithConstraints` adaptive padding, and `>= 48.dp` interactive targets. |
| `AccountDialogs` | `AccountAndSyncSection` + 4 bounded-width (`widthIn(max = 520.dp)`) `AlertDialog`s (`GuestMigrationDialog`, `SyncConflictsDialog`, `SignOutConfirmDialog`, `AccountDeletionDialog`). |
| `AdvancedStudioScreen` + Consolidated Workspace | Shared `StudioSectionSwitcherBar` across Overview, `KnowledgeStudioScreen` (5 tabs, guest guard), `TrainingLabScreen` (focused mode + Teacher Council honest status), and `DiagnosticsScreen` (8 categorized checks + PII-redacted export). |
