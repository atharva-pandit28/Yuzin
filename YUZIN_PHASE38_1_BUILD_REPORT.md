# YUZIN PHASE 38.1 — BUILD & APK VERIFICATION REPORT

## 1. Gradle Build Result
- **Command:** `./gradlew assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
- **Outcome:** **Verified** (`BUILD SUCCESSFUL in 39s`, `39 actionable tasks: 3 executed, 36 up-to-date`)
- **Application Metadata (`aapt2 dump badging yuzin-debug.apk`):**
  - Package (`applicationId`): `com.aistudio.yuzin.kmzrt`
  - Namespace (`AppDatabase.kt` / `R`): `com.example`
  - Version Code / Name: `versionCode='1'`, `versionName='1.0'`
  - SDK Levels: `minSdkVersion='24'`, `compileSdkVersion='36'`, `targetSdkVersion='36'`
  - Manifest Permissions: `INTERNET`, `RECORD_AUDIO`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `SET_ALARM`, `READ_CALENDAR`, `READ_CONTACTS`

## 2. Identical Signed APK Outputs
All three APK targets contain byte-identical output (`33,907,151` bytes each):

| Output Path | Byte Size | SHA-256 Digest |
| :--- | :---: | :--- |
| `app/build/outputs/apk/debug/app-debug.apk` | 33,907,151 | `5a972f08d2f42b86dec2236f6cb50d4cce1d67a85f3cd38711ccaeb08776233e` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | 33,907,151 | `5a972f08d2f42b86dec2236f6cb50d4cce1d67a85f3cd38711ccaeb08776233e` |
| `./yuzin-debug.apk` | 33,907,151 | `5a972f08d2f42b86dec2236f6cb50d4cce1d67a85f3cd38711ccaeb08776233e` |

## 3. Signing & DEX Bytecode Hygiene Verification
- **Signing Tool:** `/opt/android/sdk/build-tools/36.0.0/apksigner verify --verbose yuzin-debug.apk`
  - `Verifies` (PASSED)
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Number of signers: 1`
- **Bytecode Inspection (`20` `.dex` archives inside `yuzin-debug.apk`):**
  - `OPENAI_API_KEY`: `0` matches
  - `ANTHROPIC_API_KEY`: `0` matches
  - `GROQ_API_KEY`: `0` matches
  - `sk-proj-`: `0` matches
  - `sk-ant-`: `0` matches
  - `gsk_`: `5` matches (all attributable to redaction regex literals and Phase 36's in-app synthetic redaction self-test literal `gsk_1234567890abcdef` inside `ModelOrchestrationCoordinator.kt`; zero real keys)
