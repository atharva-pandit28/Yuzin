# YUZIN PHASE 33 — DEBUG APK BUILD REPORT

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Build Command & Result

- **Command Executed:** `./gradlew assembleDebug --max-workers=1 -Dorg.gradle.parallel=false --console=plain`
- **Build Outcome:** **`BUILD SUCCESSFUL`** (`1m 2s`, `39 actionable tasks: 3 executed, 36 up-to-date`)
- **Gradle Daemon Cleanup:** `./gradlew --stop` executed cleanly post-build.

---

## 2. APK Artifact Verification & Checksums

| Artifact Path | Byte Size | SHA-256 Digest |
| :--- | :---: | :--- |
| `app/build/outputs/apk/debug/app-debug.apk` | `33,480,795` | `38903f62d6d2f93b36b3ae4601a68d8be03fd6c7245135530c4607ccceff17ab` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `33,480,795` | `38903f62d6d2f93b36b3ae4601a68d8be03fd6c7245135530c4607ccceff17ab` |
| `./yuzin-debug.apk` | `33,480,795` | `38903f62d6d2f93b36b3ae4601a68d8be03fd6c7245135530c4607ccceff17ab` |

All three Debug APK deliverables match byte-for-byte.

---

## 3. Package & Signature Verification (`aapt2` & `apksigner`)

- **Tooling Used:** `/opt/android/sdk/build-tools/36.0.0/aapt2` & `apksigner`
- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **Version:** `versionCode='1'`, `versionName='1.0'`
- **SDK Targets:** `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'`
- **Declared Permissions Verified:**
  - `android.permission.INTERNET`
  - `android.permission.RECORD_AUDIO`
  - `android.permission.ACCESS_NETWORK_STATE`
  - `android.permission.VIBRATE`
  - `com.android.alarm.permission.SET_ALARM`
  - `android.permission.READ_CALENDAR`
  - `android.permission.READ_CONTACTS`
  - `android.permission.POST_NOTIFICATIONS`
  - `android.permission.RECEIVE_BOOT_COMPLETED`
- **Debug Signing Certificate (`apksigner verify --print-certs`):**
  - `Signer #1 certificate DN: CN=Android Debug, O=Android, C=US`
  - `SHA-256: 939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
  - Verification Status: **PASSED**.
