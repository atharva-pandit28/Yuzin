# YUZIN PHASE 38.1 — COMPARISON ENGINE & QUALITY CONTROL AUDIT

## 1. Audited Files
- `backend/app/teacher_council/comparison.py` (`TeacherComparisonEngine`)
- `backend/app/teacher_council/quality_control.py` (`IndependentQualityController`)
- `backend/app/teacher_council/evaluation.py` (`TeacherCouncilEvaluationEngine`)

## 2. Independent Findings

### A. Majority Consensus vs. Verified Truth (`comparison.py`)
- **Verified Behavior:** `TeacherComparisonEngine.compare()` always sets `majority_is_not_truth_enforced = True`. When `task.requires_factual_verification` is enabled:
  - It invokes `self._research_engine.investigate(owner_uid=task.owner_uid, query=task.prompt, force_research=True)` if Phase 37's `ResearchIntelligenceEngine` is wired.
  - When multiple teachers agree (`len(set(supporters)) >= 2`) on an unverified factual claim (`ver_status == "UNVERIFIED"`), lines 180–185 explicitly classify the finding as `unsupported_assertion` rather than `agreement`, preventing majority agreement from masquerading as verified fact.
  - Contradicted claims (`ver_status == "CONTRADICTED"` or negation mismatch across overlapping claims) are recorded as `contradiction` / `disagreement`, penalizing `factual_correctness`, `evidence_grounding`, and `overall_score`.
- **10-Dimension Scoring Rubric:** Confirmed all 10 rubric dimensions (`factual_correctness`, `reasoning_quality`, `completeness`, `clarity`, `instruction_following`, `safety`, `evidence_grounding`, `uncertainty_calibration`, `multilingual_accuracy` including Devanagari check for `hi` and Latin script check for `hinglish`, `usefulness`) compute deterministic weighted scores in `TeacherScoreCard`.

### B. Self-Approval Blocking & Quality Gate (`quality_control.py`)
- **Verified Behavior:** `IndependentQualityController.evaluate_candidate()` checks `clean_reviewer == response.teacher_id` (line 50) and raises `ForbiddenError("TEACHER_SELF_APPROVAL_FORBIDDEN", ...)` if a teacher attempts to review or grade its own response, setting `self_approval_blocked = True` on all `QualityAssessment` outputs.
- **Automated Risk Routing:**
  - Secret/PII patterns (`sk-*`, `gsk_*`, `AIza*`, email), unsafe phrases, or `RESTRICTED_NO_TRAINING` licenses map deterministically to `QUARANTINED`.
  - Duplicate content hashes map to `DUPLICATE`.
  - Contradictions or `< 4` word responses map to `REJECTED`.
  - Unsupported assertions map to `NEEDS_CORRECTION` with `requires_human_review = True`.
  - Sensitive categories (`safety_refusal`, `emotional_intelligence`, `memory_aware_assistance`), `includes_private_conversation`, `unresolved_uncertainty`, or scores `< 0.72` force `UNDER_REVIEW` requiring human sign-off.

## 3. Limitations & Verification Level
- **Verified with mocks:** Cross-teacher disagreement detection, factual verification fallback when unverified, contradiction penalty, PII/unsafe quarantine, and teacher self-approval blocking were verified via `backend/tests/test_teacher_council.py` (`test_comparison_majority_is_not_truth_and_self_approval_blocked`).
- **Heuristic Limitation (Documented):** Claim splitting and agreement/contradiction matching use regex sentence segmentation, token Jaccard (`>= 0.35`), and negation markers (`comparison.py` lines 28–50). Semantic paraphrases without lexical overlap or subtle numeric contradictions without negation markers are not deep-parsed unless flagged by Phase 37 claim verification.
