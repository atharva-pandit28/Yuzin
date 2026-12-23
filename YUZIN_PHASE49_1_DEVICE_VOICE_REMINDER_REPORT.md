# Yuzin Phase 49.1 — Physical-Device Voice, Reminder & Alarm Report

## Evidence Separation
| Capability | Automated Robolectric SDK 36 | Physical Device |
|---|---|---|
| Voice pipeline, STT/TTS routing, audio focus, error taxonomy | `VERIFIED` (`YuzinPhase41VoiceIntelligenceTest` 12/12, `YuzinPhase40VoiceRemindersReliabilityTest` 9/9) | `BLOCKED` (no physical device/emulator accessible in container) |
| Reminders, timers, alarms, scheduling telemetry, recurrence | `VERIFIED` (`YuzinPhase42PersonalAssistantTest` 13/13, `YuzinPhase47_5RecoveryTest` 14/14, `YuzinActionTest` 12/12) | `BLOCKED` (requires physical device verification under Doze, screen-off, lock screen, and reboot) |
| Bundled WAV sound assets inside APK | `VERIFIED` (5 WAVs present: `hello.wav`, `yuzin_alarm_classic.wav`, `yuzin_alarm_tune.wav`, `yuzin_reminder_chime.wav`, `yuzin_reminder_soft.wav`) | `BLOCKED` (requires audible speaker/Bluetooth/earpiece QA) |

## Physical-Device Manual QA Checklist
1. Verify audible playback of alarm/reminder chimes on speaker, silent/DND behavior, and Bluetooth audio.
2. Schedule an exact reminder 2 minutes ahead with screen off and battery saver enabled; confirm notification + chime + spoken announcement.
3. Reboot device with a pending future reminder; confirm `RECEIVE_BOOT_COMPLETED` reschedules it.
4. Test EN / Hinglish / Hindi voice capture via microphone and confirm TTS playback completes cleanly without clipping.
