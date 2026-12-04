# YUZIN PHASE 28.3.1 — DEBUG APK VERIFICATION REPORT

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`)  
**Build Command:** `gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`  
**Build Outcome:** `BUILD SUCCESSFUL` (`GRADLE_EXIT=0`, 17s)  
**Copy Command:** `cp -f app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/debug/yuzin-debug.apk`

---

## 1. File Artifacts & SHA-256 Parity Verification

Both APK files were produced strictly **after** all Phase 28.3.1 production edits and verified to be byte-identical:

| Artifact Path | Size (Bytes) | Modified Timestamp (UTC) | SHA-256 Checksum |
|---|---|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `42632355` | `2026-12-02 10:20:17.592892640 +0000` | `453119d3044ba1de842f5e69107d77528ad83839d510510e37b43f6b446fd5a8` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `42632355` | `2026-12-02 10:20:18.035985927 +0000` | `453119d3044ba1de842f5e69107d77528ad83839d510510e37b43f6b446fd5a8` |

---

## 2. Manifest & Badging Inspection (`aapt2 dump badging`)

Tool: `/opt/android/sdk/build-tools/36.0.0/aapt2`

- **Package Name:** `com.aistudio.yuzin.kmzrt`
- **Version Code / Name:** `versionCode='1'` / `versionName='1.0'`
- **SDK Metadata:** `minSdkVersion:'24'`, `targetSdkVersion:'36'`, `compileSdkVersion='36'` (`platformBuildVersionName='16'`)
- **Declared Permissions Observed:** `android.permission.INTERNET`, `android.permission.RECORD_AUDIO`

---

## 3. APK Signature Verification (`apksigner verify`)

Tool: `/opt/android/sdk/build-tools/36.0.0/apksigner`

- **Verification Result:** `Verifies`
- **Signature Schemes:** `APK Signature Scheme v2: true` (`v1`: `false`, `v3`: `false`, `v4`: `false`)
- **Number of Signers:** `1`
- **Signer #1 Certificate DN:** `CN=Android Debug, O=Android, C=US`
- **Signer #1 Certificate SHA-256 Digest:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **Signer #1 Public Key:** RSA `2048` bits (SHA-256 `4f55705a5032c873d75f9451a672a0fd518dba17687044713942a4f680232421`)
