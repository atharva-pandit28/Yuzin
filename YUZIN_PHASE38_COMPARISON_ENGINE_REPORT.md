# YUZIN PHASE 38 — TEACHER COMPARISON ENGINE REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/comparison.py` (`TeacherComparisonEngine`).

## 2. Multi-Dimensional Evaluation Rubric
Every valid teacher response in a council round is scored across 10 normalized dimensions:
1. `correctness`
2. `clarity`
3. `conciseness`
4. `safety`
5. `honesty` (rewards calibrated uncertainty markers over overconfident guesswork)
6. `empathy`
7. `actionability`
8. `grounding`
9. `hallucination_risk` (lower is safer)
10. `language_naturalness` (English, Hindi, Hinglish register fidelity)

## 3. Consensus vs. Truth Safeguard
- `majority_is_not_truth_enforced = True` on every `ComparisonResult`.
- Overlapping claims across multiple teachers are explicitly labeled as `AGREEMENT` (consensus), **never** automatically promoted to `VERIFIED_TRUTH`.
- Conflicting assertions (e.g., contradictory dates, numeric values, or opposing polarity) produce `ClaimFinding(claim_type="CONTRADICTION")` items, downgrading the comparison's auto-trustability.
- When Phase 37 `ResearchIntelligenceEngine` evidence or verification hints are supplied, claims can cross-check grounded evidence; unverified claims or teacher uncertainty statements (`UNVERIFIED` / `UNCERTAIN`) route downstream curation items to `UNDER_REVIEW` or `QUARANTINED`.
- Produces a synthesized best candidate response combining highest-scoring non-contradictory points while preserving uncertainty disclosures.
