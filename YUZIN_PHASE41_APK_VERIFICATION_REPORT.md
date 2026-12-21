# Yuzin Phase 41 — APK Verification Report

## Build Artifacts
All three APK outputs exist and match byte-for-byte:
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/debug/yuzin-debug.apk`
- `./yuzin-debug.apk`

## Verification Details
- **Size:** `34,573,013` bytes
- **SHA-256 (all 3 identical):** `f1164e0c7776928277e9b5e84141b7f65a8e8c60624f2d5a9204ab5b64e4a80b`
- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **Version:** `versionName='1.0'`, `versionCode='1'`
- **SDK Levels:** `minSdkVersion=24`, `targetSdkVersion=36`, `compileSdkVersion=36`
- **Signature (`apksigner`):** Verified using APK Signature Scheme v2 (`CN=Android Debug, O=Android, C=US`, SHA-256 cert digest `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`)
- **Build Command:** `./gradlew assembleDebug --max-workers=1 -Dorg.gradle.parallel=false` (exit 0)
