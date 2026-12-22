# Yuzin Phase 48 — Authentication & Account Isolation

## 1. Architecture Summary
- **Android Authentication:** Google Sign-In via Jetpack `CredentialManager` (`GetSignInWithGoogleOption` / `GetGoogleIdOption`) exchanged for Firebase Auth credentials (`AuthManager.kt`). Anonymous auth is never used.
- **Guest Mode:** Local-only `local_user` scope with zero cloud sync privileges.
- **Backend Authentication:** Fail-closed `FirebaseAdminIdTokenVerifier` (with `check_revoked=True`) and `Rs256JwtTokenVerifier` (cryptographic signature + `alg`/`kid`/`exp`/`iat`/`auth_time`/`iss`/`aud`/`sub` verification).
- **App Check:** Debug uses `DebugAppCheckProviderFactory` (only when `BuildConfig.DEBUG`); release exclusively uses `RecaptchaAppCheckProviderFactory`. Backend supports `required` (mandatory in production), `optional`, and `disabled`.

## 2. Account Isolation Verification Matrix
| Domain | Android Isolation | Backend / Cloud Isolation | Test Evidence |
| :--- | :--- | :--- | :--- |
| Chat history & sessions | Scoped by `ownerId` in `YuzinRepository` | `firestore.rules` `isOwner(userId)` + `OwnershipStore` | `fi06`, `bf03` |
| Memories | Scoped by `ownerId` in `MemoryDao` & `YuzinRepository` | `firestore.rules` `isOwner(userId)` + `memory_engine` owner key | `fi06`, `workflow08` |
| Knowledge collections | Cleared in `signOut(clearCachedAccountCopy=true)` & `deleteAccountAndData()` | `knowledge_engine.delete_user_knowledge(uid)` | `YuzinPhase32`, `YuzinPhase43` |
| Tasks, notes, timers, reminders | Scoped by `ownerId`; alarms cancelled on switch/sign-out/delete | `firestore.rules` `isOwner(userId)` | `fi06`, `YuzinPhase40`, `YuzinPhase42` |
| Personalization preferences & goals | **Hardened in Phase 48:** `clearOwnerState(ownerId)` clears maps & StateFlows | `personalization` owner-scoped | `fi02`, `workflow11` |
| Training & evaluation records | `TrainingSecurityPolicy.checkAccess()` enforces cross-user denial & RBAC | `eval_history_store` / `training_audit_logs` append-only | `fi11`, `fi12` |
| Backend usage & quotas | N/A (`baseUrl=""`) | Keyed strictly by server-derived `principal.uid` | `bf01`, `bf02`, `bf08` |

## 3. Ten Core Isolation Checks
1. **User A cannot read User B's data:** Verified (`fi06`, `fi02`, `workflow11`, `firestore.rules`).
2. **User A cannot modify User B's data:** Verified (`fi11`, `fi08`, `bf03`, `firestore.rules`).
3. **User A cannot delete User B's data:** Verified (`fi06`, `bf03`, `fi08`).
4. **Forged user IDs rejected:** Verified (`bf02` `assert_no_client_uid_spoofing`).
5. **Expired tokens rejected:** Verified (`bf01` → HTTP `401 TOKEN_EXPIRED`).
6. **Missing tokens rejected:** Verified (`bf01` → HTTP `401 MISSING_TOKEN`).
7. **Invalid tokens fail closed:** Verified (`bf01` → HTTP `401 INVALID_TOKEN` / `INVALID_AUTH_HEADER`).
8. **Account switching clears prior context:** Verified (`cancelWorkAndResetTransientStateOnOwnerChange()` now also clears `personalizationCoordinator`).
9. **Sign-out leaves no sensitive context active:** Verified (`signOut(clearCachedAccountCopy=true)` now clears repository, knowledge, training, memory, conversation intel, agent, orchestration, research, teacher council, model adaptation, and personalization caches, plus refreshes Guest state).
10. **Unauthorized operations never report false success:** Verified (`fi08`, `fi11`, `bf01`, `deleteAccountAndData()` returns `PartialFailure` if any cloud collection fails).

## 4. External Verification Still Required
- Live multi-account Google Sign-In + Firestore rules execution against a live Firebase project / Firestore Emulator (`firebase_admin` wheel is not installed in this container).
