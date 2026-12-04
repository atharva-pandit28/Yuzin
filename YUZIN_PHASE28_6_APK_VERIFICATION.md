# YUZIN PHASE 28.6 — APK BUILD & SIGNATURE VERIFICATION

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`)  
**Phase:** 28.6  
**Verification Date:** 2026-12-04  
**Build Tooling:** Android SDK Build Tools `36.0.0`, Gradle `assembleDebug`

---

## 1. Gradle Build Verification

- **Command:** `gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
- **Outcome:** `BUILD SUCCESSFUL`

---

## 2. APK Artifact Locations & Integrity

All three APK outputs match byte-for-byte with identical SHA-256 digests:

| Artifact Path | Byte Size | SHA-256 Digest |
|---|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `33,519,985` | `96cdd7e12121dd039b92cb7adcd72ba9febb849931d9ac9ff09ec4f9009dd40e` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `33,519,985` | `96cdd7e12121dd039b92cb7adcd72ba9febb849931d9ac9ff09ec4f9009dd40e` |
| `yuzin-debug.apk` (workspace root) | `33,519,985` | `96cdd7e12121dd039b92cb7adcd72ba9febb849931d9ac9ff09ec4f9009dd40e` |

---

## 3. Package Manifest & SDK Badging (`aapt2 dump badging`)

- **Package Name:** `com.aistudio.yuzin.kmzrt`
- **Version Code:** `1`
- **Version Name:** `1.0`
- **Application Label:** `Yuzin`
- **minSdkVersion:** `24`
- **targetSdkVersion:** `36`
- **compileSdkVersion:** `36`

---

## 4. APK Signature Verification (`apksigner verify --verbose --print-certs`)

- **Verification Result:** `Verifies`
- **APK Signature Scheme v2:** `true`
- **Number of Signers:** `1`
- **Signer #1 Certificate DN:** `CN=Android Debug, O=Android, C=US`
- **Signer #1 Certificate SHA-256:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **Signer #1 Key Algorithm / Size:** `RSA 2048 bits`
