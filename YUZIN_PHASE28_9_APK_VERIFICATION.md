# YUZIN PHASE 28.9 — APK BUILD & VERIFICATION REPORT

**Package ID:** `com.aistudio.yuzin.kmzrt`  
**Namespace:** `com.example`  
**Version Name:** `1.0` | **Version Code:** `1`  
**SDK Targets:** `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`

---

## 1. Fresh Post-Edit Debug APK Build

- **Final Production-Code Edit Timestamp:** `2026-12-07 07:59:11 UTC` (`AccountDialogs.kt`, epoch `1796630351`)
- **Build Command:**
  ```bash
  gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false \
    && cp app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/debug/yuzin-debug.apk \
    && cp app/build/outputs/apk/debug/app-debug.apk yuzin-debug.apk
  ```
- **Build Outcome:** `BUILD SUCCESSFUL in 1m 16s` (executed after all production edits and after all 45 JUnit/Robolectric regression test suites passed).

---

## 2. APK Artifact Paths, Sizes, Timestamps & SHA-256 Checksums

| Artifact Path | File Size (bytes) | Timestamp (UTC) | SHA-256 Digest |
|---|---:|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `33,220,804` | `2026-12-07 08:25:37.557198625 +0000` | `04bc8cc8ac7486f3df2c3c7a95c790fe66b3991f529337abe70f1d94d02040dd` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `33,220,804` | `2026-12-07 08:25:38.100661065 +0000` | `04bc8cc8ac7486f3df2c3c7a95c790fe66b3991f529337abe70f1d94d02040dd` |
| `yuzin-debug.apk` (project root) | `33,220,804` | `2026-12-07 08:25:38.125427965 +0000` | `04bc8cc8ac7486f3df2c3c7a95c790fe66b3991f529337abe70f1d94d02040dd` |

- **Byte-Identity Verification:** `cmp -s` across all three APK paths returned `BYTE_IDENTICAL_ALL_3=true`.
- **Copy Sequence Confirmation:** Both `app/build/outputs/apk/debug/yuzin-debug.apk` and root `yuzin-debug.apk` were copied exclusively after `:app:assembleDebug` completed cleanly (`&&` chained execution).

---

## 3. `aapt2 dump badging` Manifest & Metadata Verification

Executed via `/opt/android/sdk/build-tools/36.0.0/aapt2 dump badging app/build/outputs/apk/debug/yuzin-debug.apk`:

- **Package Metadata:** `package: name='com.aistudio.yuzin.kmzrt' versionCode='1' versionName='1.0'`
- **Platform / SDK Metadata:** `platformBuildVersionName='16'`, `platformBuildVersionCode='36'`, `compileSdkVersion='36'`, `minSdkVersion:'24'`, `targetSdkVersion:'36'`
- **Declared Manifest Permissions:**
  - `android.permission.INTERNET`
  - `android.permission.RECORD_AUDIO`
  - `android.permission.ACCESS_NETWORK_STATE`
  - `android.permission.VIBRATE`
  - `com.android.alarm.permission.SET_ALARM`
  - `android.permission.READ_CALENDAR`
  - `android.permission.READ_CONTACTS`

---

## 4. `apksigner` Cryptographic Signature Verification

Executed via `apksigner verify --verbose --print-certs yuzin-debug.apk`:

- **Verification Status:** `Verifies`
- **APK Signature Schemes:**
  - APK Signature Scheme v1 (JAR signing): `false`
  - APK Signature Scheme v2: `true`
  - APK Signature Scheme v3: `false`
  - APK Signature Scheme v4: `false`
- **Signing Certificate Details:**
  - **Signer #1 Certificate DN:** `CN=Android Debug, O=Android, C=US`
  - **Signer #1 SHA-256 Digest:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
  - **Signer #1 SHA-1 Digest:** `61820c687f6072e60e6287fb2db80bf7fd2d38bb`
  - **Signer #1 Key Algorithm:** `RSA` (`2048` bits)
