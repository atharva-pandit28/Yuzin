# YUZIN PHASE 37: SECURITY & PRIVACY AUDIT

---

## 1. Account Ownership & Data Isolation

- **Per-user scoping:** Every `ResearchTaskSession`, `KnowledgeIngestionProposal`, TTL cache key (`"$cleanOwner|..."`), and `lastEvaluation` snapshot is keyed by `ownerUid`.
- **Cross-account denial:**
  - Android: `ResearchIntelligenceCoordinator.approveKnowledgeProposal` throws `SecurityException("Proposal belongs to a different account.")` when `existing.ownerUid != cleanOwner`.
  - Backend: `/v1/research/*` routes reuse authenticated Firebase UID + App Check enforcement and deny cross-account access (`403 Forbidden` / `PermissionError`).
- **Sign-out & account deletion cleanup:** `YuzinViewModel` invokes `researchIntelligenceCoordinator.clearOwnerState(ownerUid)` and `refreshDiagnostics(nextOwner)` on guest switching, sign-out, and account deletion so cached sessions, pending proposals, and eval metrics never leak across users.

---

## 2. Prompt Injection Defense & Untrusted Web Content

- External snippets, titles, and user-supplied document excerpts pass through `SourceSanitizer.sanitizeUntrustedText` / `sanitize_untrusted_text`.
- Neutralizes instruction hijacking (`ignore previous instructions`, `disregard system rules`, `override system prompt`, `execute tool/shell:`, XML role tags `<system>`, `<assistant>`, `<tool_call>`) by replacing with `[UNTRUSTED_INSTRUCTION_REMOVED]`, setting `sanitizedFromInjection = true`, and applying a `-0.25` quality penalty.
- Verified in both offline evaluation suites (`dev_11`, `ho_11`) and dedicated security tests.

---

## 3. PII & Credential Scrubbing in External Queries

- `sanitizeExternalQuery` / `sanitize_external_query` redacts disclosed personal attributes (`my email/phone/password/token/secret/address/salary/doctor/name is ...`), email literals, and credential tokens (`AIza...`, `sk-...`, `gsk_...`) before building external adapter queries.
- Follow-up pronoun resolution uses only scrubbed active topic hints — never raw private Phase 33 memories.

---

## 4. URL Safety & APK Secret Hygiene

- `SourceEvaluationEngine.validateUrl` rejects `javascript:`, `data:`, `file:`, `vbscript:`, `about:`, `content:`, loopback (`127.0.0.1`, `::1`, `localhost`), RFC1918 private IPs (`10.x`, `172.16-31.x`, `192.168.x`), `.local`/`.internal`/`.invalid`, and placeholder domains (`example.*`).
- Direct scan across all 20 `.dex` bytecode entries inside `./yuzin-debug.apk` found **0 hardcoded Groq (`gsk_`) or OpenAI (`sk-`) secrets**.
- Backend routes remain protected by existing Firebase Authentication + App Check guards (`dispatcher.py`).
