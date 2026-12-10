# Yuzin Phase 28.7 — Implementation Report

**Phase:** 28.7 — Actions Hub Modularization, Smart Timer & Spoken Reminder Announcements  
**Package / Application ID:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Scope:** Phase 28.7 only (Phases 1–28.6 preserved intact)

---

## 1. Executive Summary

Phase 28.7 modernized the Actions Hub UI into focused, reusable Jetpack Compose modules while upgrading timer reliability and introducing a collision-safe, lifecycle-aware spoken announcement pipeline for completed timers and due reminders. Room database version 16 (25 entities, 13 DAOs) remains completely unchanged; all newly introduced Phase 28.7 runtime metadata is durably stored in DataStore (`Phase28_7StateStore`).

---

## 2. Preservation Verification

| Subsystem | Verification Status | Notes |
|---|---|---|
| **Room Database** | **Preserved** | `AppDatabase.kt` stays at `version = 16`, 25 entities, 13 DAOs; zero schema or migration changes |
| **Firebase Auth / App Check / Firestore / AI Logic** | **Preserved** | Multi-owner scoping (`ownerId`) respected across `Phase28_7StateStore`, `TimerCoordinator`, and `YuzinViewModel` |
| **Conversation Engine & Unified Voice/Text Pipeline** | **Preserved** | Spoken announcements defer to active STT mic, Voice Overlay, thinking state, and assistant TTS |
| **Phase 28.2 Design System** | **Adopted** | All Actions components and dialogs use `YuzinTheme`, `YuzinSurfaceCard`, `YuzinBadge`, `YuzinBoundedDialog`, and 48dp+ touch targets |
| **Phase 28.3–28.6 Navigation, Chat, Voice Overlay & Settings** | **Preserved** | `NotificationsSettingsScreen` gained `notif_settings_spoken_timers_switch` synced directly to `Phase28_7StateStore` |

---

## 3. Core Architecture & File Inventory

### 3.1 Durable State & Coordinators

| Component | Path | Lines | Responsibility |
|---|---|---:|---|
| `Phase28_7StateStore` | `app/src/main/java/com/example/data/local/Phase28_7StateStore.kt` | 639 | DataStore (`yuzin_phase28_7_state`) holding per-owner spoken-timer preference, `ReminderAnnouncementRecord` delivery states (`PENDING`, `DUE`, `NOTIFICATION_DELIVERED`, `SPOKEN`, `DISMISSED`, `COMPLETED`, `CANCELLED`), and `TimerRuntimeRecord` pause/resume/atomic completion claim metadata |
| `TimerCoordinator` | `app/src/main/java/com/example/domain/proactive/TimerCoordinator.kt` | 282 | ViewModel-scoped 1-Hz timer engine anchored on `SystemClock.elapsedRealtime()`, resynchronizing across wall-clock jumps (`> 2500ms`), exposing per-timer leaf `StateFlow<TimerDisplayState>` for `TimerCard` isolation, and firing single completion callbacks |
| `SpeechAnnouncementCoordinator` | `app/src/main/java/com/example/domain/speech/SpeechAnnouncementCoordinator.kt` | 462 | Priority-ordered (`URGENT_REMINDER` > `TIMER_COMPLETE` > `STANDARD_REMINDER`), collision-safe spoken announcement queue coordinating with mic capture, wake word listening, thinking state, assistant TTS playback, TalkBack, TTL expiration, and instant cancellation |
| `AnnouncementCopyBuilder` | `app/src/main/java/com/example/domain/proactive/AnnouncementCopyBuilder.kt` | 170 | Natural spoken copy generator supporting single timers, single reminders, contact call prompts, and 2 or 3+ reminder batches in English, Hindi, and Hinglish |

### 3.2 Domain & ViewModel Integrations

- **`app/src/main/java/com/example/data/repository/YuzinRepository.kt`**: Added `updateTimer(timer: ActiveTimer)`.
- **`app/src/main/java/com/example/domain/proactive/ProactiveManager.kt`**:
  - Added `dueTimerEvents` `SharedFlow<Long>` alongside `dueReminderEvents`.
  - Added `canSpeakReminderAnnouncement(...)` and `canSpeakTimerAnnouncement(...)` enforcing preferences, global pause, quiet hours, and DND (`INTERRUPTION_FILTER_*`).
  - Updated `rescheduleAllActiveReminders(...)` with `@JvmOverloads nowMillis` so reboot/startup recovery reschedules `RUNNING` timers, emits missed notifications safely, and preserves `PAUSED` timers (cancelling any leftover AlarmManager `PendingIntent` and preserving paused remaining snapshots).
- **`app/src/main/java/com/example/domain/proactive/ReminderReceiver.kt`**:
  - Routes `ACTION_TRIGGER_TIMER` through `ProactiveManager.emitDueTimerEvent(timerId)` while updating notification/delivery state cleanly without creating duplicate completion announcements.
  - Marks `NOTIFICATION_DELIVERED` in `Phase28_7StateStore` when reminder notifications fire in background.
- **`app/src/main/java/com/example/domain/action/ActionExecutor.kt`**:
  - Extended `MANAGE_TIMER` to support `PAUSE`, `RESUME`, and `RESET` operations alongside `CHECK` and `CANCEL`, synchronized with `Phase28_7StateStore` and `AlarmManager`.
- **`app/src/main/java/com/example/ui/viewmodel/YuzinViewModel.kt`**:
  - Exposed `managedTimers`, `timerDisplayStates`, `runningTimerCount`, `observeTimerDisplayState(timer)`, `spokenTimersEnabled`, `reminderAnnouncementRecords`, and `announcementQueueState`.
  - Implemented `pauseTimer`, `resumeTimer`, `resetTimer`, `dismissCompletedTimer`, `cancelTimer`, `handleTimerExpired`, `setSpokenTimersEnabled`, and `checkDueAnnouncementsOnForeground()`.
  - Timer expiry strictly avoids writing fabricated messages into `ConversationMessage`.
  - Preempts background announcements (`onUserSpeechOrMicPreempting`) immediately when user speech capture or manual text replies begin, and cancels queued announcements on reminder complete/snooze/dismiss/delete.

### 3.3 Modular Actions Hub UI (`ui/screens/actions/`)

`ActionsScreen.kt` (previously monolithic) was modularized into a thin coordinator + 8 cohesive UI files:

| File | Path | Lines | Role |
|---|---|---:|---|
| `ActionsUiModels.kt` | `app/src/main/java/com/example/ui/screens/actions/ActionsUiModels.kt` | 53 | Tab definitions (`ActionsTab`) and immutable callback groups (`TimerControlCallbacks`, `ReminderActionsCallbacks`, `ActionToolCallbacks`, `ProactiveSettingsCallbacks`) |
| `ActionsTopBar.kt` | `app/src/main/java/com/example/ui/screens/actions/ActionsTopBar.kt` | 137 | Phase 28.2 `TopAppBar` with tab-aware primary action (`add_reminder_button`, `add_note_button`, `add_task_button`, `clear_history_button`) and 48dp touch targets |
| `ActionsCategorySection.kt` | `app/src/main/java/com/example/ui/screens/actions/ActionsCategorySection.kt` | 116 | Compact horizontal scrollable chip row / adaptive 2-row filter bar with active reminder/timer counts |
| `TimerCard.kt` | `app/src/main/java/com/example/ui/screens/actions/TimerCard.kt` | 406 | `TimersSectionCard` + isolated leaf `TimerCard` collecting only its single `StateFlow<TimerDisplayState>` |
| `ReminderCard.kt` | `app/src/main/java/com/example/ui/screens/actions/ReminderCard.kt` | 350 | `RemindersListView` + `ReminderCard` rendering `AnnouncementDeliveryState` status badges (`Pending`, `Due`, `Notified`, `Spoken`, etc.) and adaptive 2-column layout |
| `ActionCard.kt` | `app/src/main/java/com/example/ui/screens/actions/ActionCard.kt` | 596 | `ActionsBannersSection` & `QuickToolsDashboardSection` (Timers, Instant Alarms, Search/Calendar, System Shortcuts, Instant Create) |
| `ActionsCompanionSection.kt` | `app/src/main/java/com/example/ui/screens/actions/ActionsCompanionSection.kt` | 851 | Proactive Companion settings, briefings, check-ins, quiet hours, and follow-up cards |
| `ActionsWorkspaceLists.kt` | `app/src/main/java/com/example/ui/screens/actions/ActionsWorkspaceLists.kt` | 545 | Adaptive lists/grids for Tasks, Notes (with search), and Action History |
| `ActionsScreen.kt` | `app/src/main/java/com/example/ui/screens/ActionsScreen.kt` | 424 | Top-level scaffold orchestrating tabs, banners, dialogs, and responsive `YuzinWindowSize` layouts |
| `ActionsDialogs.kt` | `app/src/main/java/com/example/ui/screens/ActionsDialogs.kt` | 735 | Bounded M3 dialogs (`YuzinBoundedDialog`); `CustomTimerDialog` now supports Minutes + Seconds + Label |
| `NotificationsSettingsScreen.kt` | `app/src/main/java/com/example/ui/screens/settings/NotificationsSettingsScreen.kt` | 315 | Added `notif_settings_spoken_timers_switch` bound to `YuzinViewModel.spokenTimersEnabled` |
| `YuzinDesignPrimitives.kt` | `app/src/main/java/com/example/ui/components/YuzinDesignPrimitives.kt` | 521 | Added `.semantics(mergeDescendants = true) {}` on `YuzinBadge` for TalkBack grouping and testability |
