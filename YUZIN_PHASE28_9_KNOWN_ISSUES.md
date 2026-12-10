# YUZIN PHASE 28.9 — KNOWN ISSUES, LIMITATIONS & VERIFICATION BOUNDARIES

**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`, `versionCode = 1`, `versionName = "1.0"`)  
**Status:** All automated Phase 28.9 checks pass (`45/45` suites, `795/795` tests). The items below document verified environment boundaries, pre-existing non-blocking compiler warnings, and intentional pre-Phase-29 architecture boundaries.

---

## 1. Physical-Device Hardware & OS Behavior (Not Verifiable in Headless Sandbox)

Because this environment does not provide physical Android hardware, an interactive streaming ADB bridge, or live Google Play Services device sessions, the following runtime behaviors remain unverified on hardware and should be smoke-tested on a physical device prior to wide release:

1. **Microphone Hardware & Acoustic Echo Cancellation (`RECORD_AUDIO`):** End-to-end audio capture quality, device-specific AEC/NS hardware tuning, and continuous wake-word / active listening transitions under real ambient noise.
2. **Physical Audio Output Routing & Focus Ducking:** Speakerphone vs. wired headset vs. Bluetooth SCO/HFP routing switches and real-time audio focus ducking/pause coordination with third-party media apps.
3. **Soft Keyboard (`IME`) Animation Timing:** Real-device `WindowInsets.ime` frame synchronization when rapidly opening/dismissing the keyboard across portrait, landscape, and split-screen modes.
4. **Live Google Credential Manager & Firebase Auth Sheets:** Interactive account picker UI, credential token exchange, and Google Play integrity/App Check attestation against live Google servers.
5. **OEM Battery Optimization & Doze Scheduling:** Long-duration background timer/reminder wakeup reliability across OEM power managers (e.g., Pixel, Samsung One UI, Xiaomi MIUI) when the screen is off for extended periods.

---

## 2. Pre-Existing Non-Blocking Deprecation Warnings (Legacy Test Files)

All Phase 28.9 modified production files compile with zero deprecation warnings. Several earlier test suites contain pre-existing deprecation warnings that are non-blocking and out of Phase 28.9 scope to refactor:

- `YuzinAppLaunchTest.kt` and `YuzinPhase22CoreReliabilityTest.kt`: deprecated Robolectric `ShadowPackageManager.addResolveInfoForIntent` API usage.
- `YuzinPhase14HardeningTest.kt` and `YuzinPhase16AcceptanceAndDiagnosticsTest.kt`: deprecated `ShadowAlarmManager` field/parameter references and Room `SupportSQLiteOpenHelper.Callback` parameter naming (`db`).
- `YuzinPhase28_7ActionsTimerAnnouncementTest.kt`: deprecated single-argument `UtteranceProgressListener.onError(String)` override matching legacy Android framework callbacks.

---

## 3. Transient First-Run Hang Observed in Legacy `YuzinPhase14HardeningTest`

- **Observation:** During the initial batched execution of `YuzinPhase14HardeningTest` (`00:07–00:13`), a Gradle/Robolectric worker timed out after hitting the 6-minute command cap inside `runBlocking` while executing `call safety blocks dialer without contact verification and wake stop persists` (`YuzinPhase14HardeningTest.kt:503`), under `ShadowLooper` / paused main-looper contention alongside an orphaned Gradle worker process.
- **Resolution & Current State:** Terminating the stalled worker and running `gradle :app:testDebugUnitTest --tests com.example.YuzinPhase14HardeningTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false` completed cleanly in `33s` with **`8 / 8` passing**, `0` failures, and `0` skipped. No production code defect was found.

---

## 4. Intentional Pre-Phase-29 Unconfigured Cloud Backends

By explicit phase boundary rules, Phase 29 Intelligence Backend Modernization has **not** begun. Accordingly, optional remote intelligence providers remain cleanly decoupled and transparently report unconfigured/local-fallback states in Advanced Studio Diagnostics until Phase 29 or user credentials are provided:

- Semantic Embedding Provider (on-device deterministic fallback active until remote embeddings are enabled).
- External Teacher Council providers (OpenAI / Claude evaluations unconfigured unless keys are explicitly supplied).
- Cloud Neural TTS (`GOOGLE_CLOUD_TTS_API_KEY` optional; Android on-device `TextToSpeech` active as primary offline/default voice engine).
