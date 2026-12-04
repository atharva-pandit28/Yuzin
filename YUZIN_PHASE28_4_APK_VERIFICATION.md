# YUZIN PHASE 28.4 — APK VERIFICATION REPORT

**Phase:** 28.4 — ChatScreen & Composer Redesign  
**Build Command:** `gradle :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`  
**Build Outcome:** `BUILD SUCCESSFUL in 28s` (`39 actionable tasks: 3 executed, 36 up-to-date`)  

---

## 1. Debug APK Artifacts & Integrity

| Artifact | Path | Size (Bytes) | SHA-256 |
| --- | --- | ---: | --- |
| Primary Gradle Output | `app/build/outputs/apk/debug/app-debug.apk` | `32,253,403` | `28c06fa13ad022015327f60946e9c5861e0cdeacd191594222de2a6028a03f97` |
| Phase Verification Alias | `app/build/outputs/apk/debug/yuzin-debug.apk` | `32,253,403` | `28c06fa13ad022015327f60946e9c5861e0cdeacd191594222de2a6028a03f97` |

Both APKs are byte-identical (`28c06fa13ad022015327f60946e9c5861e0cdeacd191594222de2a6028a03f97`).

---

## 2. `aapt2 dump badging` Inspection

Tool: `/opt/android/sdk/build-tools/36.0.0/aapt2`

- **Package Name (`applicationId`):** `com.aistudio.yuzin.kmzrt`
- **Version:** `versionCode='1'`, `versionName='1.0'`
- **Application Label:** `Yuzin`
- **Launchable Activity:** `com.example.MainActivity`
- **SDK Targets:** `minSdkVersion:'24'`, `targetSdkVersion:'36'`, `compileSdkVersion='36'` (`platformBuildVersionName='16'`)
- **Native ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`
- **Hardware Features:** `android.hardware.faketouch`, `android.hardware.microphone`
- **Declared Permissions:**
  - `android.permission.INTERNET`
  - `android.permission.RECORD_AUDIO`
  - `android.permission.ACCESS_NETWORK_STATE`
  - `android.permission.VIBRATE`
  - `com.android.alarm.permission.SET_ALARM`
  - `android.permission.READ_CALENDAR`
  - `android.permission.READ_CONTACTS`
  - `android.permission.POST_NOTIFICATIONS`
  - `android.permission.RECEIVE_BOOT_COMPLETED`
  - `android.permission.SCHEDULE_EXACT_ALARM`
  - `android.permission.FOREGROUND_SERVICE`
  - `android.permission.FOREGROUND_SERVICE_MICROPHONE`
  - `android.permission.USE_BIOMETRIC`
  - `android.permission.USE_FINGERPRINT`
  - `com.google.android.providers.gsf.permission.READ_GSERVICES`
  - `com.aistudio.yuzin.kmzrt.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`

---

## 3. `apksigner verify` Inspection

Tool: `/opt/android/sdk/build-tools/36.0.0/apksigner`

- **Result:** `Verifies`
- **v1 scheme (JAR signing):** `false`
- **v2 scheme (APK Signature Scheme v2):** `true`
- **v3 scheme (APK Signature Scheme v3):** `false`
- **v3.1 scheme (APK Signature Scheme v3.1):** `false`
- **v4 scheme (APK Signature Scheme v4):** `false`
- **Number of signers:** `1`

---

## 4. Environment / Device Gap Note

In this cloud build environment, no ADB-connected Android Emulator or physical handset is accessible to the agent, so interactive manual installation and live runtime hardware probing on-device are outside verification scope for this session.
