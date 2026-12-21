# Yuzin Phase 40 — APK Verification Report

## 1. Build Result
- Command: `./gradlew assembleDebug --max-workers=1 -Dorg.gradle.parallel=false`
- Result: **BUILD SUCCESSFUL in 1m 3s** (39 actionable tasks: 3 executed, 36 up-to-date).
- Includes both the `ReminderReceiver`/`ProactiveManager` stale-alarm fix and the `Phase28_7StateStore.safeEdit` (`NonCancellable + Dispatchers.IO`) deadlock fix.

## 2. Artifact Paths, Size & SHA-256
| Path | Size (bytes) | SHA-256 |
|---|---:|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `34167388` | `811f413b44e826ceabd7296f4d92bfc9c39a0ae5093c12151116be93dcf368c9` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `34167388` | `811f413b44e826ceabd7296f4d92bfc9c39a0ae5093c12151116be93dcf368c9` |
| `./yuzin-debug.apk` | `34167388` | `811f413b44e826ceabd7296f4d92bfc9c39a0ae5093c12151116be93dcf368c9` |

## 3. Signature Verification (`apksigner` from `build-tools/37.0.0`)
- `Verifies`: **true**
- `Verified using v1 scheme (JAR signing)`: `false`
- `Verified using v2 scheme (APK Signature Scheme v2)`: **true**
- `Verified using v3 scheme`: `false`
- `Number of signers`: `1`
- `V2 Signer DN`: `CN=Android Debug, O=Android, C=US`
- `V2 Signer cert SHA-256`: `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- `Key algorithm`: RSA 2048-bit

## 4. Badging & Manifest Check (`aapt2 dump badging`)
- `package`: `name='com.aistudio.yuzin.kmzrt' versionCode='1' versionName='1.0'`
- `minSdkVersion`: `24`
- `targetSdkVersion`: `36`
- `compileSdkVersion`: `36`
- `application-label`: `'Yuzin'`
- `output-metadata.json`: `version 3`, `applicationId: "com.aistudio.yuzin.kmzrt"`, `variantName: "debug"`, `minSdkVersionForDexing: 24`.
- Permissions: verified least-privilege (`POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `RECORD_AUDIO`, etc.; zero broad storage or `USE_EXACT_ALARM`).
