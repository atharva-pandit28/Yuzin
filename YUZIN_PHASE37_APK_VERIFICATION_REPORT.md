# YUZIN PHASE 37: DEBUG APK VERIFICATION REPORT

**Build Timestamp:** 2026-12-14  
**Gradle Task:** `./gradlew assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false` -> `BUILD SUCCESSFUL in 39s`

---

## 1. Artifact Identity & Integrity

All three required output locations are byte-identical:

| Artifact Path | Exact Byte Size | SHA-256 Digest |
|---|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `34,146,814 bytes` | `3449f4421b659238563f9b264d976697f3e8539f3f737aa5a61e4907853805c1` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `34,146,814 bytes` | `3449f4421b659238563f9b264d976697f3e8539f3f737aa5a61e4907853805c1` |
| `./yuzin-debug.apk` | `34,146,814 bytes` | `3449f4421b659238563f9b264d976697f3e8539f3f737aa5a61e4907853805c1` |

Archive inspection:
- **Total ZIP entries:** `679`
- **DEX files:** `20`

---

## 2. Manifest, Package & Signing Verification (`aapt2` & `apksigner`)

- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **App Label:** `Yuzin`
- **Version:** `versionCode='1'`, `versionName='1.0'`
- **SDK Levels:** `minSdkVersion=24`, `targetSdkVersion=36`, `compileSdkVersion=36`
- **Signing Verification (`apksigner verify --verbose`):**
  - `Verifies` (APK Signature Scheme v2: `true`)
  - Signer #1 DN: `CN=Android Debug, O=Android, C=US`
  - Signer #1 Certificate SHA-256: `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
  - Key Algorithm: `RSA 2048-bit`
- **Manifest Permissions Preserved (zero new invasive permissions added):**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `RECORD_AUDIO`, `VIBRATE`, `SET_ALARM`, `READ_CALENDAR`, `READ_CONTACTS`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `USE_BIOMETRIC`, `USE_FINGERPRINT`, `READ_GSERVICES`, `com.aistudio.yuzin.kmzrt.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
- **Hardcoded Key / Secret Scan:** `0` matches for `gsk_*` or `sk-*` across all 20 DEX files.
