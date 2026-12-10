# YUZIN PHASE 28.7 — PRE-IMPLEMENTATION ARCHITECTURE AUDIT

**Package:** `com.aistudio.yuzin.kmzrt` (Source namespace: `com.example`)  
**Scope:** Phase 28.7 ONLY — Actions Hub Modularization, Smart Timer Architecture & Spoken Reminder/Timer Announcements  
**Baseline:** Phases 1–28.6 preserved intact (Room v16 with 25 entities & 13 DAOs, Firebase Auth/App Check/Firestore/AI Logic, `ConversationEngine`, Phase 28.2 Design System, Phase 28.3/28.3.1 Navigation Shell & History Drawer, Phase 28.4 ChatScreen, Phase 28.5 Voice Mode Overlay & YuzinOrb 2.0, Phase 28.6 Settings/Personality/Memories/Onboarding).

---

## 1. Existing Architecture Inventory

### 1.1 Actions Hub UI (`ActionsScreen.kt` & `ActionsDialogs.kt`)
- **Current Structure:** `/app/src/main/java/com/example/ui/screens/ActionsScreen.kt` is a **2,264-line monolith** accompanied by `/app/src/main/java/com/example/ui/screens/ActionsDialogs.kt` (**636 lines**).
- **Root-Level Ticker Recomposition Bug:** Lines 113–119 of `ActionsScreen.kt` maintain `var tickerNow by remember { mutableLongStateOf(System.currentTimeMillis()) }` at the top-level `ActionsScreen` composable. Whenever any timer is active, `tickerNow` mutates every 1,000 ms, triggering unnecessary recomposition across `Scaffold`, `TopAppBar`, `TabRow`/`LazyRow`, category sections, and non-timer cards.
- **Design System Drift:** Still uses legacy `LocalYuzinColors.current`, inline `Card`/`Surface`, and hardcoded spacing instead of Phase 28.2 `YuzinTheme.colors` / `YuzinTheme.spacing` / `YuzinComponentShapes` / `YuzinSurfaceCard` / `YuzinPrimaryButton` / `YuzinTonalButton` / `YuzinOutlinedButton` / `YuzinBadge` / `YuzinSectionHeader` and adaptive Compact/Medium/Expanded grid layouts (`resolveYuzinWindowSize`).
- **Existing Navigation & Regression Contracts That MUST Be Preserved:**
  - `YuzinPhase28_3NavigationAndHistoryTest` asserts `testTag("actions_screen")` and exact header text `"Phone Actions & Tools"`.
  - `YuzinPhase22CoreReliabilityTest` asserts tab label `"Companion"`, `LazyColumn` `testTag("companion_lazy_list")`, and `testTag("reminders_spoken_toggle")`.
  - All existing `testTag`s across Quick Tools, Reminders, Companion, Notes, Tasks, Activity Log, Voice Commands, and `ActionsDialogs.kt` must remain intact.

### 1.2 Timer Implementation (`ActiveTimer`, `ActionExecutor`, `YuzinViewModel`, `ProactiveManager`, `ReminderReceiver`)
- **Room Persistence (`AppDatabase` v16):** `ActiveTimer(id, label, durationMillis, startedAtEpochMillis, endTimeEpochMillis, status, ownerId)` in `ActionDao` (`TimerDao`).
- **Existing Strengths:** `ProactiveManager.scheduleTimerAlarm` uses `AlarmManager.setExactAndAllowWhileIdle` (with `setAndAllowWhileIdle` fallback), survives process kill for running alarms, and `ProactiveManager.rescheduleAllActiveReminders` re-schedules or completes expired timers on boot/time change.
- **Identified Gaps:**
  1. **No Pause / Resume / Reset Lifecycle:** Only `RUNNING`, `COMPLETED`, `CANCELLED` statuses exist. There is no paused-remaining snapshot, pause action, resume action, or reset-to-initial-duration action.
  2. **Wall-Clock Dependence:** Countdown relies on `System.currentTimeMillis()` directly in Compose rather than combining monotonic elapsed tracking (`SystemClock.elapsedRealtime()`) with persisted deadline recovery.
  3. **No Foreground Completion Signal or Spoken Announcement:** `ReminderReceiver.ACTION_TRIGGER_TIMER` posts a notification and updates Room status to `COMPLETED`, but does not emit an event flow (`dueTimerEvents`) for foreground UI/speech coordination, nor does `YuzinViewModel` announce timer completions via TTS.
  4. **No Chat Fabrication Guard Explicit Policy:** Timer completion should trigger tactile notification + optional spoken TTS announcement without injecting fabricated assistant chat turns into `ConversationMessage`.

### 1.3 Reminder Scheduling & Due Announcements (`ScheduledReminder`, `ProactiveManager`, `ReminderReceiver`, `YuzinViewModel`)
- **Existing Strengths:**
  - `ScheduledReminder` persists `dueTimeEpochMillis`, `snoozeUntilEpochMillis`, `recurrenceRule`, `deliveredAt`, `status`, `isCompleted`, `isDeleted`, and optional verified local contact fields.
  - `ProactiveManager.dueReminderEvents` notifies `YuzinViewModel` when `ReminderReceiver.ACTION_TRIGGER_REMINDER` runs in-process.
  - `ConversationalReminderFormatter` builds English/Hindi/Hinglish text for single reminders and `canSpeakReminderAnnouncement` checks `spokenRemindersEnabled`, `reminderNotificationsEnabled`, `globalNotificationsPaused`, `QuietHours`, and Android Do Not Disturb (`INTERRUPTION_FILTER_*`).
  - Existing tests (`YuzinPhase10AndContactTest`, `YuzinPhase22CoreReliabilityTest`) rely on `triggerDueReminderPrompt(reminderId)` populating `_dueCallReminderPrompt` and preserving existing contact-linked notification/prompt semantics.
- **Identified Gaps:**
  1. **Direct `ttsService.speak()` Clobbers Ongoing Speech:** `triggerDueReminderPrompt` calls `ttsService.speak(...)` directly (lines 2782, 2830, 2861, 2891 of `YuzinViewModel.kt`). Inside `TextToSpeechService.speak()` (line 891), `stopInternal(clearPending = true, notifyDone = false)` **unconditionally stops active speech** — cutting off active chat responses mid-sentence.
  2. **No STT / Voice Overlay Deferral:** Reminder speech has no awareness of active microphone capture (`SpeechRecognitionState.RequestingPermission`, `Starting`, `Listening`, `Processing`, `isVoiceOverlayVisible`, or wake capture).
  3. **Volatile 60-Second Memory Cooldown Only:** `reminderAnnouncementCooldowns` in `YuzinViewModel` lives only in RAM, marks cooldown before knowing if TTS actually finished (`onDone`), and has no durable lifecycle (`PENDING`, `DUE`, `NOTIFICATION_DELIVERED`, `SPOKEN`, `DISMISSED`, `COMPLETED`, `CANCELLED`).
  4. **No App-Open Missed/Due Recovery or Multi-Reminder Aggregation:** If multiple reminders expire simultaneously or while backgrounded, opening the app does not aggregate undismissed unannounced due reminders (`"You have 2 reminders waiting..."`) cleanly without spam.
  5. **No Cancellation of Queued Speech on Dismiss/Snooze/Complete/Cancel & No TalkBack Check.**

### 1.4 Speech & Voice Pipeline (`TextToSpeechService`, `SpeechRecognitionService`, `VoiceModeOverlay`)
- **`TextToSpeechService`:** Supports `onStart`, `onDone`, `onError` via `UtteranceProgressListener` (and `NeuralCloudTtsProvider` callbacks), detects Hindi availability (`hi-IN`), supports English / Hindi / Hinglish, exposes `isSpeaking: StateFlow<Boolean>`.
- **`SpeechRecognitionService`:** Exposes `state: StateFlow<SpeechRecognitionState>` (`Idle`, `RequestingPermission`, `Starting`, `Listening`, `Processing`, `Success`, `Error`, `Cancelled`).
- **Voice Overlay:** `YuzinViewModel.isVoiceOverlayVisible` and `orbState` expose complete live conversation state.

---

## 2. Reusable Components & Preservation Decisions

1. **Preserve Room Database v16 Unchanged:** All 25 entities and 13 DAOs remain unmodified. Phase 28.7 durable announcement states, multi-reminder delivery metadata, paused/reset timer metadata, and timer spoken preference are stored in a dedicated Preferences DataStore (`Phase28_7StateStore`), matching the proven pattern of `ConversationPreferencesStore` from Phase 28.3.
2. **Reuse `TextToSpeechService`:** Do not construct a second `TextToSpeech` engine. Wrap dispatch in a centralized `SpeechAnnouncementCoordinator` that reads `TextToSpeechService.isSpeaking`, `SpeechRecognitionService.state`, TalkBack touch exploration status (`AccessibilityManager`), and user preferences.
3. **Reuse `ProactiveManager` & `ReminderReceiver` / `BootAndTimeReceiver`:** Extend `ProactiveManager` with `dueTimerEvents`, `scheduleTimerAlarm`, and `rescheduleAllActiveReminders` awareness for paused timers (keeping paused timers `PAUSED` without losing remaining duration on reboot/time change).
4. **Reuse `ActionsDialogs.kt`:** Keep all existing dialogs (`CustomTimerDialog`, `AddNoteDialog`, `AddTaskDialog`, `AddReminderDialog`, etc.), migrate styling to `YuzinBoundedDialog` / `YuzinTheme`, and preserve all dialog `testTag`s.
5. **Reuse Phase 28.2 Primitives:** `YuzinSurfaceCard`, `YuzinPrimaryButton`, `YuzinTonalButton`, `YuzinOutlinedButton`, `YuzinDestructiveButton`, `YuzinSectionHeader`, `YuzinBadge`, `YuzinStatusBanner`, `YuzinBoundedDialog`, and `YuzinTheme` tokens.

---

## 3. Risks & Mitigations

| Risk | Mitigation |
|---|---|
| Modifying `ActiveTimer` breaks Room v16 migrations/tests | Keep `ActiveTimer` schema untouched; store `status = "PAUSED"` in Room + paused remaining duration / monotonic anchors in `Phase28_7StateStore`. |
| Timer completion or reminder speech breaks `YuzinPhase10AndContactTest` or `YuzinPhase22CoreReliabilityTest` | Keep existing `triggerDueReminderPrompt` contact verification & prompt behavior intact; route spoken playback through `SpeechAnnouncementCoordinator`; never inject chat messages on timer expiry. |
| 1-Hz timer updates recompose entire Actions Hub | `TimerCoordinator` isolates live remaining-millis flows per timer; `ActionsScreen` passes IDs cleanly while only leaf `TimerCard` (and compact timer badge) collects tick updates. |
| Background Android OS restrictions block background TTS | Trigger native `AlarmManager` + high-priority notification reliably in background; check & announce eligible unannounced due items when app becomes active/resumed via `onAppForegrounded()`. |
| Wall-clock time/timezone shifts distort active countdowns | Track in-process countdown with `SystemClock.elapsedRealtime()` anchored to persisted `endTimeEpochMillis`; re-anchor cleanly on `TIME_CHANGED` / `TIMEZONE_CHANGED` / foreground resume. |

---

## 4. Phase 28.7 Implementation Plan

1. **Data & Preferences Store (`Phase28_7StateStore`):** Track durable reminder announcement lifecycle (`PENDING`, `DUE`, `NOTIFICATION_DELIVERED`, `SPOKEN`, `DISMISSED`, `COMPLETED`, `CANCELLED`), timer paused/reset/completion-handled metadata, and `spokenTimersEnabled` toggle scoped per `ownerId`.
2. **Timer Architecture (`TimerCoordinator`):** Own single ticker coroutine in `YuzinViewModel`, monotonic `elapsedRealtime()` tracking, `startTimer`, `pauseTimer`, `resumeTimer`, `resetTimer`, `cancelTimer`, `dismissCompletedTimer`, and completion callback without fabricating chat messages.
3. **Bilingual/Trilingual Copy (`AnnouncementCopyBuilder`):** Natural English, Hindi, and Hinglish copy for timer completions, single reminders, and multi-reminder batches (`2+` simultaneous due reminders).
4. **Intelligent Speech Queue (`SpeechAnnouncementCoordinator`):** Serialize/defer around STT listening and active chat TTS, never clobber `ttsService.speak()` mid-utterance, honor priority + staleness + TalkBack touch exploration + quiet hours/DND, cancel queued announcements immediately on user action, and transition to `SPOKEN` strictly inside TTS `onDone`.
5. **Proactive Receiver & Lifecycle Hooks:** Add `dueTimerEvents` in `ProactiveManager` / `ReminderReceiver`, preserve `PAUSED` timers on `BootAndTimeReceiver` rescheduling, and run foreground recovery in `YuzinViewModel.onAppForegrounded()`.
6. **Actions Hub UI Modularization:** Extract `com.example.ui.screens.actions.*` components (`ActionsUiModels`, `ActionsTopBar`, `ActionsCategorySection`, `ActionCard`, `TimerCard`, `ReminderCard`, `ActionsRemindersAndCompanion`, `ActionsWorkspaceLists`), slim `ActionsScreen.kt`, and migrate `ActionsDialogs.kt` to `YuzinTheme`.
7. **Verification & Deliverables:** Author `YuzinPhase28_7ActionsTimerAnnouncementTest.kt`, run full 43-suite regression, build/verify fresh `yuzin-debug.apk`, and write all 5 remaining Phase 28.7 markdown reports.
