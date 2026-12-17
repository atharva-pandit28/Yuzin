# YUZIN PHASE 38 — KNOWN ISSUES, LIMITATIONS & MANUAL GATES

## 1. Honest Current Limitations
1. **External Teacher Credentials Unconfigured (`NOT_CONFIGURED`):** Server-side `OPENAI_API_KEY` and `ANTHROPIC_API_KEY` are intentionally unset in this workspace. Neither OpenAI nor Claude teachers make live external API calls until configured securely on the backend.
2. **Training Execution Worker Not Provisioned (`worker_configured = False`):** `LearningExperimentManager` runs deterministic dry-runs, cost checks, dataset checks, and baseline-vs-candidate evaluation comparisons, but does **not** launch LoRA/SFT cloud GPU jobs (`model_weight_updates_executed = 0`).
3. **Container Python Optional Dependencies:** 6 legacy optional-dependency backend test modules (`test_asgi_uvicorn.py`, `test_groq_orchestration_and_streaming.py`, `test_eval_history_ownership_and_policy.py`, `test_eval_reliability_engine.py`, `test_eval_runner_and_comparison.py`, `test_firebase_admin_sdk.py`) import `fastapi`, `httpx`, or `firebase_admin`, which are not installed in this container's Python environment (all 21 pure-stdlib suites = 99/99 pass cleanly).
4. **In-Memory Workspace Store for Phase 38 Diagnostics:** Backend `TeacherCouncilEngine` stores per-owner workspaces in memory with `clear_owner_state()` support for `/v1/account/delete`. Production cloud scaling should mirror approved datasets and experiment/model registry state into a durable store if multi-instance persistence is required.

## 2. Mandatory Manual Validation Gates Before Production Teacher Runs
1. Set server-side `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, and/or `GROQ_API_KEY` in the **backend environment / AI Studio Secrets**, never inside Android APKs or client Gradle properties.
2. Confirm explicit non-zero API budget ceilings (`daily_budget_usd`, `max_daily_requests`, `max_monthly_usd`) before flipping `DailyLearningScheduler.enabled = True`.
3. Verify human review workflow on real curated outputs before exporting `APPROVED` JSONL data to any future Phase 39 fine-tuning worker.
4. Install `backend/requirements.txt` (`fastapi`, `httpx`, `firebase-admin`, `uvicorn`) in the deployment backend image and run the ASGI + HTTP evaluation test modules prior to server rollout.
