from __future__ import annotations

from typing import Any

from app.core.config import BackendSettings
from app.evaluation.datasets import EvaluationDatasetRegistry
from app.evaluation.scoring import EvaluationScoringEngine
from app.model_adaptation.dataset_pipeline import AdaptationDatasetPipeline
from app.model_adaptation.evaluation_suite import AdaptationEvaluationEngine
from app.model_adaptation.experiment_runner import ControlledExperimentManager
from app.model_adaptation.hardware_cost import HardwareAndCostEngine
from app.model_adaptation.model_catalog import OpenModelCatalog
from app.model_adaptation.models import AdaptationStrategyType
from app.model_adaptation.registry_governance import AdaptationCandidateRegistry
from app.model_adaptation.specialization import YuzinSpecializationPlanner
from app.teacher_council.engine import TeacherCouncilEngine


class ModelAdaptationEngine:
    """
    Phase 39 Facade unifying Dataset Intelligence, Open Model Catalog, Strategy Advisor,
    Hardware & Cost Feasibility, 12-State Controlled Experiments, 17-Dimension Evaluation,
    8-State Candidate Governance, and 7 Yuzin Specialization Profiles.
    Reuses Phase 31 Evaluation and Phase 38/38.1 Teacher Council engines without duplication.
    """

    def __init__(
        self,
        *,
        settings: BackendSettings,
        teacher_council_engine: TeacherCouncilEngine,
        eval_registry: EvaluationDatasetRegistry | None = None,
        eval_scoring: EvaluationScoringEngine | None = None,
        allowed_io_root: str | None = None,
    ) -> None:
        self.settings = settings
        self.teacher_council = teacher_council_engine
        self.dataset_pipeline = AdaptationDatasetPipeline(
            curation_engine=teacher_council_engine.curation_engine,
            quality_controller=teacher_council_engine.quality_controller,
            allowed_io_root=allowed_io_root,
        )
        self.model_catalog = OpenModelCatalog()
        self.strategy_engine = AdaptationStrategyEngineProxy()
        self.hardware_cost = HardwareAndCostEngine()
        self.experiment_manager = ControlledExperimentManager(
            dataset_pipeline=self.dataset_pipeline,
            model_catalog=self.model_catalog,
            hardware_cost=self.hardware_cost,
        )
        self.evaluation_engine = AdaptationEvaluationEngine(
            eval_registry=eval_registry,
            scoring_engine=eval_scoring,
        )
        self.candidate_registry = AdaptationCandidateRegistry(
            governance_registry=teacher_council_engine.model_registry,
            model_catalog=self.model_catalog,
        )
        self.specialization_planner = YuzinSpecializationPlanner(
            dataset_pipeline=self.dataset_pipeline,
        )

    def recommend_strategy_for_model(
        self,
        *,
        owner_uid: str,
        model_id: str,
        dataset_version: str = "yuzin-sft-v1",
        knowledge_update_only: bool = False,
        has_verified_preference_pairs: bool = False,
        synthetic_rewards_verified: bool = False,
    ) -> dict[str, Any]:
        model = self.model_catalog.get_model(model_id)
        bundle = self.dataset_pipeline.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=dataset_version)
        host_probe = self.hardware_cost.probe_host_environment()
        rec = self.strategy_engine.recommend_strategy(
            model=model,
            approved_example_count=bundle.train_count + bundle.validation_count,
            available_vram_gb=float(host_probe.get("vram_gb", 0.0)),  # type: ignore[arg-type]
            knowledge_update_only=knowledge_update_only,
            has_verified_preference_pairs=has_verified_preference_pairs,
            synthetic_rewards_verified=synthetic_rewards_verified,
        )
        return {
            "contract_version": "v1",
            "model_id": model.model_id,
            "dataset_version": bundle.dataset_version,
            **rec.to_dict(),
        }

    def assess_hardware_and_cost(
        self,
        *,
        owner_uid: str,
        model_id: str,
        strategy: AdaptationStrategyType = AdaptationStrategyType.QLORA,
        dataset_version: str = "yuzin-sft-v1",
        target_environment: str = "host_container",
        epochs: int = 2,
    ) -> dict[str, Any]:
        model = self.model_catalog.get_model(model_id)
        bundle = self.dataset_pipeline.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=dataset_version)
        ex_count = max(1, bundle.train_count + bundle.validation_count)
        hw = self.hardware_cost.assess_feasibility(
            model=model,
            strategy=strategy,
            example_count=ex_count,
            target_environment=target_environment,
        )
        cost = self.hardware_cost.estimate_costs(
            model=model,
            strategy=strategy,
            hardware=hw,
            example_count=ex_count,
            epochs=epochs,
        )
        return {
            "contract_version": "v1",
            "model_id": model.model_id,
            "strategy": strategy.value,
            "hardware": hw.to_dict(),
            "cost_estimate": cost.to_dict(),
        }

    def get_status(self, owner_uid: str, dataset_version: str = "yuzin-sft-v1") -> dict[str, Any]:
        bundle = self.dataset_pipeline.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=dataset_version)
        experiments = self.experiment_manager.list_experiments(owner_uid)
        candidates = self.candidate_registry.list_candidates(owner_uid)
        eval_reports = self.evaluation_engine.list_reports(owner_uid)
        host_probe = self.hardware_cost.probe_host_environment()
        default_model = self.model_catalog.get_model("qwen2.5-7b-instruct")
        default_hw = self.hardware_cost.assess_feasibility(
            model=default_model,
            strategy=AdaptationStrategyType.QLORA,
            example_count=max(1, bundle.train_count),
            override_probe=host_probe,
        )
        profiles = self.specialization_planner.build_specialization_profiles(
            owner_uid=owner_uid,
            dataset_version=dataset_version,
            registered_candidate_count=len(candidates),
        )
        return {
            "contract_version": "v1",
            "production_chat_provider": "gemini",
            "auto_switching_enabled": False,
            "auto_promotion_disabled": True,
            "real_weight_training_executed": False,
            "pipeline_stages": [
                "knowledge_retrieval_rag",
                "dataset_preparation",
                "fine_tuning_experiment",
                "heldout_evaluation",
                "human_gated_production_deployment",
            ],
            "dataset_bundle": bundle.to_dict(include_rows=False),
            "catalog_model_count": len(self.model_catalog.list_models()),
            "host_hardware": default_hw.to_dict(),
            "experiments_count": len(experiments),
            "candidates_count": len(candidates),
            "evaluation_reports_count": len(eval_reports),
            "specialization_profiles": [p.to_dict() for p in profiles],
            "adapter_architecture": self.specialization_planner.compare_adapter_architectures().to_dict(),
        }

    def clear_owner_state(self, owner_uid: str) -> int:
        cleared = 0
        cleared += self.experiment_manager.clear_owner_state(owner_uid)
        cleared += self.evaluation_engine.clear_owner_state(owner_uid)
        cleared += self.candidate_registry.clear_owner_state(owner_uid)
        return cleared

    def shutdown(self, wait: bool = False) -> None:
        _ = wait


def AdaptationStrategyEngineProxy():
    from app.model_adaptation.strategy_engine import AdaptationStrategyEngine

    return AdaptationStrategyEngine()
