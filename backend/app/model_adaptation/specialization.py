from __future__ import annotations

from app.model_adaptation.dataset_pipeline import AdaptationDatasetPipeline
from app.model_adaptation.models import (
    AdaptationStrategyType,
    AdapterArchitectureComparison,
    SpecializationProfileId,
    SpecializationProfileSpec,
)

_PROFILE_BLUEPRINTS: tuple[tuple[SpecializationProfileId, str, tuple[str, ...], tuple[str, ...], AdaptationStrategyType, str, int], ...] = (
    (
        SpecializationProfileId.YUZIN_GENERAL_ASSISTANT,
        "Yuzin General Assistant",
        ("general_conversation", "instruction_following", "english"),
        ("qwen2.5-7b-instruct", "llama-3.2-3b-instruct"),
        AdaptationStrategyType.QLORA,
        "Pairs with Phase 32 Knowledge RAG for user docs while adapter preserves helpful tone and concise instruction adherence.",
        50,
    ),
    (
        SpecializationProfileId.YUZIN_REASONING,
        "Yuzin Reasoning",
        ("reasoning",),
        ("qwen2.5-7b-instruct", "mistral-7b-instruct-v0.3"),
        AdaptationStrategyType.QLORA,
        "Uses verified reasoning traces; empirical accuracy still gated by independent held-out logic evals.",
        60,
    ),
    (
        SpecializationProfileId.YUZIN_CODING,
        "Yuzin Coding",
        ("coding", "instruction_following"),
        ("qwen2.5-coder-7b-instruct", "qwen2.5-7b-instruct"),
        AdaptationStrategyType.QLORA,
        "Reuses repository docs via Knowledge RAG instead of memorizing codebase snapshots in model weights.",
        60,
    ),
    (
        SpecializationProfileId.YUZIN_RESEARCH,
        "Yuzin Research",
        ("research", "knowledge_retrieval"),
        ("qwen2.5-7b-instruct",),
        AdaptationStrategyType.LORA,
        "Strict RAG dependency: fine-tuning shapes citation discipline and uncertainty calibration, NEVER factual memorization.",
        50,
    ),
    (
        SpecializationProfileId.YUZIN_EMOTIONAL_CONVERSATION,
        "Yuzin Emotional Conversation",
        ("emotional_intelligence", "memory_aware_assistance"),
        ("gemma-2-2b-it", "llama-3.2-3b-instruct", "qwen2.5-7b-instruct"),
        AdaptationStrategyType.QLORA,
        "Aligns with Phase 34 empathetic boundaries and Phase 33 memory consent gates without leaking private chats.",
        45,
    ),
    (
        SpecializationProfileId.YUZIN_HINDI_AND_HINGLISH,
        "Yuzin Hindi and Hinglish",
        ("hindi", "hinglish"),
        ("qwen2.5-7b-instruct", "gemma-2-2b-it"),
        AdaptationStrategyType.QLORA,
        "Targets Devanagari + Roman-script natural code-switching while blocking hallucinated cultural idioms.",
        50,
    ),
    (
        SpecializationProfileId.YUZIN_TOOL_ORCHESTRATION,
        "Yuzin Tool Orchestration",
        ("tool_planning", "safety_refusal"),
        ("qwen2.5-coder-7b-instruct", "qwen2.5-7b-instruct"),
        AdaptationStrategyType.LORA,
        "Focuses on strict JSON action schemas and Phase 35 confirmation-gate compliance before executing actions.",
        50,
    ),
)


class YuzinSpecializationPlanner:
    """
    Phase 39 Specialization Foundations across 7 Yuzin domain capabilities plus
    unified-adapter vs modular-multi-adapter architectural trade-off analysis.
    Truthfully reports `trained_adapter_exists=False` until actual trained weights are registered.
    """

    def __init__(self, *, dataset_pipeline: AdaptationDatasetPipeline) -> None:
        self._datasets = dataset_pipeline

    def build_specialization_profiles(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "yuzin-sft-v1",
        registered_candidate_count: int = 0,
    ) -> list[SpecializationProfileSpec]:
        bundle = self._datasets.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=dataset_version)
        category_counts: dict[str, int] = {}
        for row in tuple(bundle.train_rows) + tuple(bundle.validation_rows):
            cat = str(row.get("category") or "")
            category_counts[cat] = category_counts.get(cat, 0) + 1

        profiles: list[SpecializationProfileSpec] = []
        for pid, name, cats, models, strategy, rag_note, min_target in _PROFILE_BLUEPRINTS:
            cur_count = sum(category_counts.get(c, 0) for c in cats)
            readiness = "READY_FOR_EXPERIMENT" if cur_count >= min_target else (
                "BLUEPRINT_ONLY" if cur_count == 0 else "DATA_INSUFFICIENT"
            )
            profiles.append(
                SpecializationProfileSpec(
                    profile_id=pid,
                    display_name=name,
                    target_categories=cats,
                    recommended_base_models=models,
                    preferred_strategy=strategy,
                    rag_dependency_note=rag_note,
                    minimum_examples_target=min_target,
                    current_approved_examples=cur_count,
                    readiness_status=readiness,
                    trained_adapter_exists=registered_candidate_count > 0 and readiness == "READY_FOR_EXPERIMENT",
                )
            )
        return profiles

    def compare_adapter_architectures(self) -> AdapterArchitectureComparison:
        return AdapterArchitectureComparison(
            recommended_initial_architecture="UNIFIED_MULTI_TASK_LORA_FIRST",
            unified_lora_pros=(
                "Single 7B base + one LoRA/QLoRA adapter minimizes GPU VRAM and hot-swap latency.",
                "Simpler Phase 39 evaluation, checksum validation, and atomic human rollback.",
                "Avoids premature router errors between coding, Hinglish, and emotional prompts.",
            ),
            unified_lora_cons=(
                "Task interference risk if imbalanced datasets skew general safety or tone.",
                "Re-training required when a single narrow capability (e.g. JSON tool calling) changes.",
            ),
            modular_adapters_pros=(
                "Isolates Coding, Hindi/Hinglish, and Tool Planning adapters cleanly per task router.",
                "Permits independent rollback of one domain adapter without disturbing other skills.",
            ),
            modular_adapters_cons=(
                "Requires mature multi-adapter serving (vLLM/PEFT dynamic LoRA) and per-turn routing accuracy.",
                "Increases evaluation matrix combinatorial cost (7 adapters x 17 dimensions).",
            ),
            migration_guidance=(
                "Start Phase 39 with a single unified QLoRA/LoRA multi-task adapter once >=300 human-approved examples span all 7 profiles; "
                "split out modular Coding or Hindi/Hinglish adapters only if held-out cross-task interference exceeds 3%."
            ),
        )
