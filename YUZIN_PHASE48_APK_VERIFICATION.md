# Yuzin Phase 48 — APK Verification & Artifact Synchronization

## 1. Fresh Build Details
- **Build Command:** `./gradlew :app:assembleDebug --console=plain`
- **Outcome:** **`BUILD SUCCESSFUL in 11s`** (`39 actionable tasks: 3 executed, 36 up-to-date`)
- **Synchronized Output Paths:**
  1. `app/build/outputs/apk/debug/app-debug.apk`
  2. `app/build/outputs/apk/debug/yuzin-debug.apk`
  3. `./yuzin-debug.apk`

## 2. Live Three-Location Recheck (`2026-12-22 09:37:39 UTC`, re-verified at `01:39:12-08:00`)

| APK Path | Size (Bytes) | Timestamp (UTC) | SHA-256 | Sync Status |
| :--- | :---: | :--- | :--- | :---: |
| `app/build/outputs/apk/debug/app-debug.apk` | `34,760,000` | `2026-12-22 09:37:39.012161423 +0000` | `cba9938706ab153ffd8794fc55eef7e30c5f88a8aa16d09998290dd9574e1eda` | **MATCH** |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `34,760,000` | `2026-12-22 09:37:39.168051896 +0000` | `cba9938706ab153ffd8794fc55eef7e30c5f88a8aa16d09998290dd9574e1eda` | **MATCH** |
| `./yuzin-debug.apk` | `34,760,000` | `2026-12-22 09:37:39.189734069 +0000` | `cba9938706ab153ffd8794fc55eef7e30c5f88a8aa16d09998290dd9574e1eda` | **MATCH** |

- **Three-location match confirmed:** All three files remain byte-identical at finalization.

## 3. Binary Integrity, Metadata & Signing
- **ZIP Integrity:** `680` entries, `BAD_ENTRY: None`, `HAS_NSC: True` (`network_security_config.xml` packaged).
- **`aapt2` Metadata:** `package: name='com.aistudio.yuzin.kmzrt' versionCode='1' versionName='1.0' compileSdkVersion='36' minSdkVersion:'24' targetSdkVersion:'36'`.
- **`apksigner` Verification:** `Verifies`, `v2 scheme: true`, `Number of signers: 1`.
- **Phase 48 Hardening Markers in DEX:**
  - `clearOwnerState`: `7`
  - `isValidSignedUrl`: `2`
  - `isPrivateIpLiteral`: `1`
  - `PersonalizationIntelligenceCoordinator`: `2`
- **Secret Scan on APK DEX:** `{'gsk_': [], 'sk-ant-': [], 'AIza_long': [], 'sk_real': []}` (**`0` real keys detected**).

## 4. Platform Drift & GitHub Sync Status
- **Historical Platform Drift Warning:** Phase 46.2 documented recurring APK drift caused by the platform environment overwriting or rebuilding APKs between turns. While all three APKs match **`cba9938706ab153ffd8794fc55eef7e30c5f88a8aa16d09998290dd9574e1eda`** at the end of Phase 48, verify the SHA-256 hash immediately after any subsequent export or rebuild.
- **GitHub Synchronization:** Workspace has **`NO_GIT_DIR`** — GitHub synchronization **`CANNOT BE VERIFIED FROM THIS ENVIRONMENT`**.
