# Yuzin Phase 40 — Device Limitations Report

## 1. Container Verification Boundaries
This cloud build container has **no physical Android device, no Android Emulator, and no ADB**. Consequently, all Android runtime checks were performed via Gradle compilation, Robolectric SDK 36 JVM/Compose tests, `apksigner`, and `aapt2`.

## 2. Checks Requiring On-Device Verification Outside Container
1. **Real Reboot & AlarmManager Survival:** Verify `BOOT_COMPLETED` -> `ReminderReceiver`/`BootAndTimeReceiver` and persisted `ReminderRecoveryJobService` (`RECOVERY_JOB_ID = 40_001`) reschedule reminders accurately after a full power cycle.
2. **OEM Battery Management & Doze Mode:** Verify exact vs. inexact alarm delivery timing under Doze, App Standby Buckets, and vendor-specific background killers (Samsung, Xiaomi, OnePlus, Pixel).
3. **Hardware Audio, Muting & DND:** Verify `AudioManager.getStreamVolume(STREAM_MUSIC)`, `isStreamMute`, Do Not Disturb interruption filters, speakerphone vs. Bluetooth routing, and real Android TTS engine `onDone`/`onError` callbacks.
4. **Lock-Screen Keyguard & Notification Shade:** Verify `VISIBILITY_PRIVATE` + redacted `publicVersion` rendering on an actual locked screen and toggle behavior of `"Hide reminder details on lock screen"`.
5. **Android 12+ Exact Alarm Permission Toggle:** Verify real OS Settings round-trip when granting/revoking `SCHEDULE_EXACT_ALARM` (`Alarms & reminders`).
6. **Backend Optional Dependencies:** Run the 7 backend test modules requiring `httpx`, `fastapi`, and `firebase_admin` in a Python environment where those wheels are installed.
