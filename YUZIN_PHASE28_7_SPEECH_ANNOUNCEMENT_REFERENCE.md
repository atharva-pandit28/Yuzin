# Yuzin Phase 28.7 — Spoken Timer & Reminder Announcement Reference

---

## 1. End-to-End Announcement Lifecycle

1. **Scheduling / Pending:**
   - Timers run anchored via `SystemClock.elapsedRealtime()` in `TimerCoordinator` and an Android `AlarmManager` alarm in `ProactiveManager.scheduleTimerAlarm`.
   - Reminders track announcement state in `Phase28_7StateStore` (`AnnouncementDeliveryState.PENDING`).
2. **Trigger & Honest Delivery Tracking:**
   - When due in background, `ReminderReceiver` posts high-priority Android notifications (`CHANNEL_TIMERS` / `CHANNEL_REMINDERS`) and updates `NOTIFICATION_DELIVERED` for reminders.
   - When active or recovered on foreground (`onAppForegrounded()` -> `checkDueAnnouncementsOnForeground()`), timers invoke atomic single-fire `claimTimerCompletionHandling(ownerId, timer.id, now)` so completion speech can execute **at most once** per run; due unannounced reminders transition to `DUE` and aggregate into a batch announcement when `>= 2` reminders are due together.
3. **Speech Eligibility Gate (`ProactiveManager`):**
   - `canSpeakReminderAnnouncement`: requires `spokenRemindersEnabled`, `reminderNotificationsEnabled`, `!globalNotificationsPaused`, outside Quiet Hours, and `NotificationManager` DND not suppressing speech (`INTERRUPTION_FILTER_NONE` / `ALARMS` / `PRIORITY`), plus `profile.spokenResponseEnabled`.
   - `canSpeakTimerAnnouncement`: requires per-owner `spokenTimersEnabled` (`Phase28_7StateStore`), `profile.spokenResponseEnabled`, `!globalNotificationsPaused`, outside Quiet Hours, and DND clear.
4. **Spoken Completion Truthfulness:**
   - `SPOKEN` (`markReminderSpoken` / `markTimerSpoken`) is recorded **exclusively** inside TTS `onDone` confirmation (`onSpokenCompleted`).
   - If TTS fails (`onError`), is preempted (`USER_VOICE_INPUT`), expires past TTL (`STALE_EXPIRED`), or TalkBack suppression is active, `SPOKEN` is **never** written.

---

## 2. Priority, Collision Avoidance & Preemption (`SpeechAnnouncementCoordinator`)

- **Priority Ordering:** `URGENT_REMINDER (100)` > `TIMER_COMPLETE (80)` > `STANDARD_REMINDER (60)`.
- **Voice & AI Safety:**
  - Defers (`MIC_LISTENING` / `AI_GENERATING`) while STT, Voice Overlay capture, wake word active capture, or AI response generation is running; dispatches once state returns cleanly to `Idle`.
  - Defers (`ACTIVE_TTS_SPEAKING` / `POST_TTS_SETTLE`) behind ongoing assistant TTS playback using a settle gap (`160ms` default) triggered on true `speaking: true -> false` transitions (safe even under frozen test clocks via `waitingForPostTtsSettle`).
- **Preemption:** `onUserSpeechOrMicPreempting` immediately calls `stopSpeechDispatcher()` and invokes `onCancelledOrExpired` if user sends a message or starts voice capture.
- **Immediate Entity Cancellation:** Completing, snoozing, dismissing, deleting a reminder, or pausing/resetting/cancelling/dismissing a timer calls `cancelMatchingTargetId(...)` to drop pending queue entries and stop active speech immediately.
- **Accessibility / TalkBack:** When `talkBackEnabledProvider()` returns `true`, defers briefly (`550ms` default settle window) or cancels cleanly if `suppressDuringTalkBackProvider` is enabled.
- **Chat Transcript Purity:** Expired timers **never** insert synthetic assistant messages into `ConversationMessage`.

---

## 3. Multilingual Copy Rules (`AnnouncementCopyBuilder`)

Supports English (`en`), Hindi (`hi`, Devanagari), and Romanized Hinglish (`hinglish`):
- **Timer Complete:**
  - EN: `"Time's up — your <label> timer is complete."`
  - HI: `"समय पूरा हो गया — आपका <label> टाइमर पूरा हो गया है।"`
  - HG: `"Time ho gaya — aapka <label> timer complete ho gaya hai."`
- **Single Due Reminder:** Delegates to `ProactiveManager.ConversationalReminderFormatter` (including contact call prompt phrasing when contact-linked).
- **Batch Due Reminders (`2` or `3+` items):** Produces concise natural spoken summaries naming top reminders without verbose enumeration (e.g., `"You have two reminders waiting: ..."` vs `"You have N reminders due right now, starting with ..."`).

---

## 4. Platform Behavior & Known Caveats

- **Background Process Execution:** Android OEM restrictions and background audio focus policies prevent reliable background `TextToSpeech` playback when the app is killed or backgrounded. Yuzin handles this honestly via exact/fallback `AlarmManager` notifications + foreground recovery (`checkDueAnnouncementsOnForeground`) within bounded TTL windows (`REMINDER_ANNOUNCEMENT_TTL_MS` / `TIMER_ANNOUNCEMENT_TTL_MS`).
- **TTS Engine Dependency for Hinglish:** Romanized Hinglish pronunciation quality depends on the installed device TTS voice/engine; neural cloud TTS and Android `en-IN`/`hi-IN` voices handle Hinglish best.
