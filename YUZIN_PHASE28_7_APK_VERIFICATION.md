# Yuzin Phase 28.7 — APK Build & Verification Report

**Build Timestamp:** 2026-12-05 12:52 UTC (04:52 PST)  
**Gradle Task:** `gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false` (`BUILD SUCCESSFUL in 46s`)

---

## 1. Output Artifacts & SHA-256 Verification

All three debug APK paths contain identical verified binaries (`33,194,801` bytes / `32 MB`):

| Path | Size (bytes) | SHA-256 |
|---|---:|---|
| `app/build/outputs/apk/debug/app-debug.apk` | 33,194,801 | `b03ea81378f6273481cf15c08a256a9ecb8ef81c9804b6280a78d6f792270e31` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | 33,194,801 | `b03ea81378f6273481cf15c08a256a9ecb8ef81c9804b6280a78d6f792270e31` |
| `./yuzin-debug.apk` | 33,194,801 | `b03ea81378f6273481cf15c08a256a9ecb8ef81c9804b6280a78d6f792270e31` |

---

## 2. Manifest & Badging Metadata (`aapt2 dump badging`)

- **Package:** `com.aistudio.yuzin.kmzrt`
- **Version:** `versionCode='1'`, `versionName='1.0'`
- **Application Label:** `Yuzin`
- **SDK Levels:** `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'`
- **Declared Permissions:**
  - `android.permission.INTERNET`
  - `android.permission.RECORD_AUDIO`
  - `android.permission.ACCESS_NETWORK_STATE`
  - `android.permission.VIBRATE`
  - `com.android.alarm.permission.SET_ALARM`
  - `android.permission.READ_CALENDAR`
  - `android.permission.READ_CONTACTS`
  - `android.permission.POST_NOTIFICATIONS`
  - `android.permission.RECEIVE_BOOT_COMPLETED`
  - `android.permission.SCHEDULE_EXACT_ALARM`
  - `android.permission.FOREGROUND_SERVICE`
  - `android.permission.FOREGROUND_SERVICE_MICROPHONE`
  - `android.permission.USE_BIOMETRIC`
  - `android.permission.USE_FINGERPRINT`

---

## 3. Signing Verification (`apksigner verify --verbose --print-certs`)

- **Verification Status:** **Verifies**
- **APK Signature Scheme v2:** `true` (v1: `false`, v3: `false`, v4: `false`)
- **Signer #1 Certificate DN:** `CN=Android Debug, O=Android, C=US`
- **Certificate SHA-256:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **Certificate SHA-1:** `61820c687f6072e60e6287fb2db80bf7fd2d38bb`
- **Key Algorithm / Size:** `RSA / 2048 bits`
