# Yuzin Phase 42: APK Verification & External Limitations

## Fresh Signed Debug APK Verification
- **Build Command:** `./gradlew :app:assembleDebug --no-daemon` — `BUILD SUCCESSFUL in 27s` (3 executed, 36 up-to-date).
- **Verified Paths (identical size & SHA-256):**
  - `app/build/outputs/apk/debug/app-debug.apk`
  - `app/build/outputs/apk/debug/yuzin-debug.apk`
  - `./yuzin-debug.apk`
- **File Size:** `34,305,207` bytes (~32.7 MiB)
- **SHA-256:** `948bca64e0ba9277d1cec9722f9b37e11c3bf660ff4c26ee2fbcfd4077bfaec8`
- **Badging (`aapt2` 37.0.0):**
  - `package: name='com.aistudio.yuzin.kmzrt'`
  - `versionCode='1'`, `versionName='1.0'`
  - `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'`
- **Signature (`apksigner` 37.0.0):**
  - `Verifies: true`
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - Signer: `CN=Android Debug, O=Android, C=US`
  - Cert SHA-256: `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`

## External Environment Limitations (Honest Disclosure)
- **No Android Emulator / ADB:** Physical-device UI rendering, `SpeechRecognizer` mic capture, `TextToSpeechService` audio output, Bluetooth routing, lock-screen redaction, and Doze/exact-alarm delivery cannot be executed in this container.
- **No External Calendar OAuth:** `externalCalendarConnected = false`; daily planning uses real local reminders and user-provided time windows only.
- **No Live Cloud Credentials in Container:** Backend `fastapi`/`uvicorn`/`firebase_admin`/`httpx` wheels are absent; live Gemini/Firestore round-trips require deployment/device credentials.
