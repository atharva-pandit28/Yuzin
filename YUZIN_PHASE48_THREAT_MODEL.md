# Yuzin Phase 48 — Threat Model

## 1. Trust Boundaries
1. **Untrusted User / Device Inputs → Android App:** Chat prompts, voice transcripts, uploaded/ingested documents, deep-link intents, shortcut actions.
2. **Android Client → Cloud Services:** Firebase AI Logic (Gemini), Firebase Auth (Credential Manager Google Sign-In), Firestore, optional Python backend (`YuzinBackendConfig.baseUrl`, currently unconfigured `""`).
3. **External Web / Knowledge → Reasoning Pipeline:** Grounded search snippets, URLs, user-imported files, RSS/web documents.
4. **Backend API → External Providers / Teacher Council:** Server-side-only `GROQ_API_KEY`, `OPENAI_API_KEY`, `ANTHROPIC_API_KEY` (all currently unset).
5. **Local Shared Device State → Next Signed-In Account:** Room v16 database, DataStore, SharedPreferences, in-memory ViewModel/Coordinator caches.

## 2. Realistic Attack Scenarios & Controls
| ID | Threat Scenario | Asset at Risk | Control / Mitigation | Test Evidence |
| :--- | :--- | :--- | :--- | :--- |
| **T1** | Cross-account read/write/delete via forged ID or session reuse | User chats, memories, tasks, reminders | Firestore `isOwner(userId)` + Room `ownerId` filtering + `assert_no_client_uid_spoofing()` + `InMemoryConversationOwnershipStore` | `fi06`, `bf02`, `bf03` |
| **T2** | Residual context leak after sign-out or account switch | Prior user preferences, goals, feedback, caches | `cancelWorkAndResetTransientStateOnOwnerChange()` + `PersonalizationIntelligenceCoordinator.clearOwnerState()` + full `signOut(clearCachedAccountCopy=true)` cleanup | `fi02`, `fi06` |
| **T3** | Expired, missing, forged, or malformed auth token | Backend `/v1/*` routes | Fail-closed `verify_bearer_header()` + RS256 claim/signature checks + `check_revoked=True` | `bf01`, `test_auth_and_security.py` |
| **T4** | SSRF to cloud metadata (`169.254.169.254`) or `file://` | Cloud credentials / host files | Hardened `TrainingSecurityPolicy.isValidSignedUrl()`, `SourceEvaluationEngine.validateUrl()`, and `_default_json_http_transport()` | `fi01`, `fi10`, `bf09` |
| **T5** | Prompt injection & HTML/script in retrieved documents | System prompt integrity / unsafe actions | `RetrievedContentSanitizer`, `SourceSanitizer`, untrusted evidence framing | `fi10`, `workflow06`, `test_knowledge_security_lifecycle.py` |
| **T6** | AI model self-approving or bypassing high-risk action confirmation | User reminders, memories, external shares | `ActionSafetyManager`: `proposedByModel` denied, empty token denied, owner/task/step/fingerprint bound, TTL expiry, single-use replay block | `fi08`, `workflow14` |
| **T7** | Credential / PII leakage into memories, logs, or error banners | API keys, passwords, cards, emails, JWTs | `MemoryPrivacyFilter`, `redact_text()`, `redact_mapping()`, `SafeDiagnostics` privacy notice | `fi04`, `fi09`, `bf11` |
| **T8** | Cleartext interception on Android 7.0–8.1 (API 24–27) | Network traffic | `network_security_config.xml` (`cleartextTrafficPermitted="false"`) + `YuzinBackendConfig` HTTPS rule + backend `validate_transport_security()` | `fi03`, `bf05`, APK `HAS_NSC: True` |
| **T9** | CRLF / header injection or log forging via `X-Request-Id` | Response headers & structured logs | Strict `^[A-Za-z0-9_.\-]{1,64}$` allowlist in `RequestDispatcher._prepare_request()` | `bf04` |
| **T10** | Memory exhaustion DoS via oversized/chunked HTTP body | Backend availability | Bounded `Content-Length` + capped `request.stream()` in `fastapi_app.py` + `parse_and_validate_json_body()` | `bf07` |
| **T11** | Abuse / cost runaway via request flooding | Provider quota & budget | `SlidingWindowRateLimiter` (IP + UID) + `UsageAndQuotaController` + Teacher Council budget limits | `bf08`, `test_rate_limit_and_concurrency.py` |
| **T12** | Unapproved model promotion or private chat training leakage | User privacy & chat reliability | `TrainingSecurityPolicy` RBAC, opt-in consent gate, `automaticSwitchingAllowed=false`, Gemini lock | `fi11`, `fi12`, `bf12`, `workflow21` |
| **T13** | Wildcard CORS or malicious cross-origin browser requests | Authenticated API responses | `CorsPolicy` strict allowlist; strips `*` | `bf06` |
| **T14** | Exported Android component spoofing | Internal alarms / foreground mic service | `ReminderReceiver`, `QuickActivationReceiver`, `WakePhraseService`, `ReminderRecoveryJobService` are `exported="false"`; `BootAndTimeReceiver` strictly allowlists OS actions | Manifest audit |
| **T15** | Backup extraction of local DB/prefs on shared device | Local Room DB, knowledge/training prefs, DataStore | `backup_rules.xml` & `data_extraction_rules.xml` updated with complete exclusions | Manifest/XML audit |

## 3. Residual Risk Notes
- Live penetration testing against deployed Cloud Run, live Firebase App Check Play Integrity / reCAPTCHA Enterprise attestation, and physical-device backup/restore validation require staging and real device environments.
