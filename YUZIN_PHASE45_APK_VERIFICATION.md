# Yuzin Phase 45 — APK Verification

## Build Command
`./gradlew :app:assembleDebug --no-daemon` -> `BUILD SUCCESSFUL in 29s`.

## Synchronized Artifact Paths
1. `app/build/outputs/apk/debug/app-debug.apk`
2. `app/build/outputs/apk/debug/yuzin-debug.apk`
3. `yuzin-debug.apk`

## Verified Metadata (`aapt2 dump badging`)
- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **versionCode:** `1`
- **versionName:** `1.0`
- **minSdkVersion:** `24`
- **targetSdkVersion:** `36`
- **compileSdkVersion:** `36`
- **Size:** `35,280,655` bytes (identical across all 3 paths)
- **SHA-256:** `d335ddfe600181f6158c6028e304d4063db699df3831621d22e2c6d937b97a0f` (identical across all 3 paths)

## Signature Verification (`apksigner verify --verbose --print-certs`)
- **Verifies:** `true`
- **v1 (JAR):** `false`
- **v2 (APK Signature Scheme v2):** `true`
- **Signers:** `1`
- **Certificate DN:** `CN=Android Debug, O=Android, C=US`
- **Cert SHA-256:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **Key:** RSA 2048-bit
