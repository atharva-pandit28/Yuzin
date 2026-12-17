from __future__ import annotations

from app.core.errors import NotFoundError
from app.model_adaptation.models import (
    AdaptationStrategyType,
    ModelSuitabilityReport,
    OpenModelSpec,
)


_CURATED_OPEN_MODELS: tuple[OpenModelSpec, ...] = (
    OpenModelSpec(
        model_id="qwen2.5-1.5b-instruct",
        display_name="Qwen 2.5 1.5B Instruct",
        version="2.5-1.5B",
        publisher="Qwen / Alibaba Cloud",
        architecture="qwen2_decoder_transformer",
        parameter_count_billions=1.5,
        license_id="Apache-2.0",
        license_notes="Permissive Apache-2.0 license allowing commercial adaptation and redistribution.",
        commercial_use_allowed=True,
        context_window=32768,
        supported_languages=("en", "hi", "multilingual"),
        supports_full_ft=True,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "fp16", "int8", "nf4", "gguf-q4_k_m"),
        min_vram_qlora_gb=6.0,
        min_vram_lora_gb=10.0,
        min_vram_full_ft_gb=24.0,
        inference_vram_q4_gb=1.8,
        disk_size_gb=3.2,
        mobile_inference_feasible=True,
        known_limitations=(
            "Smaller parameter capacity limits deep multi-step symbolic reasoning.",
            "Colloquial Hinglish requires dedicated SFT examples.",
        ),
        unverified_attributes=(
            "Yuzin-specific Hinglish & Devanagari score unverified until held-out evaluation.",
        ),
        strengths=("Fast LoRA/QLoRA iteration", "Permissive Apache-2.0", "Compact inference footprint"),
        immutable_revision="qwen2.5-1.5b-instruct@pinned-manifest-v1",
    ),
    OpenModelSpec(
        model_id="qwen2.5-3b-instruct",
        display_name="Qwen 2.5 3B Instruct",
        version="2.5-3B",
        publisher="Qwen / Alibaba Cloud",
        architecture="qwen2_decoder_transformer",
        parameter_count_billions=3.0,
        license_id="Qwen Research License (Non-Commercial >100M MAU terms differ — verify before commercial ship)",
        license_notes="3B Qwen2.5 weights carry Qwen Research License restrictions; verify legal clearance before commercial production.",
        commercial_use_allowed=False,
        context_window=32768,
        supported_languages=("en", "hi", "multilingual"),
        supports_full_ft=True,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "fp16", "int8", "nf4", "gguf-q4_k_m"),
        min_vram_qlora_gb=8.0,
        min_vram_lora_gb=14.0,
        min_vram_full_ft_gb=36.0,
        inference_vram_q4_gb=2.6,
        disk_size_gb=6.4,
        mobile_inference_feasible=True,
        known_limitations=(
            "Qwen Research License restricts general commercial deployment without separate grant.",
        ),
        unverified_attributes=(
            "Commercial license clearance NOT verified for production rollout.",
        ),
        strengths=("Strong compact instruction adherence", "Good efficiency/quality balance"),
        immutable_revision="qwen2.5-3b-instruct@pinned-manifest-v1",
    ),
    OpenModelSpec(
        model_id="qwen2.5-7b-instruct",
        display_name="Qwen 2.5 7B Instruct",
        version="2.5-7B",
        publisher="Qwen / Alibaba Cloud",
        architecture="qwen2_decoder_transformer",
        parameter_count_billions=7.6,
        license_id="Apache-2.0",
        license_notes="Permissive Apache-2.0 license with commercial usage permitted.",
        commercial_use_allowed=True,
        context_window=131072,
        supported_languages=("en", "hi", "multilingual"),
        supports_full_ft=False,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "nf4", "int8", "awq", "gguf-q4_k_m"),
        min_vram_qlora_gb=12.0,
        min_vram_lora_gb=24.0,
        min_vram_full_ft_gb=80.0,
        inference_vram_q4_gb=5.4,
        disk_size_gb=15.5,
        mobile_inference_feasible=False,
        known_limitations=(
            "Full fine-tuning requires multi-GPU 80GB+ cluster; use QLoRA or LoRA on 16-24GB GPU.",
            "Too large for mobile device training or reliable handset RAM inference.",
        ),
        unverified_attributes=(
            "Hosted inference latency SLA unverified until benchmarked on target GPU node.",
        ),
        strengths=("Strong reasoning & coding foundation", "Apache-2.0 commercial safety", "Long context"),
        immutable_revision="qwen2.5-7b-instruct@pinned-manifest-v1",
    ),
    OpenModelSpec(
        model_id="qwen2.5-coder-7b-instruct",
        display_name="Qwen 2.5 Coder 7B Instruct",
        version="2.5-Coder-7B",
        publisher="Qwen / Alibaba Cloud",
        architecture="qwen2_decoder_transformer",
        parameter_count_billions=7.6,
        license_id="Apache-2.0",
        license_notes="Permissive Apache-2.0 license for coding and tool-use adapters.",
        commercial_use_allowed=True,
        context_window=131072,
        supported_languages=("en", "code"),
        supports_full_ft=False,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "nf4", "int8"),
        min_vram_qlora_gb=12.0,
        min_vram_lora_gb=24.0,
        min_vram_full_ft_gb=80.0,
        inference_vram_q4_gb=5.4,
        disk_size_gb=15.5,
        mobile_inference_feasible=False,
        known_limitations=(
            "Specialized for code; emotional & Hindi conversational tone weaker than general chat bases.",
        ),
        unverified_attributes=(
            "Hindi/Hinglish code-mixed fluency unverified.",
        ),
        strengths=("Kotlin/Python code generation", "Structured JSON & tool schemas"),
        immutable_revision="qwen2.5-coder-7b-instruct@pinned-manifest-v1",
    ),
    OpenModelSpec(
        model_id="llama-3.2-3b-instruct",
        display_name="Llama 3.2 3B Instruct",
        version="3.2-3B",
        publisher="Meta",
        architecture="llama_decoder_transformer",
        parameter_count_billions=3.2,
        license_id="Llama 3.2 Community License",
        license_notes="Commercial allowed under <700M MAU threshold with attribution; EU regional restrictions may apply.",
        commercial_use_allowed=True,
        context_window=131072,
        supported_languages=("en", "hi"),
        supports_full_ft=True,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "nf4", "int8", "gguf-q4_k_m"),
        min_vram_qlora_gb=8.0,
        min_vram_lora_gb=16.0,
        min_vram_full_ft_gb=40.0,
        inference_vram_q4_gb=2.8,
        disk_size_gb=6.8,
        mobile_inference_feasible=True,
        known_limitations=(
            "Requires Llama Community attribution & acceptable-use compliance.",
            "Hinglish code-switching requires targeted fine-tuning examples.",
        ),
        unverified_attributes=(
            "Legal check for EU distribution terms unverified in this workspace.",
        ),
        strengths=("Clean English dialogue", "Wide PEFT/GGUF ecosystem support"),
        immutable_revision="llama-3.2-3b-instruct@pinned-manifest-v1",
    ),
    OpenModelSpec(
        model_id="gemma-2-2b-it",
        display_name="Gemma 2 2B Instruct",
        version="2-2B",
        publisher="Google",
        architecture="gemma2_decoder_transformer",
        parameter_count_billions=2.6,
        license_id="Gemma Terms of Use",
        license_notes="Permits commercial use subject to Gemma Prohibited Use Policy and redistribution notice.",
        commercial_use_allowed=True,
        context_window=8192,
        supported_languages=("en", "hi"),
        supports_full_ft=True,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "nf4", "int8"),
        min_vram_qlora_gb=8.0,
        min_vram_lora_gb=14.0,
        min_vram_full_ft_gb=32.0,
        inference_vram_q4_gb=2.4,
        disk_size_gb=5.4,
        mobile_inference_feasible=True,
        known_limitations=(
            "Smaller 8K context window unsuitable for long multi-document research synthesis.",
        ),
        unverified_attributes=(
            "Hinglish tone fidelity unverified pending held-out eval.",
        ),
        strengths=("Strong alignment safety baseline", "Good compact Hindi & English fluency"),
        immutable_revision="gemma-2-2b-it@pinned-manifest-v1",
    ),
    OpenModelSpec(
        model_id="mistral-7b-instruct-v0.3",
        display_name="Mistral 7B Instruct v0.3",
        version="v0.3",
        publisher="Mistral AI",
        architecture="mistral_sliding_attention",
        parameter_count_billions=7.2,
        license_id="Apache-2.0",
        license_notes="Permissive Apache-2.0 license with full commercial adaptation rights.",
        commercial_use_allowed=True,
        context_window=32768,
        supported_languages=("en",),
        supports_full_ft=False,
        supports_lora=True,
        supports_qlora=True,
        supported_quantizations=("bf16", "nf4", "int8"),
        min_vram_qlora_gb=12.0,
        min_vram_lora_gb=24.0,
        min_vram_full_ft_gb=80.0,
        inference_vram_q4_gb=5.1,
        disk_size_gb=14.5,
        mobile_inference_feasible=False,
        known_limitations=(
            "Weak native Devanagari Hindi tokenization compared to Qwen2.5 or Gemma-2.",
        ),
        unverified_attributes=(
            "Hindi/Hinglish latency & token inflation risk unverified until tokenizer eval.",
        ),
        strengths=("Mature LoRA/QLoRA tooling", "Strong English instruction following"),
        immutable_revision="mistral-7b-instruct-v0.3@pinned-manifest-v1",
    ),
)


class OpenModelCatalog:
    """
    Truthful curated open-weight foundation model registry.
    Never downloads multi-GB weights or invents benchmark scores.
    """

    def __init__(self, models: tuple[OpenModelSpec, ...] = _CURATED_OPEN_MODELS) -> None:
        self._models = {m.model_id: m for m in models}

    def list_models(self) -> list[OpenModelSpec]:
        return list(self._models.values())

    def get_model(self, model_id: str) -> OpenModelSpec:
        clean = (model_id or "").strip()
        if clean not in self._models:
            raise NotFoundError("OPEN_MODEL_NOT_FOUND", f"Open model '{clean}' is not in curated catalog.")
        return self._models[clean]

    def assess_compatibility(
        self,
        *,
        model_id: str,
        task_domain: str = "general_conversation",
        target_language: str = "en",
        commercial_required: bool = True,
        available_vram_gb: float = 0.0,
    ) -> ModelSuitabilityReport:
        spec = self.get_model(model_id)
        domain = (task_domain or "general_conversation").strip().lower()
        lang = (target_language or "en").strip().lower()
        blockers: list[str] = []
        warnings = list(spec.unverified_attributes)

        commercial_ok = spec.commercial_use_allowed or not commercial_required
        if commercial_required and not spec.commercial_use_allowed:
            blockers.append(
                f"License '{spec.license_id}' does not unconditionally permit commercial deployment."
            )

        lang_note = f"Supports target language '{lang}'."
        score = 0.78
        if lang in {"hi", "hindi"}:
            if "hi" not in spec.supported_languages:
                score -= 0.30
                blockers.append(f"{spec.display_name} lacks verified Devanagari Hindi base support.")
                lang_note = "Hindi support missing or weak in base tokenizer."
            else:
                score += 0.05
                lang_note = "Hindi listed in supported languages; Hinglish still requires domain fine-tuning."
        elif lang == "hinglish":
            if "hi" in spec.supported_languages and "en" in spec.supported_languages:
                score -= 0.03
                lang_note = "Code-switched Hinglish possible via targeted SFT/LoRA; baseline fluency unverified."
            else:
                score -= 0.28
                blockers.append(f"{spec.display_name} lacks paired Hindi/English base coverage for Hinglish.")
                lang_note = "Insufficient base Hindi/English pairing for Hinglish."

        if domain in {"coding", "tool_planning", "tool_orchestration"}:
            if "coder" in spec.model_id or spec.parameter_count_billions >= 7.0:
                score += 0.12
            elif spec.parameter_count_billions < 3.0:
                score -= 0.12
                warnings.append("Sub-3B model may struggle with complex multi-tool schemas.")

        if domain in {"research", "knowledge_retrieval"} and spec.context_window < 16384:
            score -= 0.15
            blockers.append(
                f"Context window ({spec.context_window}) is below 16K recommended for multi-source research."
            )

        if available_vram_gb >= spec.min_vram_lora_gb and spec.supports_lora:
            method = AdaptationStrategyType.LORA
            hw_note = f"Available VRAM ({available_vram_gb:.1f} GB) fits LoRA (>= {spec.min_vram_lora_gb:.1f} GB)."
        elif available_vram_gb >= spec.min_vram_qlora_gb and spec.supports_qlora:
            method = AdaptationStrategyType.QLORA
            hw_note = f"Available VRAM ({available_vram_gb:.1f} GB) fits 4-bit QLoRA (>= {spec.min_vram_qlora_gb:.1f} GB)."
        else:
            method = AdaptationStrategyType.QLORA if spec.supports_qlora else AdaptationStrategyType.LORA
            hw_note = (
                f"Available VRAM ({available_vram_gb:.1f} GB) is below minimum {spec.min_vram_qlora_gb:.1f} GB QLoRA "
                f"requirement; external GPU worker needed."
            )

        compatible = len(blockers) == 0
        final_score = max(0.05, min(0.95, score - (0.20 if not compatible else 0.0)))
        return ModelSuitabilityReport(
            model_id=spec.model_id,
            task_domain=domain,
            target_language=lang,
            compatible=compatible,
            suitability_score=final_score,
            recommended_method=method,
            commercial_gate_passed=commercial_ok,
            language_coverage_note=lang_note,
            hardware_fit_note=hw_note,
            blockers=tuple(blockers),
            unverified_warnings=tuple(warnings),
        )
