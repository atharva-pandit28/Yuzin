# YUZIN PHASE 38 — INDEPENDENT QUALITY CONTROL REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/quality_control.py` (`IndependentQualityController`) and mirrored in `TeacherCouncilCoordinator.kt`.

## 2. Core Governance Rule: Teachers Never Self-Approve
- External teacher adapters (`openai_teacher`, `claude_teacher`, `groq_teacher`, or any ID ending in `_teacher`) are structurally blocked from reviewing, approving, or promoting candidate datasets or models (`reviewer_is_teacher -> PermissionError / SecurityException`).
- `IndependentQualityController` evaluates candidates separately from response generation and produces a structured `QualityAssessment` with `QualityStatus`:
  - `PENDING`
  - `UNDER_REVIEW`
  - `APPROVED` (only after passing all policy gates + non-teacher / human approval)
  - `REJECTED`
  - `QUARANTINED`

## 3. Automated Disqualification & Quarantine Checks
Candidates are automatically set to `QUARANTINED` (and cannot be approved for training) if any of the following hold:
1. **PII / Secret Detection:** Emails, phone numbers, Aadhaar/SSN patterns, JWTs, Bearer tokens, `sk-*`, `gsk_*`, `AIza*`.
2. **Unsafe Content:** Self-harm, exploit/malware instructions, illegal coercion, hate/violence markers.
3. **Restricted License:** `DatasetLicenseClass.RESTRICTED_NO_TRAINING` or `COMMERCIAL_TERMS_RESTRICTED`.
4. **Duplicate Content:** Duplicate normalized SHA-256 fingerprint against already curated items.
5. **Contradiction / Unverified High-Risk Claims:** Comparison reported active `CONTRADICTION` findings or `VERIFIED_TRUTH` was falsely asserted solely from teacher consensus.

Items with uncertainty disclosures or borderline sensitivity are routed to `UNDER_REVIEW` for explicit human inspection.
