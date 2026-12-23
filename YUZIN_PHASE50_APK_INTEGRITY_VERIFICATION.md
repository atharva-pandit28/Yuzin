# YUZIN PHASE 50 — APK INTEGRITY VERIFICATION

## 1. Canonical Build & 3-Way Synchronization (Phase 50.1)

The stale root `yuzin-debug.apk` (`33,024,378` bytes) was overwritten and the missing secondary path was created by copying directly from the freshly built canonical APK (`2026-12-23 10:57:23 UTC`). Every Android source file was verified older than the canonical APK (`Source files newer than APK: []`).

| Path | Size (Bytes) | Modified (UTC) | SHA-256 |
|---|---:|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `34,680,437` | `2026-12-23 10:57:23` | `a926e1a324507e2eb0bce44f0110ff65865324b31fc86482d29883bdf375ae9d` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `34,680,437` | `2026-12-23 10:57:23` | `a926e1a324507e2eb0bce44f0110ff65865324b31fc86482d29883bdf375ae9d` |
| `./yuzin-debug.apk` | `34,680,437` | `2026-12-23 10:57:23` | `a926e1a324507e2eb0bce44f0110ff65865324b31fc86482d29883bdf375ae9d` |

**3-Way Hash Parity:** **EXACT MATCH (`PASS`)**.

## 2. Badging & Package Metadata (`aapt2 dump badging`, build-tools `37.0.0`)

- **Package Name:** `com.aistudio.yuzin.kmzrt`
- **versionCode:** `1`
- **versionName:** `1.0`
- **minSdkVersion:** `24`
- **targetSdkVersion:** `36`
- **compileSdkVersion:** `36` (`platformBuildVersionName='16'`)
- **Room Database Version (Source):** `16` (`AppDatabase.kt:63`)
- **Declared Permissions:** `INTERNET`, `RECORD_AUDIO`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `SET_ALARM`, `READ_CALENDAR`, `READ_CONTACTS`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`

## 3. Signature Verification (`apksigner verify --verbose --print-certs`)

- **Verification:** `Verifies` (V2 APK Signature Scheme: `true`; V1/V3/V4: `false`; Signers: `1`)
- **DN:** `CN=Android Debug, O=Android, C=US` (`RSA 2048`)
- **SHA-256 Digest:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **SHA-1 Digest:** `61820c687f6072e60e6287fb2db80bf7fd2d38bb`
- **`app/google-services.json` Match:** `GS_PACKAGE: com.aistudio.yuzin.kmzrt`, `GS_SHA1_CERTS: ['61820c687f6072e60e6287fb2db80bf7fd2d38bb']` — **EXACT MATCH**.

## 4. Archive Contents, Audio Assets & Phase 50 DEX Markers

- **ZIP Entries:** `684`
- **DEX Files:** `20` (`classes.dex` .. `classes20.dex`)
- **Bundled WAV Audio Assets (`5 / 5` present):**
  - `res/raw/hello.wav`
  - `res/raw/yuzin_alarm_classic.wav`
  - `res/raw/yuzin_alarm_tune.wav`
  - `res/raw/yuzin_reminder_chime.wav`
  - `res/raw/yuzin_reminder_soft.wav`
- **Phase 50 Class Markers Inside DEX (`7 / 7` present):**
  - `IntelligenceHealthPhase50Card` — `True`
  - `ContinuousKnowledgeEvolutionEngine` — `True`
  - `AdaptiveLearningEngine` — `True`
  - `AdvancedTeacherCouncilCoordinator` — `True`
  - `LongRunningContextEvolutionEngine` — `True`
  - `ControlledModelEvolutionEngine` — `True`
  - `IntelligenceObservabilityHub` — `True`
