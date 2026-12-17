# YUZIN PHASE 38 — MODEL GOVERNANCE REGISTRY REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/experiments.py` (`ModelGovernanceRegistry`) and Android `ModelRegistryUi` / `TeacherCouncilCoordinator.kt`.

## 2. Governance State Machine
- Registered candidate artifacts enter the registry in **`AWAITING_HUMAN_APPROVAL`**.
- **Strict Human Promotion Gate (`approve_promotion`):**
  1. Rejects calls with `human_approved != True`.
  2. Rejects teacher/automated approver UIDs (e.g., `*_teacher`, `auto_scheduler`).
  3. Requires exact match of:
     - `model_artifact_id`
     - `model_version`
     - verified `eval_report_id`
     - non-blank `deployment_target`
     - `safety_passed = True` and `regression_passed = True`
- **Promotion & Rollback:** Validated approvals transition state to **`APPROVED_FOR_DEPLOYMENT`** with audit trail attribution (`approver_uid`, timestamp, approval note). Any promoted or staged artifact can be immediately reverted to **`ROLLED_BACK`** via `rollback_model()`.
- **No Auto-Deployment Guarantee:** Zero weight updates or production traffic shifts occur automatically (`autoPromotionDisabled = True`).
