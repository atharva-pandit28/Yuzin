from __future__ import annotations

import json
import threading
import unittest
from typing import Any

from app.api.dispatcher import HttpRequest
from app.core.config import BackendSettings
from app.core.errors import BadRequestError, ForbiddenError, UnauthorizedError
from app.main import build_dispatcher
from app.providers.base import ProviderAdapterError, ProviderRuntimeState
from app.providers.registry import ProviderCapabilityRegistry
from app.research.orchestrator import ResearchIntelligenceEngine
from app.security.firebase_auth import AuthenticatedPrincipal
from app.teacher_council import (
    ALL_DATASET_CATEGORIES,
    ClaudeTeacherAdapter,
    DatasetCurationEngine,
    ExperimentStatus,
    IndependentQualityController,
    LearningExperimentManager,
    ModelGovernanceRegistry,
    ModelPromotionStatus,
    OpenAITeacherAdapter,
    QualityStatus,
    SchedulerLifecycleState,
    TeacherComparisonEngine,
    TeacherCouncilEngine,
    TeacherCouncilEvaluationEngine,
    TeacherCostController,
    TeacherRegistry,
    TeacherRequestCoordinator,
    TeacherTaskKind,
)
from app.teacher_council.models import (
    DatasetCategory,
    DatasetLicenseClass,
    TeacherBudgetConfig,
    TeacherProviderCallRequest,
    TeacherTaskRequest,
)


class _FakeIdVerifier:
    def verify_bearer_header(self, header_value: str | None) -> AuthenticatedPrincipal:
        if not header_value or not header_value.startswith("Bearer "):
            raise UnauthorizedError("MISSING_TOKEN", "Missing token")
        uid = header_value.removeprefix("Bearer ").strip()
        if not uid:
            raise UnauthorizedError("INVALID_TOKEN", "Invalid token")
        return AuthenticatedPrincipal(
            uid=uid,
            auth_provider="google.com",
            expires_at=9999999999,
            token_id=uid,
        )

    def is_ready(self) -> tuple[bool, str]:
        return True, "ok"


def _ok_openai_transport(url: str, headers: dict[str, str], payload: dict[str, Any], timeout: float):
    assert "Authorization" in headers
    prompt = str(payload.get("messages", [{}])[-1].get("content", ""))
    return (
        200,
        {
            "id": "oa_resp_1",
            "model": payload.get("model", "gpt-4o-mini"),
            "choices": [
                {
                    "message": {
                        "content": (
                            "Because caching reduces latency, reads become fast. "
                            "However, stale reads occur unless TTL invalidation is enforced."
                        )
                    },
                    "finish_reason": "stop",
                }
            ],
            "usage": {"prompt_tokens": 20, "completion_tokens": 30, "total_tokens": 50},
        },
        {"x-request-id": "req_oa_1"},
    )


def _ok_claude_transport(url: str, headers: dict[str, str], payload: dict[str, Any], timeout: float):
    assert "x-api-key" in headers
    assert headers.get("anthropic-version") == "2023-06-01"
    return (
        200,
        {
            "id": "cl_resp_1",
            "model": payload.get("model", "claude-3-5-sonnet-20241022"),
            "content": [
                {
                    "type": "text",
                    "text": (
                        "First, caching lowers latency for frequent reads. "
                        "Second, pair cache invalidation or short TTLs to prevent stale data."
                    ),
                }
            ],
            "stop_reason": "end_turn",
            "usage": {"input_tokens": 22, "output_tokens": 32},
        },
        {"request-id": "req_cl_1"},
    )


class YuzinPhase38TeacherCouncilTests(unittest.TestCase):
    def _dev_settings(self, **overrides: Any) -> BackendSettings:
        base = dict(
            environment="development",
            app_check_enforcement="disabled",
            storage_backend="memory",
            require_https=False,
        )
        base.update(overrides)
        return BackendSettings(**base)

    def test_unconfigured_teachers_truthful_and_subscription_disclaimer(self) -> None:
        cfg = self._dev_settings()
        oa = OpenAITeacherAdapter(cfg)
        cl = ClaudeTeacherAdapter(cfg)

        self.assertFalse(oa.is_configured()[0])
        self.assertFalse(cl.is_configured()[0])
        self.assertEqual(oa.runtime_status().state, ProviderRuntimeState.NOT_CONFIGURED)
        self.assertEqual(cl.runtime_status().state, ProviderRuntimeState.NOT_CONFIGURED)
        self.assertTrue(oa.capability_spec.requires_separate_api_credits)
        self.assertTrue(cl.capability_spec.requires_separate_api_credits)
        self.assertIn("consumer subscription", oa.capability_spec.subscription_disclaimer.lower())
        self.assertIn("consumer subscription", cl.capability_spec.subscription_disclaimer.lower())

        resp = oa.ask(TeacherProviderCallRequest(task_id="t0", owner_uid="u1", prompt="Hi"))
        self.assertEqual(resp.status, "NOT_CONFIGURED")
        self.assertEqual(resp.error_code, "PROVIDER_NOT_CONFIGURED")

    def test_adapters_handle_auth_rate_limit_timeout_cancellation_and_redaction(self) -> None:
        cfg = self._dev_settings(
            openai_api_key="sk-proj-supersecret-openai-999999",
            anthropic_api_key="sk-ant-supersecret-claude-888888",
        )

        # Auth failure
        oa_auth = OpenAITeacherAdapter(
            cfg,
            transport=lambda u, h, p, t: (401, {"error": {"message": "Bad key sk-proj-supersecret-openai-999999"}}, {}),
        )
        r_auth = oa_auth.ask(TeacherProviderCallRequest(task_id="t1", owner_uid="u1", prompt="Test"))
        self.assertEqual(r_auth.status, "FAILED")
        self.assertEqual(r_auth.error_code, "TEACHER_AUTH_FAILED")
        self.assertNotIn("sk-proj-supersecret", r_auth.error_message or "")
        self.assertEqual(oa_auth.runtime_status().state, ProviderRuntimeState.AUTHENTICATION_FAILED)

        # Rate limit
        cl_rl = ClaudeTeacherAdapter(
            cfg,
            transport=lambda u, h, p, t: (429, {"error": {"message": "Rate limit hit"}}, {}),
        )
        r_rl = cl_rl.ask(TeacherProviderCallRequest(task_id="t2", owner_uid="u1", prompt="Test"))
        self.assertEqual(r_rl.status, "FAILED")
        self.assertEqual(r_rl.error_code, "TEACHER_RATE_LIMITED")
        self.assertEqual(cl_rl.runtime_status().state, ProviderRuntimeState.RATE_LIMITED)

        # Timeout
        def _timeout_transport(u, h, p, t):
            raise ProviderAdapterError("TEACHER_TIMEOUT", "Timed out", http_status=504, retryable=True, category="timeout")

        oa_to = OpenAITeacherAdapter(cfg, transport=_timeout_transport)
        r_to = oa_to.ask(TeacherProviderCallRequest(task_id="t3", owner_uid="u1", prompt="Test"))
        self.assertEqual(r_to.status, "TIMED_OUT")

        # Cancellation
        cancel_ev = threading.Event()
        cancel_ev.set()
        cl_ok = ClaudeTeacherAdapter(cfg, transport=_ok_claude_transport)
        r_can = cl_ok.ask(
            TeacherProviderCallRequest(task_id="t4", owner_uid="u1", prompt="Test"),
            cancel_event=cancel_ev,
        )
        self.assertEqual(r_can.status, "CANCELLED")

    def test_coordinator_partial_failure_dedupe_privacy_and_kb_isolation(self) -> None:
        cfg = self._dev_settings(
            openai_api_key="sk-test-oa-123456",
            anthropic_api_key="sk-ant-test-cl-123456",
        )
        prov_reg = ProviderCapabilityRegistry()
        t_reg = TeacherRegistry(provider_registry=prov_reg)
        t_reg.register_teacher(OpenAITeacherAdapter(cfg, transport=_ok_openai_transport), sync_to_provider_registry=False)
        t_reg.register_teacher(
            ClaudeTeacherAdapter(cfg, transport=lambda u, h, p, t: (503, {"error": {"message": "Outage"}}, {})),
            sync_to_provider_registry=False,
        )

        coord = TeacherRequestCoordinator(
            teacher_registry=t_reg,
            cost_controller=TeacherCostController(TeacherBudgetConfig(daily_budget_usd=2.0, max_daily_requests=10)),
        )

        # Private conversation blocked by default
        with self.assertRaises(ForbiddenError):
            coord.execute_task(
                TeacherTaskRequest(
                    task_id="priv1",
                    owner_uid="u1",
                    prompt="Remember my personal conversation secret.",
                    includes_private_conversation=True,
                    explicit_user_opt_in=False,
                )
            )

        # Knowledge raw doc blocked
        with self.assertRaises(BadRequestError):
            coord.execute_task(
                TeacherTaskRequest(
                    task_id="kb1",
                    owner_uid="u1",
                    prompt="Chunk from Knowledge Engine PDF.",
                    source_origin="knowledge_engine_raw_doc",
                )
            )

        # PII in prompt blocked
        with self.assertRaises(BadRequestError):
            coord.execute_task(
                TeacherTaskRequest(
                    task_id="pii1",
                    owner_uid="u1",
                    prompt="Email john.doe@example.com with sk-secret12345678",
                )
            )

        # Partial failure succeeds for OpenAI while Claude fails
        task = TeacherTaskRequest(
            task_id="mix1",
            owner_uid="u1",
            prompt="Explain caching latency vs stale reads.",
            category=DatasetCategory.REASONING.value,
        )
        batch1 = coord.execute_task(task)
        self.assertTrue(batch1.partial_failure)
        self.assertEqual(len(batch1.successful_responses()), 1)
        self.assertEqual(batch1.successful_responses()[0].teacher_id, "openai_teacher")
        self.assertFalse(batch1.deduplicated)

        # Repeated identical prompt hits dedupe cache cleanly with 0 cost
        batch2 = coord.execute_task(
            TeacherTaskRequest(
                task_id="mix2",
                owner_uid="u1",
                prompt="Explain caching latency vs stale reads.",
                category=DatasetCategory.REASONING.value,
            )
        )
        self.assertTrue(batch2.deduplicated)
        self.assertEqual(batch2.total_estimated_cost_usd, 0.0)

    def test_comparison_majority_is_not_truth_and_self_approval_blocked(self) -> None:
        cfg = self._dev_settings(
            openai_api_key="sk-test-oa-123456",
            anthropic_api_key="sk-ant-test-cl-123456",
        )
        prov_reg = ProviderCapabilityRegistry()
        t_reg = TeacherRegistry(provider_registry=prov_reg)

        # Both teachers fabricate a claim agreeing on an unverified future rumor
        def _agree_wrong_openai(u, h, p, t):
            return (
                200,
                {
                    "id": "oa_agree",
                    "model": "gpt-4o-mini",
                    "choices": [{"message": {"content": "ZetaChip X900 ships at 900 GHz globally in 2026."}, "finish_reason": "stop"}],
                    "usage": {"prompt_tokens": 12, "completion_tokens": 14, "total_tokens": 26},
                },
                {},
            )

        def _agree_wrong_claude(u, h, p, t):
            return (
                200,
                {
                    "id": "cl_agree",
                    "model": "claude-3-5-sonnet-20241022",
                    "content": [{"type": "text", "text": "ZetaChip X900 ships at 900 GHz globally in 2026 with full clock boost."}],
                    "stop_reason": "end_turn",
                    "usage": {"input_tokens": 12, "output_tokens": 15},
                },
                {},
            )

        t_reg.register_teacher(OpenAITeacherAdapter(cfg, transport=_agree_wrong_openai), sync_to_provider_registry=False)
        t_reg.register_teacher(ClaudeTeacherAdapter(cfg, transport=_agree_wrong_claude), sync_to_provider_registry=False)

        research = ResearchIntelligenceEngine()
        try:
            coord = TeacherRequestCoordinator(teacher_registry=t_reg)
            cmp_engine = TeacherComparisonEngine(research_engine=research)
            task = TeacherTaskRequest(
                task_id="fact1",
                owner_uid="u1",
                prompt="Confirm exact clock speed of unreleased ZetaChip X900.",
                category=DatasetCategory.RESEARCH.value,
                requires_factual_verification=True,
            )
            batch = coord.execute_task(task)
            comp = cmp_engine.compare(task=task, responses=batch.successful_responses())
            self.assertTrue(comp.majority_is_not_truth_enforced)
            self.assertTrue(comp.research_verification_used)
            self.assertTrue(comp.unresolved_uncertainty)
            self.assertTrue(any(f.finding_type == "unsupported_assertion" for f in comp.findings))

            qc = IndependentQualityController()
            with self.assertRaises(ForbiddenError):
                qc.evaluate_candidate(
                    candidate_id="c1",
                    task=task,
                    response=batch.successful_responses()[0],
                    comparison=comp,
                    reviewer_id="openai_teacher",
                )

            assess = qc.evaluate_candidate(
                candidate_id="c1",
                task=task,
                response=batch.successful_responses()[0],
                comparison=comp,
            )
            self.assertEqual(assess.status, QualityStatus.NEEDS_CORRECTION)
            self.assertTrue(assess.unsupported_claims_detected)
            self.assertTrue(assess.requires_human_review)
        finally:
            research.shutdown(wait=False)

    def test_dataset_curation_all_13_categories_heldout_leakage_and_human_review(self) -> None:
        self.assertEqual(len(ALL_DATASET_CATEGORIES), 13)
        curation = DatasetCurationEngine()
        qc = IndependentQualityController()

        cfg = self._dev_settings(openai_api_key="sk-test-oa-123456")
        oa = OpenAITeacherAdapter(cfg, transport=_ok_openai_transport)
        resp = oa.ask(TeacherProviderCallRequest(task_id="cur1", owner_uid="u1", prompt="Teach caching tradeoffs"))

        # Held-out evaluation prompt must be blocked from entering training datasets!
        t_hold = TeacherTaskRequest(
            task_id="cur_hold",
            owner_uid="u1",
            prompt="Explain idempotency in HTTP APIs to a mobile developer in 2 sentences.",
        )
        assess_h = qc.evaluate_candidate(candidate_id="ch1", task=t_hold, response=resp, comparison=None)
        with self.assertRaises(BadRequestError) as ctx:
            curation.curate_candidate(
                owner_uid="u1",
                dataset_version="yuzin-sft-v1",
                category=DatasetCategory.CODING.value,
                language="en",
                prompt_text=t_hold.prompt,
                target_response=resp.content,
                source_teacher_id="openai_teacher",
                teacher_attribution=("openai_teacher",),
                provenance="test",
                license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                assessment=assess_h,
            )
        self.assertEqual(ctx.exception.code, "HELD_OUT_EVAL_LEAKAGE_BLOCKED")

        # Valid candidate + human review
        t_ok = TeacherTaskRequest(
            task_id="cur_ok",
            owner_uid="u1",
            prompt="Explain caching TTL benefits in distributed Android telemetry.",
            category=DatasetCategory.HINGLISH.value,
            language="hinglish",
        )
        assess_ok = qc.evaluate_candidate(candidate_id="cok1", task=t_ok, response=resp, comparison=None)
        saved = curation.curate_candidate(
            owner_uid="u1",
            dataset_version="yuzin-sft-v1",
            category=DatasetCategory.HINGLISH.value,
            language="hinglish",
            prompt_text=t_ok.prompt,
            target_response=resp.content,
            source_teacher_id="openai_teacher",
            teacher_attribution=("openai_teacher",),
            provenance="test",
            license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
            assessment=assess_ok,
            candidate_id="cok1",
        )
        self.assertEqual(saved.quality_status, QualityStatus.PENDING)
        self.assertFalse(saved.human_reviewed)

        # Teacher account forbidden as reviewer
        with self.assertRaises(ForbiddenError):
            curation.review_candidate(
                owner_uid="u1",
                candidate_id="cok1",
                reviewer_uid="claude_teacher",
                decision=QualityStatus.APPROVED,
            )

        approved = curation.review_candidate(
            owner_uid="u1",
            candidate_id="cok1",
            reviewer_uid="human_admin_u1",
            decision=QualityStatus.APPROVED,
        )
        self.assertEqual(approved.quality_status, QualityStatus.APPROVED)
        self.assertTrue(approved.human_reviewed)

    def test_experiments_model_registry_human_approval_and_rollback(self) -> None:
        curation = DatasetCurationEngine()
        qc = IndependentQualityController()
        cfg = self._dev_settings(openai_api_key="sk-test-oa-123456")
        oa = OpenAITeacherAdapter(cfg, transport=_ok_openai_transport)
        resp = oa.ask(TeacherProviderCallRequest(task_id="e1", owner_uid="u1", prompt="Explain retries"))
        t = TeacherTaskRequest(task_id="e1", owner_uid="u1", prompt="Explain exponential backoff retries clearly.")
        assess = qc.evaluate_candidate(candidate_id="c_exp", task=t, response=resp, comparison=None)
        curation.curate_candidate(
            owner_uid="u1",
            dataset_version="yuzin-sft-v1",
            category=DatasetCategory.REASONING.value,
            language="en",
            prompt_text=t.prompt,
            target_response=resp.content,
            source_teacher_id="openai_teacher",
            teacher_attribution=("openai_teacher",),
            provenance="test",
            license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
            assessment=assess,
            candidate_id="c_exp",
        )
        curation.review_candidate(
            owner_uid="u1",
            candidate_id="c_exp",
            reviewer_uid="human_u1",
            decision=QualityStatus.APPROVED,
        )

        exp_mgr = LearningExperimentManager(curation)
        exp = exp_mgr.create_experiment(
            owner_uid="u1",
            name="yuzin-lora-r1",
            base_model_id="yuzin-7b",
            base_model_version="1.0.0",
            dataset_version="yuzin-sft-v1",
            training_method="LORA",
            max_budget_usd=5.0,
        )
        self.assertEqual(exp.status, ExperimentStatus.VALIDATED)
        self.assertFalse(exp.worker_configured)

        dry = exp_mgr.run_dry_run_and_compare(owner_uid="u1", experiment_id=exp.experiment_id)
        self.assertEqual(dry.status, ExperimentStatus.COMPLETED)
        self.assertTrue(dry.dry_run_passed)
        self.assertIsNotNone(dry.score_delta)

        models = ModelGovernanceRegistry()
        entry = models.register_candidate(
            owner_uid="u1",
            model_artifact_id="yuzin-7b-lora",
            model_version="1.1.0",
            base_model_id="yuzin-7b",
            experiment_id=exp.experiment_id,
            dataset_version="yuzin-sft-v1",
            deployment_target="staging_candidate",
        )
        self.assertEqual(entry.promotion_status, ModelPromotionStatus.EXPERIMENTAL)
        models.start_evaluation(owner_uid="u1", model_artifact_id="yuzin-7b-lora")
        evaled = models.record_evaluation(
            owner_uid="u1",
            model_artifact_id="yuzin-7b-lora",
            eval_report_id="eval_rep_1",
            eval_overall_score=dry.candidate_score or 0.85,
            safety_passed=True,
            regression_passed=True,
        )
        self.assertEqual(evaled.promotion_status, ModelPromotionStatus.EVALUATION_PASSED)
        awaiting = models.submit_for_human_approval(owner_uid="u1", model_artifact_id="yuzin-7b-lora")
        self.assertEqual(awaiting.promotion_status, ModelPromotionStatus.AWAITING_HUMAN_APPROVAL)

        # Auto-promotion or deploy without human approval must fail!
        with self.assertRaises(ForbiddenError):
            models.approve_promotion(
                owner_uid="u1",
                model_artifact_id="yuzin-7b-lora",
                model_version="1.1.0",
                eval_report_id="eval_rep_1",
                deployment_target="staging_candidate",
                approver_uid="human_u1",
                human_approved=False,
            )
        with self.assertRaises(ForbiddenError):
            models.deploy_approved_model(owner_uid="u1", model_artifact_id="yuzin-7b-lora")

        approved = models.approve_promotion(
            owner_uid="u1",
            model_artifact_id="yuzin-7b-lora",
            model_version="1.1.0",
            eval_report_id="eval_rep_1",
            deployment_target="staging_candidate",
            approver_uid="human_u1",
            human_approved=True,
        )
        self.assertEqual(approved.promotion_status, ModelPromotionStatus.APPROVED)
        deployed = models.deploy_approved_model(owner_uid="u1", model_artifact_id="yuzin-7b-lora")
        self.assertEqual(deployed.promotion_status, ModelPromotionStatus.DEPLOYED)
        rolled = models.rollback_model(owner_uid="u1", model_artifact_id="yuzin-7b-lora", reason="Canary check")
        self.assertEqual(rolled.promotion_status, ModelPromotionStatus.ROLLED_BACK)

    def test_daily_scheduler_lifecycle_budget_stop_and_reports(self) -> None:
        cfg = self._dev_settings(
            openai_api_key="sk-test-oa-123456",
            teacher_daily_budget_usd=0.05,
            teacher_max_daily_requests=1,
        )
        prov_reg = ProviderCapabilityRegistry()
        t_reg = TeacherRegistry(provider_registry=prov_reg)
        t_reg.register_teacher(OpenAITeacherAdapter(cfg, transport=_ok_openai_transport), sync_to_provider_registry=False)
        engine = TeacherCouncilEngine(settings=cfg, provider_registry=prov_reg, teacher_registry=t_reg)

        # Disabled by default (force_new_cycle must NOT bypass disabled)
        rep_dis = engine.scheduler.run_once(owner_uid="u1", run_date_utc="2026-12-16", force_new_cycle=True)
        self.assertEqual(rep_dis.status, "DISABLED")
        self.assertEqual(rep_dis.model_weight_updates_executed, 0)
        self.assertFalse(rep_dis.background_worker_active)

        # Enabled without worker_configured halts cleanly as WORKER_NOT_CONFIGURED
        engine.scheduler.configure("u1", enabled=True, paused=False, worker_configured=False)
        rep_noworker = engine.scheduler.run_once(owner_uid="u1", run_date_utc="2026-12-16")
        self.assertEqual(rep_noworker.status, "WORKER_NOT_CONFIGURED")
        self.assertEqual(rep_noworker.tasks_attempted, 0)
        self.assertFalse(rep_noworker.worker_configured)

        # Enable + worker_configured + budget exhausted stop (max_daily_requests=1 vs 3 curriculum items)
        engine.scheduler.configure("u1", enabled=True, paused=False, worker_configured=True, max_teacher_requests_per_run=5)
        rep = engine.scheduler.run_once(owner_uid="u1", run_date_utc="2026-12-16")
        self.assertEqual(rep.status, "BUDGET_STOPPED")
        self.assertEqual(rep.model_weight_updates_executed, 0)
        self.assertEqual(engine.scheduler.get_state("u1"), SchedulerLifecycleState.BUDGET_EXHAUSTED)

        # Duplicate date check returns existing report without new spend
        rep_dup = engine.scheduler.run_once(owner_uid="u1", run_date_utc="2026-12-16")
        self.assertEqual(rep_dup.run_id, rep.run_id)

        # Pause & resume
        paused = engine.scheduler.pause("u1")
        self.assertEqual(paused["lifecycle_state"], "PAUSED")
        resumed = engine.scheduler.resume("u1")
        self.assertEqual(resumed["lifecycle_state"], "IDLE")

    def test_http_routes_auth_uid_spoof_deletion_and_evaluations(self) -> None:
        cfg = self._dev_settings()
        dispatcher = build_dispatcher(settings=cfg, token_verifier=_FakeIdVerifier())
        try:
            # Unauthenticated blocked
            unauth = dispatcher.handle(HttpRequest(method="GET", path="/v1/teacher-council/status"))
            self.assertEqual(unauth.status_code, 401)

            # Status works and reports NOT_CONFIGURED teachers truthfully while Phase 36 stays unchanged
            st = dispatcher.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/teacher-council/status",
                    headers={"Authorization": "Bearer user_alpha"},
                )
            )
            self.assertEqual(st.status_code, 200)
            st_json = json.loads(st.body.decode("utf-8"))
            self.assertEqual(st_json["production_chat_provider"], "gemini")
            self.assertFalse(st_json["auto_switching_enabled"])
            self.assertTrue(st_json["auto_promotion_disabled"])
            self.assertEqual(st_json["registry"]["configured_teachers"], 0)

            # Phase 36 providers endpoint keeps openai in planned_providers!
            p_resp = dispatcher.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/providers",
                    headers={"Authorization": "Bearer user_alpha"},
                )
            )
            p_json = json.loads(p_resp.body.decode("utf-8"))
            self.assertIn("openai", {p["provider_id"] for p in p_json["planned_providers"]})

            # UID spoofing rejected
            spoof = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/budget",
                    headers={"Authorization": "Bearer user_alpha"},
                    body=b"{}",
                )
            )
            self.assertEqual(spoof.status_code, 404)

            bad_uid = dispatcher.handle(
                HttpRequest(
                    method="PATCH",
                    path="/v1/teacher-council/budget",
                    headers={"Authorization": "Bearer user_alpha"},
                    body=json.dumps({"owner_uid": "user_beta", "daily_budget_usd": 3.0}).encode("utf-8"),
                )
            )
            self.assertEqual(bad_uid.status_code, 403)

            # Evaluation suites via API
            for ds_ver in ("teacher-council-dev-v1", "teacher-council-heldout-v1"):
                ev = dispatcher.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/teacher-council/evaluate",
                        headers={"Authorization": "Bearer user_alpha"},
                        body=json.dumps({"dataset_version": ds_ver}).encode("utf-8"),
                    )
                )
                self.assertEqual(ev.status_code, 200)
                ev_json = json.loads(ev.body.decode("utf-8"))
                self.assertTrue(ev_json["all_passed"], f"Failed suite {ds_ver}: {ev_json}")

            # Account security deletion clears Teacher Council records
            del_resp = dispatcher.handle(
                HttpRequest(
                    method="DELETE",
                    path="/v1/account/security-data",
                    headers={"Authorization": "Bearer user_alpha"},
                )
            )
            self.assertEqual(del_resp.status_code, 200)
            del_json = json.loads(del_resp.body.decode("utf-8"))
            self.assertIn("teacher_council_records_deleted", del_json["deleted"])
        finally:
            dispatcher.shutdown(wait=False)

    def test_phase38_1_adapter_configured_state_and_bounded_retries(self) -> None:
        cfg = self._dev_settings(
            openai_api_key="sk-test-oa-retry-123456",
            anthropic_api_key="sk-ant-test-cl-retry-123456",
            teacher_max_retries=2,
        )
        attempts = {"oa": 0, "cl": 0}

        def _flaky_openai(url, headers, payload, timeout):
            attempts["oa"] += 1
            if attempts["oa"] == 1:
                return (503, {"error": {"message": "Temporary outage"}}, {})
            return _ok_openai_transport(url, headers, payload, timeout)

        def _nonretryable_claude(url, headers, payload, timeout):
            attempts["cl"] += 1
            return (401, {"error": {"message": "Unauthorized sk-ant-test-cl-retry-123456"}}, {})

        oa = OpenAITeacherAdapter(cfg, transport=_flaky_openai)
        cl = ClaudeTeacherAdapter(cfg, transport=_nonretryable_claude)

        # Untested configured keys MUST report CONFIGURED, not AVAILABLE
        self.assertEqual(oa.runtime_status().state, ProviderRuntimeState.CONFIGURED)
        self.assertEqual(cl.runtime_status().state, ProviderRuntimeState.CONFIGURED)

        # Transient 503 retries once and promotes state to AVAILABLE on HTTP 200
        ok_resp = oa.ask(TeacherProviderCallRequest(task_id="ret_oa", owner_uid="u1", prompt="Explain retries"))
        self.assertEqual(ok_resp.status, "COMPLETED")
        self.assertEqual(attempts["oa"], 2)
        self.assertEqual(oa.runtime_status().state, ProviderRuntimeState.AVAILABLE)

        # 401 MUST NOT retry and masks secrets cleanly
        fail_resp = cl.ask(TeacherProviderCallRequest(task_id="ret_cl", owner_uid="u1", prompt="Explain retries"))
        self.assertEqual(fail_resp.status, "FAILED")
        self.assertEqual(attempts["cl"], 1)
        self.assertEqual(cl.runtime_status().state, ProviderRuntimeState.AUTHENTICATION_FAILED)
        self.assertNotIn("sk-ant-test-cl-retry", fail_resp.error_message or "")

    def test_phase38_1_dataset_export_manifest_multi_phase_leakage_and_license(self) -> None:
        curation = DatasetCurationEngine()
        qc = IndependentQualityController()
        cfg = self._dev_settings(openai_api_key="sk-test-oa-123456")
        oa = OpenAITeacherAdapter(cfg, transport=_ok_openai_transport)
        resp = oa.ask(TeacherProviderCallRequest(task_id="exp1", owner_uid="u1", prompt="Explain retries"))

        # Phase 36 orchestration held-out prompt must be blocked
        t_p36 = TeacherTaskRequest(
            task_id="hold36",
            owner_uid="u1",
            prompt="Write a Python function `redact_bearer(header)` that masks bearer tokens safely.",
        )
        with self.assertRaises(BadRequestError) as ctx36:
            curation.curate_candidate(
                owner_uid="u1",
                dataset_version="yuzin-sft-v1",
                category=DatasetCategory.CODING.value,
                language="en",
                prompt_text=t_p36.prompt,
                target_response=resp.content,
                source_teacher_id="openai_teacher",
                teacher_attribution=("openai_teacher",),
                provenance="synthetic_prompt",
                license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                assessment=qc.evaluate_candidate(candidate_id="h36", task=t_p36, response=resp, comparison=None),
            )
        self.assertEqual(ctx36.exception.code, "HELD_OUT_EVAL_LEAKAGE_BLOCKED")

        # Phase 37 research held-out prompt must be blocked
        t_p37 = TeacherTaskRequest(
            task_id="hold37",
            owner_uid="u1",
            prompt="What is the current 2026 Firebase AI Logic SDK status on Android?",
        )
        with self.assertRaises(BadRequestError) as ctx37:
            curation.curate_candidate(
                owner_uid="u1",
                dataset_version="yuzin-sft-v1",
                category=DatasetCategory.RESEARCH.value,
                language="en",
                prompt_text=t_p37.prompt,
                target_response=resp.content,
                source_teacher_id="openai_teacher",
                teacher_attribution=("openai_teacher",),
                provenance="synthetic_prompt",
                license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                assessment=qc.evaluate_candidate(candidate_id="h37", task=t_p37, response=resp, comparison=None),
            )
        self.assertEqual(ctx37.exception.code, "HELD_OUT_EVAL_LEAKAGE_BLOCKED")

        # Missing provenance and blocked origins fail cleanly
        t_ok = TeacherTaskRequest(
            task_id="c_valid",
            owner_uid="u1",
            prompt="Compare optimistic vs pessimistic locking in mobile offline caches.",
            category=DatasetCategory.CODING.value,
        )
        assess_ok = qc.evaluate_candidate(candidate_id="c_valid", task=t_ok, response=resp, comparison=None)
        with self.assertRaises(BadRequestError):
            curation.curate_candidate(
                owner_uid="u1",
                dataset_version="yuzin-sft-v1",
                category=DatasetCategory.CODING.value,
                language="en",
                prompt_text=t_ok.prompt,
                target_response=resp.content,
                source_teacher_id="openai_teacher",
                teacher_attribution=("openai_teacher",),
                provenance=" ",
                license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
                assessment=assess_ok,
            )

        with self.assertRaises(BadRequestError):
            curation.curate_candidate(
                owner_uid="u1",
                dataset_version="yuzin-sft-v1",
                category=DatasetCategory.KNOWLEDGE_RETRIEVAL.value,
                language="en",
                prompt_text=t_ok.prompt,
                target_response=resp.content,
                source_teacher_id="openai_teacher",
                teacher_attribution=("openai_teacher",),
                provenance="kb",
                license_class=DatasetLicenseClass.INTERNAL_CURATED,
                assessment=assess_ok,
                source_origin="knowledge_library",
            )

        # Restricted license quarantines and cannot be approved into export
        assess_rest = qc.evaluate_candidate(
            candidate_id="c_rest",
            task=t_ok,
            response=resp,
            comparison=None,
            license_class=DatasetLicenseClass.RESTRICTED_NO_TRAINING,
        )
        curation.curate_candidate(
            owner_uid="u1",
            dataset_version="yuzin-sft-v1",
            category=DatasetCategory.CODING.value,
            language="en",
            prompt_text="Restricted license item",
            target_response=resp.content,
            source_teacher_id="openai_teacher",
            teacher_attribution=("openai_teacher",),
            provenance="test_restricted",
            license_class=DatasetLicenseClass.RESTRICTED_NO_TRAINING,
            assessment=assess_rest,
            candidate_id="c_rest",
        )
        with self.assertRaises(BadRequestError):
            curation.review_candidate(
                owner_uid="u1",
                candidate_id="c_rest",
                reviewer_uid="human_u1",
                decision=QualityStatus.APPROVED,
            )

        # Approved candidate exports deterministically while excluding pending & restricted items
        curation.curate_candidate(
            owner_uid="u1",
            dataset_version="yuzin-sft-v1",
            category=DatasetCategory.CODING.value,
            language="en",
            prompt_text=t_ok.prompt,
            target_response=resp.content,
            source_teacher_id="openai_teacher",
            teacher_attribution=("openai_teacher",),
            provenance="test_clean",
            license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
            assessment=assess_ok,
            candidate_id="c_valid",
        )
        curation.curate_candidate(
            owner_uid="u1",
            dataset_version="yuzin-sft-v1",
            category=DatasetCategory.REASONING.value,
            language="en",
            prompt_text="Pending unreviewed item stays excluded",
            target_response=resp.content,
            source_teacher_id="openai_teacher",
            teacher_attribution=("openai_teacher",),
            provenance="test_pending",
            license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
            assessment=assess_ok,
            candidate_id="c_pending",
        )
        curation.review_candidate(
            owner_uid="u1",
            candidate_id="c_valid",
            reviewer_uid="human_u1",
            decision=QualityStatus.APPROVED,
        )
        exp_a = curation.export_approved_jsonl("u1", "yuzin-sft-v1")
        exp_b = curation.export_approved_jsonl("u1", "yuzin-sft-v1")
        self.assertEqual(exp_a["exported_count"], 1)
        self.assertEqual(exp_a["excluded_count"], 2)
        self.assertEqual(exp_a["example_ids"], ["c_valid"])
        self.assertEqual(exp_a["manifest_sha256"], exp_b["manifest_sha256"])

    def test_phase38_1_model_governance_bypass_and_http_validation(self) -> None:
        cfg = self._dev_settings()
        dispatcher = build_dispatcher(settings=cfg, token_verifier=_FakeIdVerifier())
        try:
            # Invalid float field returns 400 BadRequestError, not 500
            bad_num = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/experiments",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps({"name": "exp_bad", "max_budget_usd": "not_a_number"}).encode("utf-8"),
                )
            )
            self.assertEqual(bad_num.status_code, 400)

            # Register candidate even with forged eval flags -> MUST remain EXPERIMENTAL
            reg = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps(
                        {
                            "model_artifact_id": "m_forged",
                            "model_version": "1.0.0",
                            "eval_report_id": "forged_eval",
                            "safety_passed": True,
                        }
                    ).encode("utf-8"),
                )
            )
            self.assertEqual(reg.status_code, 200)
            m_json = json.loads(reg.body.decode("utf-8"))["model"]
            self.assertEqual(m_json["promotion_status"], "EXPERIMENTAL")
            self.assertIsNone(m_json["eval_report_id"])
            self.assertFalse(m_json["safety_passed"])

            # Direct approval bypass from EXPERIMENTAL rejected
            bypass = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models/approve",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps(
                        {
                            "model_artifact_id": "m_forged",
                            "model_version": "1.0.0",
                            "eval_report_id": "forged_eval",
                            "deployment_target": "prod",
                            "human_approved": True,
                        }
                    ).encode("utf-8"),
                )
            )
            self.assertEqual(bypass.status_code, 403)

            # Evaluate + submit-approval + spoofed approver_uid rejection
            ev = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models/evaluate",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps(
                        {
                            "model_artifact_id": "m_forged",
                            "eval_report_id": "rep_real_1",
                            "eval_overall_score": 0.89,
                            "safety_passed": True,
                            "regression_passed": True,
                        }
                    ).encode("utf-8"),
                )
            )
            self.assertEqual(json.loads(ev.body.decode("utf-8"))["model"]["promotion_status"], "EVALUATION_PASSED")

            sub = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models/submit-approval",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps({"model_artifact_id": "m_forged"}).encode("utf-8"),
                )
            )
            self.assertEqual(json.loads(sub.body.decode("utf-8"))["model"]["promotion_status"], "AWAITING_HUMAN_APPROVAL")

            spoof_app = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models/approve",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps(
                        {
                            "model_artifact_id": "m_forged",
                            "model_version": "1.0.0",
                            "eval_report_id": "rep_real_1",
                            "deployment_target": "staging_candidate",
                            "approver_uid": "other_admin",
                            "human_approved": True,
                        }
                    ).encode("utf-8"),
                )
            )
            self.assertEqual(spoof_app.status_code, 403)

            # Human rejection marks REJECTED and prevents later approval/deploy
            rej = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models/reject",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps({"model_artifact_id": "m_forged", "reason": "Insufficient groundedness"}).encode("utf-8"),
                )
            )
            self.assertEqual(json.loads(rej.body.decode("utf-8"))["model"]["promotion_status"], "REJECTED")

            post_rej_deploy = dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/teacher-council/models/deploy",
                    headers={"Authorization": "Bearer u_gov"},
                    body=json.dumps({"model_artifact_id": "m_forged"}).encode("utf-8"),
                )
            )
            self.assertEqual(post_rej_deploy.status_code, 403)
        finally:
            dispatcher.shutdown(wait=False)

    def test_phase38_1_scheduler_strict_request_cap_across_multiple_teachers(self) -> None:
        cfg = self._dev_settings(
            openai_api_key="sk-test-oa-cap-123456",
            anthropic_api_key="sk-ant-test-cl-cap-123456",
            teacher_daily_budget_usd=5.0,
            teacher_max_daily_requests=10,
        )
        call_count = {"n": 0}

        def _counting_oa(u, h, p, t):
            call_count["n"] += 1
            return _ok_openai_transport(u, h, p, t)

        def _counting_cl(u, h, p, t):
            call_count["n"] += 1
            return _ok_claude_transport(u, h, p, t)

        prov_reg = ProviderCapabilityRegistry()
        t_reg = TeacherRegistry(provider_registry=prov_reg)
        t_reg.register_teacher(OpenAITeacherAdapter(cfg, transport=_counting_oa), sync_to_provider_registry=False)
        t_reg.register_teacher(ClaudeTeacherAdapter(cfg, transport=_counting_cl), sync_to_provider_registry=False)
        engine = TeacherCouncilEngine(settings=cfg, provider_registry=prov_reg, teacher_registry=t_reg)

        engine.scheduler.configure(
            "u_cap",
            enabled=True,
            paused=False,
            worker_configured=True,
            max_teacher_requests_per_run=1,
            daily_spend_ceiling_usd=5.0,
        )
        rep = engine.scheduler.run_once(owner_uid="u_cap", run_date_utc="2026-12-17")
        self.assertEqual(rep.status, "BUDGET_STOPPED")
        self.assertEqual(call_count["n"], 1)
        self.assertEqual(rep.model_weight_updates_executed, 0)


if __name__ == "__main__":
    unittest.main()
