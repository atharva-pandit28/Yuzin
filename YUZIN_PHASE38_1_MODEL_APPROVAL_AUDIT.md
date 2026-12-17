# YUZIN PHASE 38.1 — MODEL GOVERNANCE & HUMAN APPROVAL AUDIT

## 1. Audited Files
- `backend/app/teacher_council/experiments.py` (`LearningExperimentManager`, `ModelGovernanceRegistry`)
- `backend/app/teacher_council/models.py` (`ModelPromotionStatus`, `ModelRegistryEntry`, `LearningExperiment`)
- `backend/app/api/dispatcher.py` (`POST /v1/teacher-council/models*`)
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilModels.kt`
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilCoordinator.kt`
- `app/src/main/java/com/example/ui/screens/studio/StudioTeacherCouncilScreen.kt`
- `app/src/main/java/com/example/ui/viewmodel/YuzinViewModel.kt`

## 2. State Machine Hardening Applied in Phase 38.1
Audit of Phase 38 found a coarse model promotion enum (`REGISTERED`, `EVALUATED_PASSED`, `APPROVED_FOR_DEPLOYMENT`) where client-supplied evaluation fields were trusted during candidate registration. Phase 38.1 replaced that with a strict **8-state canonical state machine** (`ModelPromotionStatus` / `ModelPromotionState`):

```
EXPERIMENTAL
   │ start_evaluation()
   ▼
EVALUATING
   │ record_evaluation() ──(score < 0.72 or !safety_passed or !regression_passed)──► REJECTED
   ▼ (eval_report_id present, safety_passed=True, regression_passed=True, score >= 0.72)
EVALUATION_PASSED
   │ submit_for_human_approval()
   ▼
AWAITING_HUMAN_APPROVAL
   ├── reject_model() ──────────────────────────────────────────────────────────────► REJECTED
   ▼ approve_promotion(human_approved=True, matching version/eval_report_id/target, human UID)
APPROVED
   │ deploy_approved_model()
   ▼
DEPLOYED
   │ rollback_model() (also allowed from APPROVED)
   ▼
ROLLED_BACK
```

## 3. Bypass & Safety Protections Verified
1. **No Registration Spoofing (`experiments.py` lines 229–257):** `register_candidate()` ignores any client-passed `eval_report_id`, `eval_overall_score`, or `safety_passed`, forcing initial `promotion_status = EXPERIMENTAL`, `eval_report_id = None`, `safety_passed = False`, `regression_passed = False`, and `human_approved = False`.
2. **Stage-Skip Prevention (`dispatcher.py` lines 1867–1930, `experiments.py` lines 437–441):** Calling `POST /v1/teacher-council/models/approve` while `EXPERIMENTAL`, `EVALUATING`, `EVALUATION_PASSED`, or `REJECTED` raises HTTP 403 `INVALID_PROMOTION_STATE`.
3. **Human-Only Gate & Target Lock (`experiments.py` lines 421–450):** Auto-promotion (`human_approved=False`) raises `AUTO_PROMOTION_DISABLED`; teacher IDs (`*_teacher`) raise `INVALID_HUMAN_APPROVER`; version mismatch, empty/mismatched `eval_report_id`, failed safety/regression, or empty `deployment_target` all reject promotion.
4. **Deployment Gate (`experiments.py` lines 524–563):** `deploy_approved_model()` raises HTTP 403 `HUMAN_APPROVAL_REQUIRED_FOR_DEPLOY` unless `promotion_status == APPROVED` and `human_approved == True`. Records `previous_deployed_version` and `rollback_from_artifact_id` lineage for safe rollback.
5. **Android Studio Alignment (`StudioTeacherCouncilScreen.kt` lines 349–383):** Added explicit `Reject` button (`tc_reject_model_<id>`, `48.dp` minimum touch target) alongside `Human Approve` on `AWAITING_HUMAN_APPROVAL` models, restricted `Rollback` to `APPROVED` or `DEPLOYED`, and synchronized `approveModelPromotion`, `rejectModel`, `deployApprovedModel`, and `rollbackModel` in `TeacherCouncilCoordinator.kt`.

## 4. Verification Status
- **Verified:** End-to-end state transitions, bypass attempts, human rejection, rollback pointer restoration, and Android UI controls passed in `test_teacher_council.py` (`test_experiments_model_registry_human_approval_and_rollback`, `test_phase38_1_model_governance_bypass_and_http_validation`) and `YuzinPhase38TeacherCouncilTest` (`6/6`).
- **Implemented as Governance Stub (Not Live Training):** `LearningExperimentManager` prepares experiment specs (`worker_configured = False`) and runs local dry-run scoring (`baseline` vs. curated candidate score). Real LoRA/SFT cloud GPU training jobs are intentionally **Not implemented**.
