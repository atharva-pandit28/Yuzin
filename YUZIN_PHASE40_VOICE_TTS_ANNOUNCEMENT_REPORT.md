# Yuzin Phase 40 — Voice & TTS Announcement Report

## 1. Truthful `SPOKEN` Guarantee
- `SpeechAnnouncementCoordinator` invokes `AnnouncementRequest.onSpokenCompleted` **strictly** upon TTS `onDone` confirmation (line 405).
- On TTS `onError`, preemption, or cancellation, the reminder is never marked `SPOKEN`. Instead it stays `DUE` / `NOTIFICATION_DELIVERED` and records `lastError` and playback telemetry (`TTS_ERROR_FALLBACK`).

## 2. Muted, DND & Fallback Guarantee
- `ProactiveManager.isMediaVolumeMuted` checks `isStreamMute(STREAM_MUSIC)`, `RINGER_MODE_SILENT`, and `streamVol <= 0` on real devices (while avoiding the Robolectric default-0 false positive when not explicitly muted/silent).
- When speech is suppressed by muted media volume (`MUTED_FALLBACK`), Do Not Disturb (`DND_FALLBACK`), or disabled speech settings (`NOTIFICATION_FALLBACK`), `YuzinViewModel.checkDueAnnouncementsOnForeground` records the fallback outcome in `Phase28_7StateStore` and posts a visual notification instead of claiming speech succeeded.
- Batch due reminder speech aggregates 2+ waiting reminders naturally via `AnnouncementCopyBuilder.buildBatchDueRemindersSpeech`, preserving `onDone`-strict completion for all batched reminders.

## 3. Concurrency & Priority Hardening
- Serializes behind active assistant TTS playback and holds while `SpeechRecognizer` mic capture is active, resuming on `Idle`.
- Prioritizes `URGENT_REMINDER` > `TIMER_COMPLETE` > `STANDARD_REMINDER`.
- `Phase28_7StateStore.safeEdit` runs DataStore mutations under `withContext(NonCancellable + Dispatchers.IO)` so callbacks triggered by TTS `onDone` persist cleanly even if the caller `ViewModel` clears concurrently.

## 4. Verified Evidence
- `YuzinPhase40VoiceRemindersReliabilityTest` Test `05`: passed (onDone `SPOKEN`, muted/error visual fallback).
- `YuzinPhase28_7ActionsTimerAnnouncementTest`: **26/26 passed** (including tests `10`–`20` covering mic hold, serialization, priority, preemption, `onError`, TTL expiry, TalkBack deferral, cancel/snooze queue removal, `onDone` transition, spoken toggle, and batch foreground recovery).
- `YuzinSpeechTest` (**9/9**), `YuzinVoicePipelineTest` (**10/10**), `YuzinWakeAndVoiceTest` (**8/8**) passed.
- Hardware speaker acoustics, Bluetooth audio routing, and real Android TTS engine startup latency require physical-device verification.
