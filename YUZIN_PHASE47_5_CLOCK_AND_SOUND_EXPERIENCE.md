# YUZIN PHASE 47.5 — CLOCK & SOUND EXPERIENCE

**Status:**
- Original bundled WAV resources, `YuzinSoundEngine`, tone preference persistence, notification channel bindings, and APK packaging: `VERIFIED`.
- Audible speaker playback, hardware vibration motor feel, and system Clock app handoff: `CONFIGURED_NOT_VERIFIED` (requires physical device).

## Original Bundled Audio Assets (`app/src/main/res/raw/`)
Synthesized cleanly via Python stdlib (`wave`, `struct`, `math`) — 100% original, zero copyrighted material, 22,050 Hz, 16-bit mono PCM WAV, peak-normalized at 0.76 to prevent clipping:

| Resource | Size | Format | Duration | Character |
| --- | --- | --- | --- | --- |
| `yuzin_reminder_chime.wav` | `63,988` bytes | 22050 Hz, 1ch, 16-bit | `1.45s` | Warm ascending 3-note chime (C5–E5–G5) |
| `yuzin_reminder_soft.wav` | `46,348` bytes | 22050 Hz, 1ch, 16-bit | `1.05s` | Gentle marimba-like double pulse (A4–D5) |
| `yuzin_alarm_tune.wav` | `158,804` bytes | 22050 Hz, 1ch, 16-bit | `3.60s` | Melodic rising alarm loop (G4–B4–D5–G5 / B4–D5–G5–A5) |
| `yuzin_alarm_classic.wav` | `123,522` bytes | 22050 Hz, 1ch, 16-bit | `2.80s` | Crisp twin-tone bell cadence |

All 4 files were verified present inside `app/build/outputs/apk/debug/app-debug.apk`. Pre-existing `res/raw/hello.wav`, `res/raw/videoplayback.mp4`, and `res/raw/firebase_common_keep.xml` were preserved untouched.

## `YuzinSoundEngine` (`app/src/main/java/com/example/domain/proactive/YuzinSoundEngine.kt`)
- **Single Centralized Engine:** No duplicate audio or clock databases created; preferences persist in `yuzin_clock_sound_prefs_v1` (`SharedPreferences`) keeping Room DB at v16.
- **Selectable Tones:**
  - `ReminderTone`: `CHIME` (default), `SOFT`, `SYSTEM`, `SILENT`.
  - `AlarmTone`: `YUZIN_TUNE` (default), `CLASSIC_BELL`, `SYSTEM`, `SILENT`.
- **Controls:** `reminderSoundEnabled`, `alarmSoundEnabled`, `vibrationEnabled`.
- **Audio Attributes:** `USAGE_NOTIFICATION_EVENT` for reminders; `USAGE_ALARM` for alarms/timers/alarm previews.
- **Safety & Reliability:**
  - Respects Android DND (`INTERRUPTION_FILTER_NONE` for alarms, notification DND for reminders) and ringer mode.
  - Prevents duplicate overlapping playback for the same reminder/timer target.
  - Loops alarms with a 90s auto-stop safety timeout (previews auto-stop at 4s).
  - Exposes `activeRinging: StateFlow<ActiveRingState?>` for live UI controls.
  - `stopActiveAlert(context)` is synchronized, releases `MediaPlayer`, cancels vibration, and is idempotent.

## Sound-Bound Notification Channels (`ProactiveManager.kt`)
Legacy channel constants (`CHANNEL_REMINDERS`, `CHANNEL_TIMERS`) remain intact for backward compatibility and system-tone selection. New Android 8+ immutable sound-bound channels:
- `yuzin_reminders_v2_chime` (`USAGE_NOTIFICATION_EVENT`, `yuzin_reminder_chime.wav`)
- `yuzin_reminders_v2_soft` (`USAGE_NOTIFICATION_EVENT`, `yuzin_reminder_soft.wav`)
- `yuzin_reminders_v2_silent` (silent sound)
- `yuzin_timers_v2_alarm` (`USAGE_ALARM`, `yuzin_alarm_tune.wav`)
- `yuzin_timers_v2_classic` (`USAGE_ALARM`, `yuzin_alarm_classic.wav`)
- `yuzin_timers_v2_silent` (silent sound)

## Verification
- Verified resource existence, URI resolution, preference persistence, channel mapping, channel creation, silent preview handling, and idempotent stop in `YuzinPhase47_5RecoveryTest` (14/14 passed).
- Verified all 4 WAV entries packaged inside the fresh debug APK.
