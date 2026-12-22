# Yuzin Phase 49 — APK Verification & Synchronization Report

**Build Command:** `./gradlew :app:assembleDebug --console=plain` (`BUILD SUCCESSFUL` in 8s)
**Artifact Type:** **DEBUG APK** (NOT a production release APK; `my-upload-key.jks` absent)

## Package Metadata (`aapt2 dump badging`)
- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **Version:** `versionName='1.0'`, `versionCode='1'`
- **SDK Levels:** `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'`
- **Permissions:** `INTERNET`, `RECORD_AUDIO`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `SET_ALARM`, `READ_CALENDAR`, `READ_CONTACTS`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`

## Signature (`apksigner verify --print-certs`)
- **Scheme:** V2 Signer
- **DN:** `CN=Android Debug, O=Android, C=US`
- **Cert SHA-256:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **Cert SHA-1:** `61820c687f6072e60e6287fb2db80bf7fd2d38bb`

## Three-Way Synchronization (`THREE_WAY_SYNC=True`)
| Path | Size (bytes) | SHA-256 |
| --- | ---: | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `35,635,038` | `de1b0a1f2593ea40c462bbafd33478faba48d9acd56c2a2a402d2b7dbc012cd6` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `35,635,038` | `de1b0a1f2593ea40c462bbafd33478faba48d9acd56c2a2a402d2b7dbc012cd6` |
| `yuzin-debug.apk` | `35,635,038` | `de1b0a1f2593ea40c462bbafd33478faba48d9acd56c2a2a402d2b7dbc012cd6` |

## Embedded Audio Assets Verified
- `res/raw/hello.wav` (27,164 bytes)
- `res/raw/yuzin_reminder_chime.wav` (63,988 bytes)
- `res/raw/yuzin_reminder_soft.wav` (46,348 bytes)
- `res/raw/yuzin_alarm_tune.wav` (158,804 bytes)
- `res/raw/yuzin_alarm_classic.wav` (123,522 bytes)

## Secret Scan
- **Real secrets found:** `0`
- 4 synthetic/library regex matches documented and audited in `YUZIN_PHASE49_SECURITY_AND_RELEASE_REPORT.md` (`gsk_1234567890abcdef` x2 in `ModelOrchestrationCoordinator.kt`, `sk-1234567890abcdef1234` in `AdvancedReasoningEngine.kt`, `-----BEGIN PRIVATE KEY-----` PEM marker in bundled library).
