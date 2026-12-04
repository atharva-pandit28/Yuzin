# YUZIN PHASE 28.5 — APK VERIFICATION REPORT

**Build Command:**
```bash
gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
```

---

## 1. Artifact Identity & Integrity

| Artifact Path | Exact Byte Size | SHA-256 Digest |
| :--- | :---: | :--- |
| `app/build/outputs/apk/debug/app-debug.apk` | `33,542,271` bytes | `2deff09d18c47ba64db934ec35213406df2d4c16bd2f440c71b1e0a81328198a` |
| `yuzin-debug.apk` | `33,542,271` bytes | `2deff09d18c47ba64db934ec35213406df2d4c16bd2f440c71b1e0a81328198a` |

Byte-for-byte identity confirmed (`cmp` / matching SHA-256).

---

## 2. `aapt2 dump badging yuzin-debug.apk` Summary

- **Package Name:** `com.aistudio.yuzin.kmzrt`
- **Version:** `versionCode='1'` `versionName='1.0'`
- **Application Label:** `Yuzin`
- **SDK Levels:** `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'`
- **Permissions Verified Intact:** `RECORD_AUDIO`, `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `SET_ALARM`, `READ_CALENDAR`, `READ_CONTACTS`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `USE_BIOMETRIC`, `USE_FINGERPRINT`

---

## 3. `apksigner verify --verbose yuzin-debug.apk` Summary

- **Verifies:** `true` (`Verifies`)
- **APK Signature Scheme v2:** `true`
- **Number of signers:** `1`
