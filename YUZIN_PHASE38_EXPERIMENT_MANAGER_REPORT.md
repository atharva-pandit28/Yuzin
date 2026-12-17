# YUZIN PHASE 38 — LEARNING EXPERIMENT MANAGER REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/experiments.py` (`LearningExperimentManager`) and exposed in Android `TeacherCouncilCoordinator.kt` / `StudioTeacherCouncilScreen.kt`.

## 2. Experiment Lifecycle & Budget Safety
- Supports experiment metadata, base model target, curated dataset snapshot version, hyperparameter tracking, baseline vs. candidate evaluation scores, and safety audit flags.
- **`worker_configured = False` (Honest Training Boundary):** Phase 38 establishes the full orchestration, curation, dry-run simulation, and baseline-vs-candidate evaluation harness without provisioning or triggering autonomous cloud GPUs.
- **Cost Caps Enforced:** Experiments exceeding `max_estimated_cost_usd` are rejected before execution.
- **No Unreviewed Data Training:** `run_dry_run()` verifies at least one `APPROVED` non-quarantined candidate exists in the owner's curated dataset before producing a candidate evaluation summary (`COMPLETED` dry-run record).
- **Zero Side Effects on Live Chat:** Running an experiment dry-run never modifies `gemini` production chat routing or Phase 36 model selection policies.
