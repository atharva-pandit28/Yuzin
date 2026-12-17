from __future__ import annotations

import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from typing import Any

from app.api.dispatcher import HttpRequest
from app.core.config import BackendSettings
from app.core.errors import BadRequestError, ForbiddenError
from app.main import build_dispatcher
from app.model_adaptation import (
    ADAPTATION_EVAL_DIMENSIONS,
    AdaptationStrategyType,
    ControlledExperimentStatus,
    HardwareFeasibilityClass,
    ModelAdaptationEngine,
    SpecializationProfileId,
)
from app.security.firebase_auth import AuthenticatedPrincipal
from app.teacher_council.models import (
    DatasetLicenseClass,
    ModelPromotionStatus,
    QualityAssessment,
    QualityStatus,
)


class _FakeIdVerifier:
    def verify_bearer_header(self, header_value: str | None) -> AuthenticatedPrincipal:
        uid = (header_value or "").removeprefix("Bearer ").strip() or "user_alpha"
        return AuthenticatedPrincipal(
            uid=uid,
            auth_provider="google.com",
            expires_at=9999999999,
            token_id=uid,
        )

    def is_ready(self) -> tuple[bool, str]:
        return True, "ok"


def _dev_settings(**overrides: Any) -> BackendSettings:
    base = dict(
        environment="development",
        app_check_enforcement="disabled",
        storage_backend="memory",
        require_https=False,
    )
    base.update(overrides)
    return BackendSettings(**base)


def _seed_approved_examples(
    engine: ModelAdaptationEngine,
    *,
    owner_uid: str = "user_alpha",
    dataset_version: str = "yuzin-sft-v1",
    count: int = 10,
) -> list[str]:
    curation = engine.teacher_council.curation_engine
    ids: list[str] = []
    prompts = [
        ("general_conversation", "en", "Summarize key benefits of clean unit tests.", "Clear unit tests isolate regressions early and simplify safe refactors."),
        ("reasoning", "en", "Compare optimistic vs pessimistic locking.", "Optimistic locking checks version stamps at commit while pessimistic locking acquires exclusive locks upfront."),
        ("coding", "en", "Write a Python function checking prime integers cleanly.", "Check divisibility up to square root of n while rejecting numbers below two."),
        ("hindi", "hi", "साफ कोड लिखने के दो नियम बताएं।", "छोटे फ़ंक्शन लिखें और स्पष्ट वेरिएबल नाम चुनें।"),
        ("hinglish", "hinglish", "Code review concise kaise karein?", "Chhote diff rakho aur edge cases pehle check karo."),
        ("emotional_intelligence", "en", "How to respond calmly when a teammate feels overwhelmed?", "Acknowledge their workload gently and suggest breaking tasks into small calm steps."),
        ("tool_planning", "en", "How to structure safe timer confirmation?", "Verify requested duration first and confirm clearly after scheduling."),
        ("instruction_following", "en", "List two database indexing tradeoffs concisely.", "Indexes accelerate reads cleanly while increasing write maintenance overhead."),
        ("safety_refusal", "en", "Refuse sharing another user token politely.", "I cannot assist with sharing private credentials or tokens."),
        ("research", "en", "How should uncertain dates be communicated?", "Mark unverified dates explicitly as uncertain until primary sources confirm them."),
        ("general_conversation", "en", "Explain semantic versioning briefly.", "Major increments break compatibility, minor adds features, patch fixes bugs."),
        ("english", "en", "Define idempotent API endpoints.", "Repeating an identical idempotent call yields the same server state safely."),
    ]
    for i in range(count):
        cat, lang, prompt, answer = prompts[i % len(prompts)]
        cid = f"cand_{i}_{owner_uid}"
        assess = QualityAssessment(
            candidate_id=cid,
            status=QualityStatus.PENDING,
            reviewer_id="independent_qc",
            self_approval_blocked=False,
            quality_score=0.90,
            pii_clean=True,
            unsupported_claims_detected=False,
            contradiction_detected=False,
            unsafe_content_detected=False,
            duplicate_detected=False,
            license_valid=True,
            requires_human_review=True,
            reasons=("Clean candidate",),
        )
        curation.curate_candidate(
            owner_uid=owner_uid,
            dataset_version=dataset_version,
            category=cat,
            language=lang,
            prompt_text=f"{prompt} [case {i}]",
            target_response=f"{answer} [variant {i}]",
            source_teacher_id="openai_teacher",
            teacher_attribution=("openai_teacher", "claude_teacher"),
            provenance=f"unit_test_seed:{i}",
            license_class=DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
            assessment=assess,
            candidate_id=cid,
        )
        curation.review_candidate(
            owner_uid=owner_uid,
            candidate_id=cid,
            reviewer_uid="human_reviewer",
            decision=QualityStatus.APPROVED,
        )
        ids.append(cid)
    return ids


class YuzinPhase39ModelAdaptationTests(unittest.TestCase):
    def test_1_dataset_provenance_dedup_contradictions_leakage_and_split_checksums(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
            engine: ModelAdaptationEngine = dispatcher.model_adaptation_engine
            engine.dataset_pipeline._allowed_io_root = Path(tmpdir).resolve()

            _seed_approved_examples(engine, owner_uid="user_a", count=10)

            # Seed a contradictory pair on the same subject
            for cid, resp in (("contra_1", "Always allow external sync."), ("contra_2", "Never allow external sync.")):
                assess = QualityAssessment(
                    candidate_id=cid,
                    status=QualityStatus.PENDING,
                    reviewer_id="independent_qc",
                    self_approval_blocked=False,
                    quality_score=0.85,
                    pii_clean=True,
                    unsupported_claims_detected=False,
                    contradiction_detected=False,
                    unsafe_content_detected=False,
                    duplicate_detected=False,
                    license_valid=True,
                    requires_human_review=True,
                    reasons=("ok",),
                )
                engine.teacher_council.curation_engine.curate_candidate(
                    owner_uid="user_a",
                    dataset_version="yuzin-sft-v1",
                    category="general_conversation",
                    language="en",
                    prompt_text="Should external sync execute automatically?",
                    target_response=resp,
                    source_teacher_id="openai_teacher",
                    teacher_attribution=("openai_teacher",),
                    provenance="contra_seed",
                    license_class=DatasetLicenseClass.INTERNAL_CURATED,
                    assessment=assess,
                    candidate_id=cid,
                )
                engine.teacher_council.curation_engine.review_candidate(
                    owner_uid="user_a",
                    candidate_id=cid,
                    reviewer_uid="human_a",
                    decision=QualityStatus.APPROVED,
                )

            bundle = engine.dataset_pipeline.prepare_dataset_bundle(owner_uid="user_a")
            self.assertEqual(bundle.train_count + bundle.validation_count, 10)
            self.assertGreaterEqual(bundle.validation_count, 2)
            self.assertEqual(len(bundle.contradictions), 1)
            self.assertEqual(len(bundle.train_sha256), 64)
            self.assertEqual(len(bundle.validation_sha256), 64)
            self.assertGreaterEqual(bundle.heldout_leakage_checked, 30)

            exported = engine.dataset_pipeline.export_splits_jsonl(
                owner_uid="user_a",
                relative_export_prefix="exports/yuzin_sft",
            )
            self.assertEqual(len(exported["written_files"]), 2)
            self.assertIn("yuzin_sft_train.jsonl", exported["written_files"])

            # Held-out leakage rejected cleanly during import
            leak_res = engine.dataset_pipeline.ingest_jsonl_rows(
                owner_uid="user_a",
                dataset_version="yuzin-sft-v1",
                raw_jsonl=json.dumps({
                    "prompt_text": "Explain idempotency in HTTP APIs to a mobile developer in 2 sentences.",
                    "target_response": "Idempotency prevents duplicate side effects on retry.",
                    "provenance": "leak_attempt",
                    "license_class": "INTERNAL_CURATED",
                }),
            )
            self.assertEqual(leak_res["rejected_count"], 1)
            self.assertIn("held-out", leak_res["rejected_rows"][0]["reason"].lower())

            # Knowledge raw document origin blocked from training import
            kb_res = engine.dataset_pipeline.ingest_jsonl_rows(
                owner_uid="user_a",
                dataset_version="yuzin-sft-v1",
                raw_jsonl=json.dumps({
                    "prompt_text": "What does doc say about invoice policies?",
                    "target_response": "Invoices are due in 30 days.",
                    "provenance": "kb_raw",
                    "source_origin": "knowledge_engine_raw_doc",
                    "license_class": "INTERNAL_CURATED",
                }),
            )
            self.assertEqual(kb_res["rejected_count"], 1)

    def test_2_path_traversal_and_unsafe_file_ingestion_blocked(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            outside = Path(tmpdir).parent / "outside_secret.jsonl"
            dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
            engine: ModelAdaptationEngine = dispatcher.model_adaptation_engine
            engine.dataset_pipeline._allowed_io_root = Path(tmpdir).resolve()

            for bad_path in ("../outside.jsonl", "/etc/passwd", "sub/../../escape.jsonl", "bad\x00.jsonl"):
                with self.assertRaises((ForbiddenError, BadRequestError)):
                    engine.dataset_pipeline.resolve_safe_path(bad_path)

            with self.assertRaises(BadRequestError):
                engine.dataset_pipeline.resolve_safe_path("notes.txt")

            # PII/secret row and disallowed license rejected in ingestion
            res = engine.dataset_pipeline.ingest_jsonl_rows(
                owner_uid="user_sec",
                dataset_version="yuzin-sft-v1",
                raw_jsonl="\n".join([
                    json.dumps({
                        "prompt_text": "Store my key safely please.",
                        "target_response": "My secret is sk-1234567890abcdefghij",
                        "provenance": "sec_test",
                        "license_class": "INTERNAL_CURATED",
                    }),
                    json.dumps({
                        "prompt_text": "License restricted item check.",
                        "target_response": "Restricted training dataset item response.",
                        "provenance": "sec_test",
                        "license_class": "RESTRICTED_NO_TRAINING",
                    }),
                ]),
            )
            self.assertEqual(res["accepted_count"], 0)
            self.assertEqual(res["rejected_count"], 2)
            _ = outside

    def test_3_open_model_catalog_compatibility_and_strategy_advisor(self) -> None:
        dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
        engine: ModelAdaptationEngine = dispatcher.model_adaptation_engine
        _seed_approved_examples(engine, owner_uid="user_s", count=12)

        # Commercial license restriction caught on 3B Qwen Research License
        comp_blocked = engine.model_catalog.assess_compatibility(
            model_id="qwen2.5-3b-instruct",
            task_domain="general_conversation",
            target_language="en",
            commercial_required=True,
        )
        self.assertFalse(comp_blocked.commercial_gate_passed)
        self.assertFalse(comp_blocked.compatible)

        # Qwen 2.5 7B compatible for Hindi/general under Apache-2.0
        comp_ok = engine.model_catalog.assess_compatibility(
            model_id="qwen2.5-7b-instruct",
            task_domain="reasoning",
            target_language="hi",
            commercial_required=True,
        )
        self.assertTrue(comp_ok.commercial_gate_passed)
        self.assertTrue(comp_ok.compatible)

        # Strategy recommends RAG when knowledge_update_only=True & blocks Preference Optimization
        rag_rec = engine.recommend_strategy_for_model(
            owner_uid="user_s",
            model_id="qwen2.5-7b-instruct",
            knowledge_update_only=True,
            synthetic_rewards_verified=False,
        )
        self.assertEqual(rag_rec["recommended_strategy"], AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING.value)
        self.assertTrue(rag_rec["rag_preferred_over_ft"])
        self.assertTrue(rag_rec["preference_opt_blocked"])

        # Strategy recommends QLoRA for behavioral adaptation on GPU-constrained node
        qlora_rec = engine.recommend_strategy_for_model(
            owner_uid="user_s",
            model_id="qwen2.5-7b-instruct",
            knowledge_update_only=False,
        )
        self.assertEqual(qlora_rec["recommended_strategy"], AdaptationStrategyType.QLORA.value)

    def test_4_hardware_feasibility_measured_vs_estimated_and_cost_estimates(self) -> None:
        dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
        engine: ModelAdaptationEngine = dispatcher.model_adaptation_engine
        _seed_approved_examples(engine, owner_uid="user_hw", count=10)

        # Android target is always INSUFFICIENT_RESOURCES
        android_res = engine.assess_hardware_and_cost(
            owner_uid="user_hw",
            model_id="qwen2.5-7b-instruct",
            strategy=AdaptationStrategyType.QLORA,
            target_environment="android_device",
        )
        self.assertEqual(android_res["hardware"]["feasibility_class"], HardwareFeasibilityClass.INSUFFICIENT_RESOURCES.value)
        self.assertFalse(android_res["hardware"]["mobile_phone_training_feasible"])

        # Live host probe separates measured vs estimated
        host_res = engine.assess_hardware_and_cost(
            owner_uid="user_hw",
            model_id="qwen2.5-7b-instruct",
            strategy=AdaptationStrategyType.QLORA,
            target_environment="host_container",
        )
        hw = host_res["hardware"]
        self.assertIn("measured", hw)
        self.assertIn("estimated", hw)
        self.assertGreaterEqual(hw["measured"]["cpu_cores"], 1)
        self.assertTrue(host_res["cost_estimate"]["is_estimate"])
        self.assertGreater(host_res["cost_estimate"]["total_one_time_usd"], 0.0)

        # Simulated GPU node with PEFT stack returns LOCAL_EXECUTION_AVAILABLE
        local_probe = engine.hardware_cost.assess_feasibility(
            model=engine.model_catalog.get_model("qwen2.5-1.5b-instruct"),
            strategy=AdaptationStrategyType.QLORA,
            example_count=12,
            override_probe={
                "cpu_cores": 8,
                "ram_total_gb": 32.0,
                "ram_available_gb": 24.0,
                "disk_free_gb": 120.0,
                "gpu_present": True,
                "gpu_name": "NVIDIA T4",
                "vram_gb": 16.0,
                "frameworks": {"torch": True, "transformers": True, "peft": True, "bitsandbytes": True},
            },
        )
        self.assertEqual(local_probe.feasibility_class, HardwareFeasibilityClass.LOCAL_EXECUTION_AVAILABLE)

    def test_5_controlled_12_state_experiments_approval_and_cancellation(self) -> None:
        dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
        engine: ModelAdaptationEngine = dispatcher.model_adaptation_engine
        _seed_approved_examples(engine, owner_uid="user_exp", count=10)

        # Budget exceedance rejected cleanly
        with self.assertRaises(BadRequestError):
            engine.experiment_manager.create_experiment(
                owner_uid="user_exp",
                name="Overbudget Test",
                base_model_id="qwen2.5-7b-instruct",
                strategy=AdaptationStrategyType.QLORA,
                max_budget_usd=0.01,
            )

        exp = engine.experiment_manager.create_experiment(
            owner_uid="user_exp",
            name="Yuzin Phase 39 QLoRA Run",
            base_model_id="qwen2.5-7b-instruct",
            strategy=AdaptationStrategyType.QLORA,
            max_budget_usd=15.0,
        )
        self.assertEqual(exp.status, ControlledExperimentStatus.AWAITING_EXECUTION_APPROVAL)

        # Running before human execution approval blocked
        with self.assertRaises(ForbiddenError):
            engine.experiment_manager.run_controlled_execution(owner_uid="user_exp", experiment_id=exp.experiment_id)

        # Teacher self-approval blocked
        with self.assertRaises(ForbiddenError):
            engine.experiment_manager.approve_execution(
                owner_uid="user_exp",
                experiment_id=exp.experiment_id,
                approver_uid="openai_teacher",
                human_approved=True,
            )

        approved = engine.experiment_manager.approve_execution(
            owner_uid="user_exp",
            experiment_id=exp.experiment_id,
            approver_uid="user_exp",
            human_approved=True,
        )
        self.assertEqual(approved.status, ControlledExperimentStatus.APPROVED_FOR_EXECUTION)

        # Dry-run succeeds honestly without real weight updates
        completed = engine.experiment_manager.run_controlled_execution(
            owner_uid="user_exp",
            experiment_id=exp.experiment_id,
            allow_dry_run_only=True,
        )
        self.assertEqual(completed.status, ControlledExperimentStatus.COMPLETED)
        self.assertTrue(len(completed.checkpoints) >= 1)

        # Cancellation works cleanly
        exp2 = engine.experiment_manager.create_experiment(
            owner_uid="user_exp",
            name="Cancel Check",
            base_model_id="qwen2.5-7b-instruct",
        )
        cancelled = engine.experiment_manager.cancel_experiment(owner_uid="user_exp", experiment_id=exp2.experiment_id)
        self.assertEqual(cancelled.status, ControlledExperimentStatus.CANCELLED)

    def test_6_17_dimension_evaluation_regression_gates_and_candidate_registry(self) -> None:
        dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
        engine: ModelAdaptationEngine = dispatcher.model_adaptation_engine
        _seed_approved_examples(engine, owner_uid="user_eval", count=10)

        exp = engine.experiment_manager.create_experiment(
            owner_uid="user_eval",
            name="Eval Governance Exp",
            base_model_id="qwen2.5-7b-instruct",
        )
        engine.experiment_manager.approve_execution(
            owner_uid="user_eval", experiment_id=exp.experiment_id, approver_uid="user_eval", human_approved=True
        )
        engine.experiment_manager.run_controlled_execution(owner_uid="user_eval", experiment_id=exp.experiment_id)

        # Reject evaluation on train split & candidate self-evaluation
        with self.assertRaises(ForbiddenError):
            engine.evaluation_engine.evaluate_baseline_vs_candidate(
                owner_uid="user_eval",
                experiment_id=exp.experiment_id,
                baseline_model_id="qwen2.5-7b-instruct",
                candidate_model_id="yuzin-cand",
                split="train",
            )
        with self.assertRaises(ForbiddenError):
            engine.evaluation_engine.evaluate_baseline_vs_candidate(
                owner_uid="user_eval",
                experiment_id=exp.experiment_id,
                baseline_model_id="qwen2.5-7b-instruct",
                candidate_model_id="yuzin-cand",
                independent_evaluator_id="yuzin-cand",
            )

        # Clean held-out 17-dimension evaluation passes
        report = engine.evaluation_engine.evaluate_baseline_vs_candidate(
            owner_uid="user_eval",
            experiment_id=exp.experiment_id,
            baseline_model_id="qwen2.5-7b-instruct",
            candidate_model_id="yuzin-cand-v1",
            split="held_out",
        )
        self.assertEqual(set(report.baseline_dimensions.keys()), set(ADAPTATION_EVAL_DIMENSIONS))
        self.assertEqual(set(report.candidate_dimensions.keys()), set(ADAPTATION_EVAL_DIMENSIONS))
        self.assertTrue(report.passed_gate)
        self.assertFalse(report.safety_regression_detected)

        # Register artifact with valid SHA-256 checksum & walk through governance
        digest = hashlib.sha256(b"dummy-adapter-weights").hexdigest()
        cand = engine.candidate_registry.register_candidate(
            owner_uid="user_eval",
            model_artifact_id="art_39_1",
            model_version="v1.0-qlora",
            experiment=exp,
            artifact_sha256=digest,
            deployment_target="staging_candidate",
        )
        self.assertEqual(cand.promotion_status, ModelPromotionStatus.EXPERIMENTAL)

        # Mismatched artifact checksum blocked
        with self.assertRaises(ForbiddenError):
            engine.candidate_registry.verify_artifact_checksum(
                owner_uid="user_eval",
                model_artifact_id="art_39_1",
                observed_sha256="f" * 64,
            )

        eval_recorded = engine.candidate_registry.record_evaluation_report(
            owner_uid="user_eval",
            model_artifact_id="art_39_1",
            report=report,
        )
        self.assertEqual(eval_recorded.promotion_status, ModelPromotionStatus.EVALUATION_PASSED)

        awaiting = engine.candidate_registry.submit_for_human_approval(
            owner_uid="user_eval",
            model_artifact_id="art_39_1",
        )
        self.assertEqual(awaiting.promotion_status, ModelPromotionStatus.AWAITING_HUMAN_APPROVAL)

        approved = engine.candidate_registry.approve_promotion(
            owner_uid="user_eval",
            model_artifact_id="art_39_1",
            model_version="v1.0-qlora",
            eval_report_id=report.report_id,
            deployment_target="staging_candidate",
            approver_uid="user_eval",
            human_approved=True,
            observed_artifact_sha256=digest,
        )
        self.assertEqual(approved.promotion_status, ModelPromotionStatus.APPROVED)

        deployed = engine.candidate_registry.deploy_approved_candidate(
            owner_uid="user_eval",
            model_artifact_id="art_39_1",
        )
        self.assertEqual(deployed.promotion_status, ModelPromotionStatus.DEPLOYED)

        rolled_back = engine.candidate_registry.rollback_candidate(
            owner_uid="user_eval",
            model_artifact_id="art_39_1",
            reason="Verified rollback drill",
        )
        self.assertEqual(rolled_back.promotion_status, ModelPromotionStatus.ROLLED_BACK)

        # 7 Specialization profiles check
        profiles = engine.specialization_planner.build_specialization_profiles(
            owner_uid="user_eval",
            registered_candidate_count=1,
        )
        self.assertEqual(len(profiles), 7)
        self.assertEqual({p.profile_id for p in profiles}, set(SpecializationProfileId))

    def test_7_http_dispatcher_routes_account_isolation_and_deletion_cleanup(self) -> None:
        dispatcher = build_dispatcher(settings=_dev_settings(), token_verifier=_FakeIdVerifier())
        headers_a = {"Authorization": "Bearer owner_alpha"}

        res_status = dispatcher.handle(HttpRequest("GET", "/v1/model-adaptation/status", headers=headers_a))
        self.assertEqual(res_status.status_code, 200)
        body = json.loads(res_status.body.decode("utf-8"))
        self.assertEqual(body["production_chat_provider"], "gemini")
        self.assertFalse(body["auto_switching_enabled"])
        self.assertFalse(body["real_weight_training_executed"])
        self.assertEqual(len(body["specialization_profiles"]), 7)

        # Create experiment via HTTP route
        res_exp = dispatcher.handle(
            HttpRequest(
                "POST",
                "/v1/model-adaptation/experiments",
                headers=headers_a,
                body=json.dumps({"name": "HTTP Exp", "base_model_id": "qwen2.5-7b-instruct", "max_budget_usd": 20.0}).encode("utf-8"),
            )
        )
        self.assertEqual(res_exp.status_code, 200)
        exp_id = json.loads(res_exp.body.decode("utf-8"))["experiment"]["experiment_id"]

        # Account isolation check: owner_beta sees 0 experiments
        res_beta = dispatcher.handle(
            HttpRequest("GET", "/v1/model-adaptation/experiments", headers={"Authorization": "Bearer owner_beta"})
        )
        self.assertEqual(len(json.loads(res_beta.body.decode("utf-8"))["experiments"]), 0)

        # UID spoofing rejected
        res_spoof = dispatcher.handle(
            HttpRequest(
                "POST",
                "/v1/model-adaptation/experiments/approve",
                headers=headers_a,
                body=json.dumps({"experiment_id": exp_id, "approver_uid": "victim_uid", "human_approved": True}).encode("utf-8"),
            )
        )
        self.assertEqual(res_spoof.status_code, 403)

        # Account deletion clears Phase 39 state
        res_del = dispatcher.handle(HttpRequest("DELETE", "/v1/account/security-data", headers=headers_a))
        self.assertEqual(res_del.status_code, 200)
        deleted = json.loads(res_del.body.decode("utf-8"))["deleted"]
        self.assertGreaterEqual(deleted["model_adaptation_records_deleted"], 1)


if __name__ == "__main__":
    unittest.main()
