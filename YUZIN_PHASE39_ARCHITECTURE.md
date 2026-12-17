# YUZIN PHASE 39: MODEL ADAPTATION & FINE-TUNING ARCHITECTURE

## 1. Design Principles (Reuse Without Duplication)
Phase 39 builds directly atop Phase 31–38.1 modules rather than duplicating dataset curation, quality gates, model governance, or evaluation registries:
- **Reuses `DatasetCurationEngine` & `IndependentQualityController` (`teacher_council`)** for provenance, licensing, 13 categories, PII quarantine, and held-out leakage prevention across Phases 31/36/37/38.
- **Reuses `EvaluationDatasetRegistry` & `EvaluationScoringEngine` (`evaluation`)** as independent held-out evaluation substrate and deterministic scoring core.
- **Reuses `ModelGovernanceRegistry` (`teacher_council/experiments.py`)** preserving all 8 `ModelPromotionStatus` states while layering Phase 39 artifact SHA-256 verification, base-model lineage, dataset checksum binding, license compliance, and rollback targets.
- **Reuses `KnowledgeEngine`, `MemoryEngine`, `ResearchIntelligenceEngine`, and `AgentOrchestrationEngine`** both as architectural boundaries (RAG vs weight training) and for account deletion cascade.

---

## 2. Backend Module Layout (`backend/app/model_adaptation/`)
1. `models.py` — Enums & dataclasses for `AdaptationSplit` (`TRAIN`/`VALIDATION`/`EXCLUDED`), 12-state `ControlledExperimentStatus`, `OpenModelSpec`, `AdaptationStrategyType` (Full FT, LoRA, QLoRA, SFT, Preference Optimization, Distillation, RAG-Instead), `HardwareFeasibilityClass` (`LOCAL_EXECUTION_AVAILABLE`, `EXTERNAL_COMPUTE_REQUIRED`, `INSUFFICIENT_RESOURCES`), `HardwareProbeReport`, `CostBreakdownEstimate`, `AdaptationEvalComparisonReport` (17 dimensions), `CandidateArtifactSpec`, `SpecializationProfileSpec` (7 Yuzin specialization targets), and `AdapterArchitectureComparison`.
2. `dataset_pipeline.py` — `AdaptationDatasetPipeline` wrapping `DatasetCurationEngine`: adds cross-candidate contradiction detection, invalid-example rejection, deterministic category-stratified `TRAIN`/`VALIDATION` splitting with split SHA-256 checksums, held-out leakage guards, and path-confined JSONL export/import (`realpath`/`resolve` + base-dir confinement + extension/size/PII/license validation).
3. `model_catalog.py` — `OpenModelCatalog`: curated metadata for open-weight models (`Qwen2.5` 1.5B/3B/7B/Coder-7B, `Llama-3.2` 1B/3B, `Llama-3.1` 8B, `Gemma-2` 2B/9B, `Mistral-7B-v0.3`, `SmolLM2-1.7B`) with truthful licenses, commercial-use flags, VRAM matrices, multilingual notes, and explicit unverified markers + compatibility assessment.
4. `strategy_engine.py` — `AdaptationStrategyEngine`: compares Full FT, LoRA, QLoRA, SFT, Preference Optimization, Distillation, and RAG-Instead; enforces Knowledge-vs-Training boundary (`RAG_INSTEAD_OF_FINE_TUNING` for knowledge retrieval updates) and blocks Preference Optimization with unverified synthetic rewards.
5. `hardware_cost.py` — `HardwareAndCostEngine`: probes live CPU cores, host RAM, disk storage, optional `nvidia-smi` GPU/VRAM, and optional Python ML packages (`torch`, `peft`, `bitsandbytes`, `transformers`, `trl`, `accelerate`), strictly separating **measured** system facts from **estimated** memory, duration, compute, storage, inference, and recurring ops costs.
6. `experiment_runner.py` — `ControlledExperimentManager`: enforces the 12-state lifecycle (`DRAFT`, `DATASET_VALIDATION`, `READY_FOR_APPROVAL`, `AWAITING_EXECUTION_APPROVAL`, `APPROVED_FOR_EXECUTION`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`, `EVALUATING`, `EVALUATION_PASSED`, `EVALUATION_FAILED`), explicit human execution approval gate, dataset checksum & base model binding, budget/time/step bounds, cancellation, zero auto-retries, and safe dry-run/local validation without unattended paid cloud jobs.
7. `evaluation_suite.py` — `AdaptationEvaluationEngine`: scores baseline vs candidate across all **17 dimensions** strictly on unseen held-out cases (never train-split scores, never self-judging), computing safety regressions, general regressions, Hindi/English/Hinglish breakdowns, latency/cost tradeoffs, and explicit uncertainty notes.
8. `registry_governance.py` — `AdaptationCandidateRegistry`: wraps Phase 38.1 `ModelGovernanceRegistry` with full artifact lineage, SHA-256 integrity checks, license flags, known limitations, rollback verification, and automatic-deployment locks.
9. `specialization.py` — `YuzinSpecializationPlanner`: organizes all 7 capability profiles (`General Assistant`, `Reasoning`, `Coding`, `Research`, `Emotional Conversation`, `Hindi and Hinglish`, `Tool Orchestration`) and unified LoRA vs modular multi-adapter architecture comparison.
10. `engine.py` — `ModelAdaptationEngine` facade + `clear_owner_state(owner_uid)`.

---

## 3. API & Security Integration
- Routes under `/v1/model-adaptation/*` inside `backend/app/api/dispatcher.py` inherit Firebase ID Token verification, App Check verification, CORS allowlist, IP/user rate limits, UID anti-spoofing, and structured redaction.
- `/v1/account/security-data` (`DELETE`) invokes `model_adaptation_engine.clear_owner_state(uid)` for full account cleanup.

---

## 4. Android Client Integration (`app/src/main/java/com/example/`)
- `domain/adaptation/ModelAdaptationModels.kt` & `ModelAdaptationCoordinator.kt` — Owner-isolated coordinator with truthful defaults, all 9 Studio Model Adaptation sub-views, dataset split/contradiction/leakage gates, curated open model compatibility checks, strategy recommendation, mobile/cloud hardware feasibility & cost cards, 12-state experiment controls with explicit execution approval & cancel, 17-dimension baseline-vs-candidate evaluation report, 8-state candidate registry with checksum & rollback, and 7 specialization profiles.
- `ui/screens/studio/StudioModelAdaptationScreen.kt` — Material 3 Studio screen reachable from `AdvancedStudioScreen` (`YuzinDestination.MODEL_ADAPTATION`), preserving 5-tab `StudioSection`, primary Gemini chat lock, Room v16, and zero client API secrets.
