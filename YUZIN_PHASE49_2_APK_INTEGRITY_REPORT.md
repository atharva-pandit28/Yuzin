# Yuzin Phase 49.2 — Debug APK Integrity & 3-Way Parity Report

> **Important:** This artifact is a **DEBUG APK**, NOT a production-signed release build.

## Drift Detected & Resolved During Phase 49.2
During live inspection, Phase 49.2 detected 3-way drift between APK locations:
- `app/build/outputs/apk/debug/app-debug.apk`: `35,635,792` bytes (`6e918694...`, rebuilt/repacked at `10:02`)
- `app/build/outputs/apk/debug/yuzin-debug.apk`: `35,635,792` bytes (`5425ad0f...`, older Phase 49.1 copy)
- `./yuzin-debug.apk`: `33,024,378` bytes (`618c7308...`, stale root copy)

Both secondary locations were immediately re-synchronized from the canonical `app/build/outputs/apk/debug/app-debug.apk` and re-verified.

## Verified Post-Sync Parity (All 3 Locations Identical)
- **Size:** **`35,635,792` bytes**
- **SHA-256:** **`6e91869475ee0b78ac7c3cf7c91ae60724f2f9e087a3daa306d6c030111f07a7`**
  - `app/build/outputs/apk/debug/app-debug.apk`
  - `app/build/outputs/apk/debug/yuzin-debug.apk`
  - `./yuzin-debug.apk`
- **Package / Version (`aapt2`):** `com.aistudio.yuzin.kmzrt`, `versionCode=1`, `versionName=1.0`, `minSdkVersion=24`, `targetSdkVersion=36`, `compileSdkVersion=36`.
- **Signature (`apksigner`):** V2 verified (`CN=Android Debug, O=Android, C=US`), SHA-1 `61820c687f6072e60e6287fb2db80bf7fd2d38bb` (matches `app/google-services.json`), SHA-256 `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`.
- **Bundled Sound Assets:** 5 WAV files (`hello.wav`, `yuzin_alarm_classic.wav`, `yuzin_alarm_tune.wav`, `yuzin_reminder_chime.wav`, `yuzin_reminder_soft.wav`).
- **DEX Secret Scan (20 DEX files):** `0` real secrets (`AIza`: 0; `gsk_`: 2 synthetic test fixtures; `sk-`: 1 synthetic test fixture; `PEM_KEY`: 1 third-party library marker).
