# YUZIN Phase 43 — APK Verification & External Limitations

## Fresh Signed Debug APK Verification
- Build command: `./gradlew :app:assembleDebug --no-daemon` (`BUILD SUCCESSFUL in 24s`)
- Package ID: `com.aistudio.yuzin.kmzrt`
- `versionCode`: `1` | `versionName`: `1.0`
- `minSdkVersion`: `24` | `targetSdkVersion`: `36` | `compileSdkVersion`: `36`
- Signature: **APK Signature Scheme v2 verified (`true`)** (`CN=Android Debug, O=Android, C=US`)
- Signer cert SHA-256: `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- File size (all 3 paths): `34,458,990` bytes
- Identical SHA-256 across all 3 paths:
  - `app/build/outputs/apk/debug/app-debug.apk`: `a026c3e57fef858b4ab0867771292d886b647776eecdc5616b0a77926a625c42`
  - `app/build/outputs/apk/debug/yuzin-debug.apk`: `a026c3e57fef858b4ab0867771292d886b647776eecdc5616b0a77926a625c42`
  - `./yuzin-debug.apk`: `a026c3e57fef858b4ab0867771292d886b647776eecdc5616b0a77926a625c42`

## External & Environment Limitations (Honest Disclosure)
1. **Semantic Dense Embeddings:** `NOT_CONFIGURED` by default (zero paid embedding service added; no fake vectors). Retrieval operates truthfully in `KEYWORD_ONLY` RRF mode until a real provider is configured.
2. **Live Web Benchmarks:** Benchmarks run against isolated synthetic `DEV` / `HELD_OUT` fixtures only — not live external web queries.
3. **Physical Device / Emulator Verification:** Container has no Android Emulator or ADB; visual layout, touch interactions, talkback, mic, TTS, and alarm behavior remain to be verified on a physical device.
4. **Optional Backend Wheels:** Container Python lacks `fastapi`, `uvicorn`, `firebase_admin`, and `httpx`, leaving 7/33 backend integration test files blocked on environment wheels rather than code defects.
