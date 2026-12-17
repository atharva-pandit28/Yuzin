from __future__ import annotations

from app.model_adaptation.models import (
    AdaptationStrategyType,
    OpenModelSpec,
    StrategyOptionAssessment,
    StrategyRecommendation,
)


class AdaptationStrategyEngine:
    """
    Evaluates Full Fine-Tuning, LoRA, QLoRA, Supervised Fine-Tuning (SFT),
    Preference Optimization, Distillation, and RAG-Instead-of-Fine-Tuning.
    Enforces strict Knowledge-Engine vs Model-Adaptation separation and blocks
    unverified synthetic-reward preference optimization.
    """

    def recommend_strategy(
        self,
        *,
        model: OpenModelSpec,
        approved_example_count: int,
        available_vram_gb: float,
        knowledge_update_only: bool = False,
        has_verified_preference_pairs: bool = False,
        synthetic_rewards_verified: bool = False,
        teacher_distillation_available: bool = False,
        quality_score_avg: float = 0.85,
    ) -> StrategyRecommendation:
        assessments: list[StrategyOptionAssessment] = []

        # 1. RAG instead of fine-tuning
        rag_preferred = bool(knowledge_update_only or approved_example_count < 10)
        rag_reason = (
            "New Knowledge Engine documents, facts, and changing references belong in Phase 32 Hybrid RAG, NOT weight fine-tuning."
            if knowledge_update_only
            else (
                "Approved behavioral dataset has fewer than 10 examples; keep Knowledge RAG active and collect more curated SFT pairs before training weights."
                if approved_example_count < 10
                else "Sufficient curated behavioral examples exist; RAG still handles factual documents while adapter fine-tuning shapes behavior/tone."
            )
        )
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING,
                recommended=rag_preferred,
                feasible=True,
                risk_level="LOW",
                estimated_cost_tier="$0 compute (retrieval only)",
                benefits=(
                    "Zero weight forgetting risk",
                    "Immediate document update & citation grounding",
                    "Works without GPU training infrastructure",
                ),
                risks_or_blockers=(rag_reason,),
            )
        )

        # 2. QLoRA
        qlora_fits_vram = model.supports_qlora and available_vram_gb >= model.min_vram_qlora_gb
        qlora_recommended = (not rag_preferred) and model.supports_qlora and (
            not model.supports_lora or available_vram_gb < model.min_vram_lora_gb
        )
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.QLORA,
                recommended=qlora_recommended,
                feasible=model.supports_qlora,
                risk_level="LOW" if approved_example_count >= 10 else "MEDIUM",
                estimated_cost_tier="Low ($0.50–$8.00 external single GPU)" if not qlora_fits_vram else "Low (local QLoRA VRAM sufficient)",
                benefits=(
                    "Reduces VRAM ~65-75% via 4-bit NF4 base quantization",
                    "Reversible adapter weights without mutating base checkpoint",
                    f"Needs >= {model.min_vram_qlora_gb:.1f} GB VRAM",
                ),
                risks_or_blockers=tuple(
                    r
                    for r in (
                        "Slightly higher quantization step latency than bf16 LoRA.",
                        None if qlora_fits_vram else f"Current VRAM ({available_vram_gb:.1f} GB) requires external GPU >= {model.min_vram_qlora_gb:.1f} GB.",
                    )
                    if r
                ),
            )
        )

        # 3. LoRA
        lora_fits_vram = model.supports_lora and available_vram_gb >= model.min_vram_lora_gb
        lora_recommended = (not rag_preferred) and (not qlora_recommended) and lora_fits_vram
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.LORA,
                recommended=lora_recommended,
                feasible=model.supports_lora,
                risk_level="LOW",
                estimated_cost_tier="Moderate ($2.00–$18.00 external GPU)" if not lora_fits_vram else "Low (local LoRA VRAM sufficient)",
                benefits=(
                    "Higher precision bf16/fp16 adapter updates than QLoRA",
                    "Clean multi-adapter composition and fast rollback",
                    f"Needs >= {model.min_vram_lora_gb:.1f} GB VRAM",
                ),
                risks_or_blockers=(
                    tuple()
                    if lora_fits_vram
                    else (f"Requires >= {model.min_vram_lora_gb:.1f} GB VRAM (detected {available_vram_gb:.1f} GB).",)
                ),
            )
        )

        # 4. Supervised Fine-Tuning (SFT framing)
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.SUPERVISED_FINE_TUNING,
                recommended=False,
                feasible=approved_example_count >= 10,
                risk_level="LOW" if quality_score_avg >= 0.80 else "MEDIUM",
                estimated_cost_tier="Depends on LoRA/QLoRA vs Full FT parameter regime",
                benefits=(
                    "Direct alignment with curated prompt/response datasets",
                    "Deterministic loss & straightforward validation perplexity tracking",
                ),
                risks_or_blockers=(
                    "Must be paired with LoRA or QLoRA for parameter efficiency on <= 8B models.",
                ),
            )
        )

        # 5. Full Fine-Tuning
        full_fits_vram = model.supports_full_ft and available_vram_gb >= model.min_vram_full_ft_gb
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.FULL_FINE_TUNING,
                recommended=False,
                feasible=full_fits_vram and approved_example_count >= 500,
                risk_level="HIGH",
                estimated_cost_tier="High ($40–$400+ multi-GPU cluster)",
                benefits=("Maximum weight capacity when modifying core pretraining behavior.",),
                risks_or_blockers=(
                    "High catastrophic forgetting risk on small datasets (<500 examples).",
                    f"Requires >= {model.min_vram_full_ft_gb:.1f} GB VRAM and full checkpoint storage.",
                ),
            )
        )

        # 6. Preference Optimization (DPO/ORPO/RL)
        pref_blocked = not (has_verified_preference_pairs and synthetic_rewards_verified)
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.PREFERENCE_OPTIMIZATION,
                recommended=False,
                feasible=not pref_blocked,
                risk_level="BLOCKED" if pref_blocked else "MEDIUM",
                estimated_cost_tier="Moderate-High (requires SFT base + chosen/rejected pairs)",
                benefits=("Sharpens style, refusal boundaries, and conciseness after SFT.",),
                risks_or_blockers=(
                    "BLOCKED: Preference optimization / RL must NOT run with unverified synthetic rewards or without human-verified chosen/rejected pairs."
                    if pref_blocked
                    else "Run only after SFT baseline passes safety held-out gate.",
                ),
            )
        )

        # 7. Teacher Distillation
        assessments.append(
            StrategyOptionAssessment(
                strategy=AdaptationStrategyType.DISTILLATION,
                recommended=False,
                feasible=teacher_distillation_available and approved_example_count >= 25,
                risk_level="MEDIUM",
                estimated_cost_tier="Includes teacher API credit cost + student LoRA/QLoRA compute",
                benefits=("Transfers structured reasoning traces from larger teachers to compact Yuzin student.",),
                risks_or_blockers=(
                    "Requires human quality review on all teacher traces and license-compatible teacher terms.",
                ),
            )
        )

        if rag_preferred:
            winner = AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING
            rationale = rag_reason
        elif lora_recommended:
            winner = AdaptationStrategyType.LORA
            rationale = (
                f"LoRA is recommended for {model.display_name} with {approved_example_count} approved SFT examples "
                f"and {available_vram_gb:.1f} GB VRAM available."
            )
        else:
            winner = AdaptationStrategyType.QLORA
            rationale = (
                f"QLoRA (4-bit base + LoRA SFT) offers the safest memory/cost efficiency for {model.display_name} "
                f"({model.min_vram_qlora_gb:.1f} GB min VRAM vs {model.min_vram_full_ft_gb:.1f} GB full FT)."
            )

        return StrategyRecommendation(
            recommended_strategy=winner,
            rationale=rationale,
            rag_preferred_over_ft=rag_preferred,
            preference_opt_blocked=pref_blocked,
            assessments=tuple(assessments),
        )
