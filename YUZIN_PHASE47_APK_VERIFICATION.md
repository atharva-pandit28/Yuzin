# Yuzin Phase 47 — APK Verification Report

## 1. Fresh Build Details
- **Command:** `./gradlew :app:assembleDebug --console=plain`
- **Result:** **`BUILD SUCCESSFUL in 7s`** (`39 actionable tasks: 3 executed [:app:dexBuilderDebug, :app:mergeProjectDexDebug, :app:packageDebug], 36 up-to-date`)
- **Build Artifact Sync:** Copied `app/build/outputs/apk/debug/app-debug.apk` to both `app/build/outputs/apk/debug/yuzin-debug.apk` and `./yuzin-debug.apk`.

## 2. Live Pre-Report Synchronization Recheck
Rechecked immediately prior to finalizing Phase 47 reports (`ls -la --full-time` & `sha256sum`):

| Artifact Path | Size (Bytes) | Modified (UTC) | SHA-256 |
| :--- | :---: | :--- | :--- |
| `app/build/outputs/apk/debug/app-debug.apk` | `35,310,727` | `2026-12-21 10:32:24.652170455 +0000` | `9386700cedde640f51e34f774216936543692a5e48b88aeaf27de4129147ebb4` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `35,310,727` | `2026-12-21 10:32:24.851974077 +0000` | `9386700cedde640f51e34f774216936543692a5e48b88aeaf27de4129147ebb4` |
| `./yuzin-debug.apk` | `35,310,727` | `2026-12-21 10:32:24.880770533 +0000` | `9386700cedde640f51e34f774216936543692a5e48b88aeaf27de4129147ebb4` |

- **Current Synchronization Status:** **ALL 3 APKs IDENTICAL** at the time of final report generation.
- **Size Delta vs Phase 46.2:** `+587,415` bytes (`35,310,727` B vs `34,723,312` B); `679` ZIP entries; `bad_entry=None`.
- **Platform Drift Advisory (Historical Context):** As documented in Phase 46.2, this hosting environment previously reverted `./yuzin-debug.apk` to an older `33,024,378`-byte snapshot (`618c7308...`) and repackaged `app/build/outputs/apk/debug/app-debug.apk` (`f69e7970...`) *between turns*. No drift has occurred within the current turn; however, anyone exporting `./yuzin-debug.apk` in a later session should re-verify its SHA-256 against `9386700cedde640f51e34f774216936543692a5e48b88aeaf27de4129147ebb4` (or pull directly from `app/build/outputs/apk/debug/app-debug.apk` after rebuilding).

## 3. Package & Signature Verification
- **`aapt2` Dump:**
  - `package: name='com.aistudio.yuzin.kmzrt'`
  - `versionCode='1'`, `versionName='1.0'`
  - `compileSdkVersion='36'`, `targetSdkVersion='36'`
  - `application-label:'Yuzin'`
- **`apksigner` Verify:**
  - `Verifies`
  - `v2 scheme: true`
  - `Number of signers: 1` (standard debug keystore; untouched)

## 4. Bytecode Marker & Secret Scan
- **Expected Phase 45–47 Markers Present in DEX:**
  - `personalizationDirectiveProvider` — Present
  - `AdvancedMathVerifier` — Present
  - `StaticCodeAndDebugAnalyzer` — Present
  - `PersonalizationPhase46Card` — Present
- **Secret Scan Across DEX Files:**
  - `gsk_` (Groq keys): `[]` (none)
  - `sk-ant-` (Anthropic keys): `[]` (none)
  - `sk-`: 1 match in `classes15.dex` — verified to be a **synthetic test fixture** (`sk-12345...`, length `23`) inside `AdvancedReasoningEngine.kt:519` for redaction logic. **Zero real API keys or secrets present.**

## 5. Device Installation Note
- No Android emulator or ADB is available in this build container, so runtime installation and on-device smoke testing were not executed here.
