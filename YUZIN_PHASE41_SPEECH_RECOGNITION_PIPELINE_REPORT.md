# Yuzin Phase 41 — Speech Recognition Pipeline Report

## Hardening Applied (`SpeechRecognitionService.kt`)
- Added `lastErrorMessage` and `voicePipelineHealthStatus` (`CONFIGURED`, `AVAILABLE`, `UNAVAILABLE`, `FAILED`) to `VoiceDiagnosticsTelemetry`.
- Added `scheduleAutoResetToIdle(sessionId)` in `processingTimeoutRunnable` so processing timeouts cleanly recover back to `Idle` instead of leaving the UI stuck in `ERROR`.
- Fixed `refreshDiagnosticsTelemetry` precedence so missing `RECORD_AUDIO` permission truthfully reports `recognizerInitStatus = "PERMISSION_DENIED"` and `voicePipelineHealthStatus = "UNAVAILABLE"` even when a speech service package is installed.
- Updated `recordFailureTelemetry` to capture human-readable safe error descriptions (`errorCodeToUserMessage`) and accurate `UNAVAILABLE`/`FAILED` health status.
- Preserved duplicate callback suppression, session ID staleness guards, cancel/stop lifecycle cleanup, and foreground↔wake mic coordination in `YuzinViewModel`.

## Verification
- Automated Robolectric tests pass for processing timeout auto-reset, permission denial telemetry, and existing voice pipeline / wake / overlay regressions.
- Real microphone capture, acoustic noise handling, and vendor recognizer quirks require physical-device verification.
