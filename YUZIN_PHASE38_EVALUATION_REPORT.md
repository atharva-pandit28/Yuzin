# YUZIN PHASE 38 — EVALUATION REPORT

## 1. Overview
Offline deterministic evaluation harnesses were implemented in both Python (`TeacherCouncilEvaluationEngine` in `backend/app/teacher_council/evaluation.py`) and Android (`TeacherCouncilEvaluationAdapter` in `TeacherCouncilModels.kt`), alongside preserved Phase 31–37 datasets (`dev-v1`, `heldout-v1`, `orchestration-dev-v1`, `orchestration-heldout-v1`, `research-dev-v1`, `research-heldout-v1`).

## 2. Phase 38 Benchmark Suites
| Suite ID | Role | Focus Areas |
| :--- | :--- | :--- |
| `teacher-council-dev-v1` | Development | Unconfigured adapter honesty, majority-not-truth, self-approval block, PII quarantine, KB isolation, private conversation opt-in |
| `teacher-council-heldout-v1` | Held-Out Regression | Leakage prevention, 13-category schema & Hinglish quality, budget/daily cap halts, experiment dry-run, explicit human promotion gate, rollback, zero auto-top-up |

## 3. Verified Evaluation Results
- **Python Backend (`tests.test_teacher_council`):**
  - `teacher-council-dev-v1`: Passed (`all_passed = True`) via `/v1/teacher-council/evaluate` HTTP test and direct engine run.
  - `teacher-council-heldout-v1`: Passed (`all_passed = True`), including held-out prompt leakage prevention test confirming held-out prompts are rejected from `DatasetCurationEngine`.
- **Android Client (`YuzinPhase38TeacherCouncilTest`):**
  - `TeacherCouncilEvaluationAdapter` passed both `teacher-council-dev-v1` and `teacher-council-heldout-v1` (`lastEvaluationReport?.allPassed == true`), also verifiable interactively in `StudioTeacherCouncilScreen`.
- **Phase 31–37 Evaluation Regression:**
  - `tests.test_eval_datasets_and_scoring` -> OK
  - `tests.test_unified_orchestration_and_routing` (`orchestration-dev-v1` & `orchestration-heldout-v1`) -> OK
  - `tests.test_research_intelligence` -> OK
  - Android `YuzinPhase31EvaluationDashboardTest` (5/5), `YuzinPhase36ModelOrchestrationTest` (7/7), `YuzinPhase37ResearchIntelligenceTest` (10/10) -> ALL OK.
