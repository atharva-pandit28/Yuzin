# Yuzin Phase 40 — Security & Privacy Report

## 1. Owner Isolation
- Every Room reminder lookup/update in `ReminderReceiver.kt` checks `reminder.ownerId == activeOwner`.
- `Phase28_7StateStore` namespaces all reminder records, timer records, spoken preferences, lock-screen privacy preferences, and telemetry under `normalizeOwner(ownerId)` keys.
- Verified by `YuzinPhase40VoiceRemindersReliabilityTest` Test `03` (owner B reminder remained untouched and owner B records stayed empty during owner A recovery).

## 2. Lock-Screen & Diagnostics PII Redaction
- Lock-screen redaction defaults to **ON** (`true`).
- Notifications use `VISIBILITY_PRIVATE` with redacted `publicVersion`; locked TTS announcements use generic phrasing (`formatLockedGeneric`) with zero titles/contacts/phone numbers.
- `SafeDiagnostics` and `VoiceRemindersDiagnosticsCard` exclude reminder titles, contact names, and phone numbers (verified by Test `09`).

## 3. Component Exposure & Permissions
- `ReminderReceiver`: `android:exported="false"`.
- `ReminderRecoveryJobService`: `android:exported="false"`, guarded by `android.permission.BIND_JOB_SERVICE`.
- `BootAndTimeReceiver`: `android:exported="true"` solely for OS boot/time/package-replace intents.
- Permissions in merged APK verified via `aapt2 dump badging`: `INTERNET`, `RECORD_AUDIO`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `SET_ALARM`, `READ_CALENDAR`, `READ_CONTACTS`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `USE_BIOMETRIC`, `USE_FINGERPRINT`, `READ_GSERVICES`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. No broad storage or `USE_EXACT_ALARM` permissions.

## 4. Secrets & Forbidden Capabilities Scan
- `AIza` / `sk-` / `gsk_` scan of `app/src/main` and `backend/app`: zero real secrets (only 5 synthetic test/eval redaction/mock fixtures in `MemoryEvaluationAdapter.kt`, `teacher_council/evaluation.py`, `evaluation/runner.py`, and `evaluation/reliability.py`).
- Zero Gemini Live or paid voice/subscription features introduced.
