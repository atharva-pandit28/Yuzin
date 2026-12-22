# YUZIN PHASE 47.5 — APK VERIFICATION

**Build Command:** `./gradlew :app:assembleDebug --console=plain`
**Build Status:** `BUILD SUCCESSFUL in 6s` (39 actionable tasks: 3 executed — `dexBuilderDebug`, `mergeProjectDexDebug`, `packageDebug`; 36 up-to-date).
**Fresh Copy:** Copied freshly built `app/build/outputs/apk/debug/app-debug.apk` to `app/build/outputs/apk/debug/yuzin-debug.apk` and `./yuzin-debug.apk`.

## Synchronized Artifact Hashes & Sizes
| Artifact Path | Size (bytes) | SHA-256 |
| --- | ---: | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `35,186,346` | `cdb22022d1cd758e71a5303501a023d3e277fb0b1c4052015adf93af78308156` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `35,186,346` | `cdb22022d1cd758e71a5303501a023d3e277fb0b1c4052015adf93af78308156` |
| `./yuzin-debug.apk` | `35,186,346` | `cdb22022d1cd758e71a5303501a023d3e277fb0b1c4052015adf93af78308156` |

All three artifacts match identically. (Prior Phase 48 APK was `34,760,000` bytes; delta `+426,346` bytes reflects the 4 original WAV tones and Phase 47.5 Kotlin/Compose classes.)

## Badging & SDK Metadata (`aapt2 dump badging`)
- **Package ID:** `com.aistudio.yuzin.kmzrt`
- **Version Code:** `1`
- **Version Name:** `1.0`
- **minSdkVersion:** `24`
- **targetSdkVersion:** `36`
- **compileSdkVersion:** `36` (`platformBuildVersionName='16'`)
- **Room DB Version:** `16` (`app/src/main/java/com/example/data/local/AppDatabase.kt:63`, unchanged)

## Signing Verification (`apksigner verify --print-certs`)
- **Scheme:** APK Signature Scheme **V2** valid
- **DN:** `CN=Android Debug, O=Android, C=US`
- **Certificate SHA-256:** `939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`
- **Certificate SHA-1:** `61820c687f6072e60e6287fb2db80bf7fd2d38bb` (exact match with `app/google-services.json`)
- **Certificate MD5:** `c226737143fd8292c8dff57b4cffd518`

## Bundled Raw Media Entries Verified Inside APK
- `res/raw/yuzin_reminder_chime.wav` (`63,988` bytes)
- `res/raw/yuzin_reminder_soft.wav` (`46,348` bytes)
- `res/raw/yuzin_alarm_tune.wav` (`158,804` bytes)
- `res/raw/yuzin_alarm_classic.wav` (`123,522` bytes)
- Preserved pre-existing: `res/raw/firebase_common_keep.xml` (`290` bytes), `res/raw/hello.wav` (`27,164` bytes), `res/raw/videoplayback.mp4` (`206,166` bytes)

## Secret Scan
- Pattern scan across non-resource text/config entries inside APK (`gsk_...`, `sk-...`): **`0` hits (`[]`)**.
