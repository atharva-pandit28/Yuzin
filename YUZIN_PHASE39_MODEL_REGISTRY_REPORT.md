# YUZIN PHASE 39: CANDIDATE REGISTRY & GOVERNANCE REPORT

## 1. Implementation Summary
- **Backend Module:** `backend/app/model_adaptation/registry_governance.py` (`AdaptationCandidateRegistry`, `CandidateArtifactSpec`)
- **Reuses:** Phase 38.1 `ModelGovernanceRegistry` (`backend/app/teacher_council/experiments.py`)

## 2. 8-State Candidate Lifecycle (`ModelPromotionStatus`)
1. `EXPERIMENTAL`
2. `EVALUATING`
3. `EVALUATION_PASSED`
4. `AWAITING_HUMAN_APPROVAL`
5. `APPROVED`
6. `REJECTED`
7. `DEPLOYED`
8. `ROLLED_BACK`

## 3. Lineage, Integrity & Production Safeguards
- **Lineage Binding:** Every candidate artifact binds `base_model_id`, `strategy`, `experiment_id`, `dataset_version`, `dataset_checksum_sha256`, `license_id`, `commercial_use_allowed`, and `known_limitations`.
- **SHA-256 Checksum Verification:** Candidate promotion requires valid artifact checksum verification (`POST /v1/model-adaptation/candidates/verify-checksum`); corrupted/mismatched checksums fail verification and block promotion.
- **Human-Gated Promotion & Rollback:** Auto-promotion is disabled (`auto_promotion_disabled = True`). Transitioning to `APPROVED` and `DEPLOYED` requires explicit human actor attribution and clean evaluation status; `ROLLED_BACK` preserves a deterministic fallback target.
- **Gemini Production Chat Preservation:** `production_chat_provider = "gemini"`, `auto_switching_enabled = false`. Promoting a candidate in the adaptation registry never alters active Gemini chat traffic.

## 4. Verified Endpoints & Tests
- `GET /v1/model-adaptation/candidates`
- `POST /v1/model-adaptation/candidates/register`
- `POST /v1/model-adaptation/candidates/verify-checksum`
- `POST /v1/model-adaptation/candidates/approve`
- `POST /v1/model-adaptation/candidates/deploy`
- `POST /v1/model-adaptation/candidates/rollback`
- Verified by `test_6_17_dimension_evaluation_regression_gates_and_candidate_registry` & Android Coordinator tests (PASSED).
