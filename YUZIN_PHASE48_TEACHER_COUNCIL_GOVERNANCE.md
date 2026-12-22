# Yuzin Phase 48 — Teacher Council & Model Adaptation Governance

## 1. Governance Posture
Phase 48 audited and hardened both the Android Training Lab (`TrainingSecurityPolicy` in `TrainingGovernanceAndSecurity.kt`) and the Python Teacher Council (`backend/app/teacher_council/adapters.py`, `backend/app/teacher_council/registry.py`, and provider configuration). All strict governance boundaries remain enforced with zero automatic promotion or unapproved provider switching.

## 2. Verified Controls

| Governance Control | Implementation | Verification Evidence |
| :--- | :--- | :--- |
| **Server-side teacher API keys only** | `GROQ_API_KEY`, `OPENAI_API_KEY`, and `ANTHROPIC_API_KEY` exist only in Python backend environment config; zero real keys in Android source or APK DEX. | Secret scan on rebuilt APK (`gsk_`, `sk-ant-`, `AIza` long keys, non-fixture `sk-`: all empty). |
| **Distinct teacher vs. production inference roles** | `groq_teacher` is registered strictly under the Teacher Council registry, separate from production chat routing. | `test_bf12_teacher_council_blocks_unconfigured_and_auto_switching` (`production_chat_provider == "gemini"`, `available_teachers == 0`). |
| **No automatic provider switching** | `auto_switching_enabled` is forced `False` in the backend registry; Android remains locked to Gemini via Firebase AI Logic. | `test_bf12_teacher_council_blocks_unconfigured_and_auto_switching` PASSED. |
| **Unconfigured teachers fail closed** | With empty keys, all teacher providers report unconfigured and cannot be dispatched. | `test_bf12` PASSED (`available_teachers == 0`). |
| **Outbound transport URL safety (NEW fix)** | `_default_json_http_transport()` in `backend/app/teacher_council/adapters.py` validates URL scheme (`https` required, loopback `http` only), blocks embedded credentials, and blocks `169.254.*`, `metadata.google.internal`, and `0.0.0.0`. | `test_bf09_teacher_transport_blocks_file_metadata_and_cleartext_remote` PASSED. |
| **RBAC & billable/deployment lock** | Guest accounts are read-only; signed-in users cannot modify another user's datasets, launch billable training jobs, or deploy/rollback models. | `fi11_trainingLabRbacEnforcesGuestReadOnlyAndCrossUserDenial` PASSED. |
| **Dataset path traversal & consent gating** | Dataset registration blocks `../../etc/passwd` traversal and rejects `PRIVATE_OPT_IN_CONVERSATION` datasets without explicit opt-in confirmation. | `fi12_trainingDatasetValidationBlocksTraversalPiiAndUnconsentedPrivateData` PASSED. |
| **Signed URL trust boundary (NEW fix)** | `TrainingSecurityPolicy.isValidSignedUrl()` rewritten with `java.net.URI` enforcing `https`, no `userInfo`, and blocking loopback/private/link-local/metadata IP ranges while allowing public HTTPS URLs containing `localhost` only in query params. | `fi01_signedUrlValidationBlocksPrivateAndMetadataHosts` PASSED. |
| **Append-only audit trail** | Firestore `training_audit_logs` rules deny `update` and `delete`. | Verified in `firestore.rules` audit. |

## 3. External Boundaries Not Executed Live
- No live calls to Groq, OpenAI, or Anthropic teacher APIs were made (keys are unset in this environment).
- No billable fine-tuning, GPU jobs, or automatic model promotions were executed.
