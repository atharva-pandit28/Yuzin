# YUZIN PHASE 35 — SAFETY & CONFIRMATION REPORT

## 1. Risk Tier Classification

Both `ActionSafetyEngine` (backend) and `ActionSafetyManager` (Android) resolve effective risk dynamically from tool + operation arguments:

| Risk Tier | Scope | Confirmation Policy |
| :--- | :--- | :--- |
| `LOW` | Read-only knowledge search, memory lookup, conversation analysis/summary, web search, list/check ops | Runs without confirmation prompt |
| `MEDIUM` | Reversible local mutations (`timer.create`, `alarm.set`, `note.create`, `task.manage ADD`, `reminder.create`, app/url launch) | Confirmed by default; optional user-only per-owner toggle (`allowMediumWithoutPrompt`) |
| `HIGH` | Irreversible deletions, reminder cancellations, external share (`note.manage DELETE`, `task.manage DELETE`, `reminder.manage DELETE/CANCEL`, `system.share_text`) | **Always requires fresh explicit human confirmation** |

## 2. Hard Invariants Enforced

1. **Single-Use Tokens Bound to Fingerprint:** Each `ConfirmationRequest` computes a SHA-256 `actionFingerprint` over `toolId` and canonical sorted `arguments`. Replaying a used token or mutating step arguments fails validation (`SecurityException` / HTTP 403).
2. **Owner Isolation:** Tokens and tasks verify `ownerUid` on issuance, confirmation consumption, cancellation, retry, and pre-execution `revalidateBeforeExecution`. Cross-account actions are blocked.
3. **Expiry Enforcement:** Confirmation requests expire cleanly (`DEFAULT_CONFIRMATION_TTL_MS` / backend TTL). Expired confirmations fail loudly and require a fresh confirmation.
4. **Silence Is Never Consent:** Empty/missing confirmation tokens always fail (`"silence is never treated as consent"`).
5. **Anti-Model-Self-Approval:** Passing `proposedByModel = true` or `approverRole != "user"` is unconditionally rejected, ensuring neither an LLM output nor untrusted prompt text can approve a gated action.
6. **Clean Decline Cancellation:** Declining a pending step cancels that step and dependent pending steps safely without partial mutation.
