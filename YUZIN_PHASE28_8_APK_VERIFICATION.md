# YUZIN PHASE 28.8 — APK BUILD & SIGNING VERIFICATION

## 1. Fresh Build Details

- **Build Command:**
  `gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
- **Gradle Outcome:** `BUILD SUCCESSFUL in 37s` (assembled strictly after the final production-code edit and final test verification pass).
- **Copy Commands Executed After Fresh Build:**
  - `cp -f app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/debug/yuzin-debug.apk`
  - `cp -f app/build/outputs/apk/debug/app-debug.apk yuzin-debug.apk`

---

## 2. Output Artifacts & Byte-Identity Check

| Artifact Path | Timestamp (UTC) | Size (Bytes) | SHA-256 Digest |
|---|---|---:|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `2026-12-07 07:34:27.930500466 +0000` | `32,287,039` | `57ce4257d561a288cf866807ac5dd19a46adb399780986cca40a188279a8c700` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `2026-12-07 07:34:28.258049719 +0000` | `32,287,039` | `57ce4257d561a288cf866807ac5dd19a46adb399780986cca40a188279a8c700` |
| `yuzin-debug.apk` | `2026-12-07 07:34:28.281773689 +0000` | `32,287,039` | `57ce4257d561a288cf866807ac5dd19a46adb399780986cca40a188279a8c700` |

- **`cmp -s app/build/outputs/apk/debug/yuzin-debug.apk yuzin-debug.apk`:** Passed (`BYTE_IDENTICAL=true`).

---

## 3. Manifest & Signing Metadata (`aapt2` & `apksigner`)

- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **Version Code / Name:** `versionCode='1'` / `versionName='1.0'`
- **SDK Targets:** `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'` (Android 16)
- **Permissions Verified in Badging:** `android.permission.INTERNET`, `android.permission.RECORD_AUDIO`
- **APK Signing Verification (`apksigner verify --verbose --print-certs yuzin-debug.apk`):**
  - `Verifies`: **true**
  - APK Signature Scheme v2: **true**
  - Signer Count: `1`
  - Signer #1 DN: `CN=Android Debug, O=Android, C=US`
  - Certificate SHA-256: `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
  - Certificate SHA-1: `61820c687f6072e60e6287fb2db80bf7fd2d38bb`
  - Key Algorithm / Size: `RSA 2048-bit`
