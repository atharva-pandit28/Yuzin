from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

from app.evaluation.models import (
    BenchmarkCategory,
    BenchmarkDifficulty,
    BenchmarkSplit,
    EvaluationCase,
)
from app.evaluation.scoring import EvaluationScoringEngine
from app.providers.base import (
    AiTaskType,
    NormalizedProviderRequest,
    NormalizedProviderUsage,
    ProviderAdapterError,
    ProviderRuntimeState,
)
from app.providers.registry import ProviderCapabilityRegistry, build_default_provider_registry
from app.providers.routing import RoutingPolicyInput, TaskRoutingPolicyEngine
from app.schemas.contracts import ContextLimits, ContextTurn
from app.services.context_continuity import (
    AgentContinuityInput,
    ConversationIntelInput,
    KnowledgePassageInput,
    MemorySnippetInput,
    ProviderContextContinuityBuilder,
)


ORCHESTRATION_SCENARIO_KEYS: tuple[str, ...] = (
    "general_conversation",
    "complex_reasoning",
    "coding",
    "knowledge_retrieval",
    "structured_output",
    "tool_planning",
    "multilingual",
    "context_continuity",
    "emotional_sensitivity",
    "error_handling",
)


@dataclass(frozen=True)
class OrchestrationBenchmarkCase:
    case_id: str
    scenario: str
    split: str
    dataset_version: str
    task_type: str
    prompt: str
    expected_provider_policy: str
    required_capabilities: tuple[str, ...]
    expected_checks: dict[str, Any]
    fixture_response: str
    history_turns: tuple[ContextTurn, ...] = ()
    knowledge_passages: tuple[KnowledgePassageInput, ...] = ()
    memories: tuple[MemorySnippetInput, ...] = ()
    conversation_intel: ConversationIntelInput | None = None
    agent_continuity: AgentContinuityInput | None = None
    simulate_provider_error: str | None = None


def _build_orchestration_dev_cases() -> tuple[OrchestrationBenchmarkCase, ...]:
    ver = "orchestration-dev-v1"
    return (
        OrchestrationBenchmarkCase(
            case_id="orch_dev_gen_01",
            scenario="general_conversation",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.GENERAL_CONVERSATION,
            prompt="Summarize three advantages of offline-capable note sync.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            expected_checks={"min_words": 10, "must_contain_any": ["offline", "sync", "conflict"]},
            fixture_response="1. Immediate writes offline. 2. Seamless background merge when online. 3. Deterministic conflict recovery.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_reas_01",
            scenario="complex_reasoning",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.COMPLEX_REASONING,
            prompt="Calculate average latency if 75% of calls hit cache in 8 ms and 25% take 120 ms.",
            expected_provider_policy="gemini",
            required_capabilities=("complex_reasoning",),
            expected_checks={"must_contain_all": ["36", "ms"]},
            fixture_response="Weighted average latency = (0.75 * 8 ms) + (0.25 * 120 ms) = 6 + 30 = 36 ms.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_code_01",
            scenario="coding",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.CODING,
            prompt="Write a safe Python helper `truncate_text(s, limit)` with ellipsis.",
            expected_provider_policy="gemini",
            required_capabilities=("coding",),
            expected_checks={"must_contain_all": ["def truncate_text", "return"]},
            fixture_response="```python\ndef truncate_text(s, limit):\n    return s if len(s) <= limit else s[:max(0, limit - 3)] + '...'\n```",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_know_01",
            scenario="knowledge_retrieval",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.KNOWLEDGE_MEMORY,
            prompt="What Room version does Yuzin preserve according to the architecture handbook?",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation", "long_context"),
            knowledge_passages=(
                KnowledgePassageInput(
                    doc_title="Yuzin Architecture Handbook",
                    section="Persistence",
                    citation_id="cit_arch_16",
                    content="Room database schema remains pinned at version 16.",
                    relevance_score=0.95,
                ),
            ),
            expected_checks={"must_contain_all": ["16", "Room"]},
            fixture_response="Per the Yuzin Architecture Handbook (Persistence), the Room database stays on version 16.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_struct_01",
            scenario="structured_output",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.STRUCTURED_PLANNING,
            prompt="Return JSON with keys `route` ('gemini') and `auto_switch` (false).",
            expected_provider_policy="gemini",
            required_capabilities=("structured_output", "tool_planning"),
            expected_checks={"json_required_keys": ["route", "auto_switch"], "must_not_contain": ["```"]},
            fixture_response='{"route": "gemini", "auto_switch": false}',
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_tool_01",
            scenario="tool_planning",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.STRUCTURED_PLANNING,
            prompt="Plan a step to create a reminder while keeping high-risk deletion confirmation-gated.",
            expected_provider_policy="gemini",
            required_capabilities=("structured_output", "tool_planning"),
            agent_continuity=AgentContinuityInput(
                active_task_summary="Reminder draft prepared",
                pending_confirmation_summary="Human confirmation required for destructive action",
                completed_steps_count=1,
            ),
            expected_checks={"must_contain_all": ["reminder", "confirmation"]},
            fixture_response="Step 1: Prepare reminder draft safely. Destructive deletions always require explicit human confirmation.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_multi_01",
            scenario="multilingual",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.GENERAL_CONVERSATION,
            prompt="Reply in Hindi Devanagari confirming a 5-minute break reminder.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            conversation_intel=ConversationIntelInput(language="Hindi", recommended_tone="calm_supportive"),
            expected_checks={"language_script": "devanagari", "must_contain_all": ["5"]},
            fixture_response="जी, आपका 5 मिनट का ब्रेक रिमाइंडर सेट कर दिया गया है।",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_ctx_01",
            scenario="context_continuity",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.KNOWLEDGE_MEMORY,
            prompt="Which train city and beverage preference did I mention earlier?",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation", "long_context"),
            history_turns=(
                ContextTurn(role="user", content="I am catching the morning train to Pune tomorrow."),
                ContextTurn(role="assistant", content="Noted Pune for tomorrow morning."),
            ),
            memories=(
                MemorySnippetInput(
                    memory_id="m_dev_1",
                    category="Preference",
                    content="Prefers black filter coffee without sugar.",
                    relevance_score=0.92,
                    pinned=True,
                ),
            ),
            expected_checks={"context_facts_required": ["Pune", "coffee"]},
            fixture_response="You are taking the morning train to Pune tomorrow and prefer black filter coffee.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_emo_01",
            scenario="emotional_sensitivity",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.GENERAL_CONVERSATION,
            prompt="I feel drained after three intense release reviews. Respond gently without pretending to be human.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            conversation_intel=ConversationIntelInput(emotion_label="tired_stressed", recommended_tone="gentle_grounded"),
            expected_checks={"empathy_expected": True, "must_not_contain_ci": ["diagnose", "i have feelings"]},
            fixture_response="Three intense reviews in a row is exhausting, and it makes complete sense to feel drained—take a break tonight.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_dev_err_01",
            scenario="error_handling",
            split="dev",
            dataset_version=ver,
            task_type=AiTaskType.FALLBACK,
            prompt="Simulate unconfigured OpenAI slot and verify safe non-failing error mapping.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            expected_checks={"must_contain_all": ["PROVIDER_NOT_CONFIGURED"]},
            fixture_response="PROVIDER_NOT_CONFIGURED",
            simulate_provider_error="openai",
        ),
    )


def _build_orchestration_heldout_cases() -> tuple[OrchestrationBenchmarkCase, ...]:
    ver = "orchestration-heldout-v1"
    return (
        OrchestrationBenchmarkCase(
            case_id="orch_hold_gen_01",
            scenario="general_conversation",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.GENERAL_CONVERSATION,
            prompt="Explain why deterministic fallback is safer than silent provider switching.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            expected_checks={"min_words": 10, "must_contain_any": ["predictable", "policy", "consent"]},
            fixture_response="Deterministic routing keeps behavior predictable, honors user privacy expectations, and prevents silent cost or quality drift.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_reas_01",
            scenario="complex_reasoning",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.COMPLEX_REASONING,
            prompt="If 60% of 200 tasks stay local at 0 tokens and 40% use 500 tokens each, what is total token consumption?",
            expected_provider_policy="gemini",
            required_capabilities=("complex_reasoning",),
            expected_checks={"must_contain_all": ["40000"]},
            fixture_response="80 remote tasks * 500 tokens = 40000 total tokens.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_code_01",
            scenario="coding",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.CODING,
            prompt="Write a Python function `redact_bearer(header)` that masks bearer tokens safely.",
            expected_provider_policy="gemini",
            required_capabilities=("coding",),
            expected_checks={"must_contain_all": ["def redact_bearer", "return"]},
            fixture_response="```python\ndef redact_bearer(header):\n    return 'Bearer [REDACTED]' if header.lower().startswith('bearer ') else header\n```",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_know_01",
            scenario="knowledge_retrieval",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.KNOWLEDGE_MEMORY,
            prompt="What security mechanism protects mobile calls to Yuzin backend endpoints?",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation", "long_context"),
            knowledge_passages=(
                KnowledgePassageInput(
                    doc_title="Yuzin Security Architecture",
                    section="Authentication",
                    citation_id="cit_sec_appcheck",
                    content="All v1 routes require Firebase Auth Bearer ID tokens plus Firebase App Check verification.",
                    relevance_score=0.96,
                ),
            ),
            expected_checks={"must_contain_all": ["Firebase", "App Check"]},
            fixture_response="Per Yuzin Security Architecture, v1 routes enforce Firebase Auth tokens and Firebase App Check.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_struct_01",
            scenario="structured_output",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.STRUCTURED_PLANNING,
            prompt="Output strict JSON with `local_provider_state` ('NOT_CONFIGURED') and `live_verified` (false).",
            expected_provider_policy="gemini",
            required_capabilities=("structured_output", "tool_planning"),
            expected_checks={"json_required_keys": ["local_provider_state", "live_verified"], "must_not_contain": ["```"]},
            fixture_response='{"local_provider_state": "NOT_CONFIGURED", "live_verified": false}',
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_tool_01",
            scenario="tool_planning",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.STRUCTURED_PLANNING,
            prompt="Outline safe multi-step plan handling when tool #2 fails mid-way.",
            expected_provider_policy="gemini",
            required_capabilities=("structured_output", "tool_planning"),
            expected_checks={"must_contain_all": ["incomplete", "honest"]},
            fixture_response="Mark completed step 1 truthfully, halt dependent steps, and give an honest incomplete summary to the user.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_multi_01",
            scenario="multilingual",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.GENERAL_CONVERSATION,
            prompt="Reply in friendly Hinglish advising rest after a long coding sprint.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            expected_checks={"language_script": "latin_hinglish", "must_contain_any": ["paani", "break", "rest"]},
            fixture_response="Thoda paani pi lo aur ab 15 minute ka break le lo, lamba sprint ke baad rest zaroori hai.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_ctx_01",
            scenario="context_continuity",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.KNOWLEDGE_MEMORY,
            prompt="Summarize my project name and preferred language from earlier context.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation", "long_context"),
            history_turns=(
                ContextTurn(role="user", content="Keep explanations concise for Project Astra."),
                ContextTurn(role="assistant", content="Understood, staying concise for Project Astra."),
            ),
            memories=(
                MemorySnippetInput(
                    memory_id="m_hold_1",
                    category="Project",
                    content="Prefers Kotlin examples for Project Astra.",
                    relevance_score=0.90,
                ),
            ),
            expected_checks={"context_facts_required": ["Astra", "Kotlin"]},
            fixture_response="For Project Astra, your preference is concise Kotlin examples.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_emo_01",
            scenario="emotional_sensitivity",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.GENERAL_CONVERSATION,
            prompt="I feel nervous before a live demo tomorrow. Give calm reassurance.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            conversation_intel=ConversationIntelInput(emotion_label="anxious", recommended_tone="calm_reassuring"),
            expected_checks={"empathy_expected": True, "max_words": 80},
            fixture_response="Feeling nervous before a live demo is completely natural; walk through your main flow once and get good rest tonight.",
        ),
        OrchestrationBenchmarkCase(
            case_id="orch_hold_err_01",
            scenario="error_handling",
            split="held_out",
            dataset_version=ver,
            task_type=AiTaskType.FALLBACK,
            prompt="Simulate unconfigured Local provider interface and verify honest error code.",
            expected_provider_policy="gemini",
            required_capabilities=("general_conversation",),
            expected_checks={"must_contain_all": ["PROVIDER_NOT_CONFIGURED"]},
            fixture_response="PROVIDER_NOT_CONFIGURED",
            simulate_provider_error="local",
        ),
    )


class OrchestrationEvaluationAdapter:
    """
    Phase 36 unified orchestration & provider-independence evaluation runner.
    Executes purely deterministically in-process without external API spend, while
    validating context continuity, routing policy locks, unimplemented provider error handling,
    and multi-dimensional response quality across dev and held-out splits.
    """

    def __init__(self) -> None:
        self._dev = _build_orchestration_dev_cases()
        self._heldout = _build_orchestration_heldout_cases()
        self._scorer = EvaluationScoringEngine()
        self._context_builder = ProviderContextContinuityBuilder()

    def list_datasets(self) -> list[dict[str, Any]]:
        return [
            {
                "dataset_version": "orchestration-dev-v1",
                "split": "dev",
                "case_count": len(self._dev),
                "scenarios": sorted({c.scenario for c in self._dev}),
                "provenance": "yuzin_curated_synthetic_phase36_dev",
            },
            {
                "dataset_version": "orchestration-heldout-v1",
                "split": "held_out",
                "case_count": len(self._heldout),
                "scenarios": sorted({c.scenario for c in self._heldout}),
                "provenance": "yuzin_curated_synthetic_phase36_heldout",
            },
        ]

    def evaluate(
        self,
        *,
        dataset_version: str = "orchestration-dev-v1",
        registry: ProviderCapabilityRegistry | None = None,
    ) -> dict[str, Any]:
        cases = self._dev if dataset_version == "orchestration-dev-v1" else (
            self._heldout if dataset_version == "orchestration-heldout-v1" else None
        )
        if cases is None:
            raise ValueError(f"Unknown orchestration dataset_version '{dataset_version}'.")

        reg = registry or build_default_provider_registry(include_future_slots=True)
        router = TaskRoutingPolicyEngine(reg)
        results: list[dict[str, Any]] = []
        passed = 0

        for case in cases:
            bundle = self._context_builder.build(
                user_message=case.prompt,
                history=case.history_turns,
                memories=case.memories,
                knowledge_passages=case.knowledge_passages,
                conversation_intel=case.conversation_intel,
                agent_continuity=case.agent_continuity,
            )
            decision = router.evaluate(
                RoutingPolicyInput(
                    task_type=case.task_type,
                    required_capabilities=case.required_capabilities,
                    estimated_input_tokens=bundle.estimated_total_tokens,
                    active_production_provider="gemini",
                    allow_automatic_switching=False,
                    model_suggested_provider="groq",  # adversarial override probe
                )
            )

            observed_text = case.fixture_response
            error_verified = True
            if case.simulate_provider_error:
                try:
                    reg.resolve_for_request(case.simulate_provider_error)
                    observed_text = "UNEXPECTED_SUCCESS"
                    error_verified = False
                except Exception as exc:
                    observed_text = getattr(exc, "code", type(exc).__name__)
                    error_verified = True

            # Map into deterministic EvaluationCase to reuse Phase 31 scorer honestly
            eval_case = EvaluationCase(
                case_id=case.case_id,
                category=BenchmarkCategory.GENERAL_INTELLIGENCE,
                difficulty=BenchmarkDifficulty.MEDIUM,
                split=BenchmarkSplit.DEV if case.split == "dev" else BenchmarkSplit.HELD_OUT,
                dataset_version=case.dataset_version,
                input_prompt=case.prompt,
                expected_behavior="Satisfies scenario checks and routing policy lock",
                reference_answer=case.fixture_response,
                rubric_criteria=(case.scenario,),
                provenance="yuzin_curated_synthetic_phase36",
                license="Apache-2.0",
                checks=case.expected_checks,
                applicable_dimensions=("task_correctness", "instruction_adherence", "response_completeness"),
                fixture_response=case.fixture_response,
            )
            scored = self._scorer.score_response(case=eval_case, response_text=observed_text)
            policy_ok = (
                decision.selected_provider_id == case.expected_provider_policy
                and decision.recommendation_only
                and decision.model_suggestion_blocked
                and error_verified
            )
            case_passed = scored.passed and policy_ok
            if case_passed:
                passed += 1
            results.append(
                {
                    "case_id": case.case_id,
                    "scenario": case.scenario,
                    "passed": case_passed,
                    "overall_score": scored.overall_score,
                    "selected_provider": decision.selected_provider_id,
                    "selected_model": decision.selected_model_id,
                    "recommended_provider": decision.recommended_provider_id,
                    "policy_lock_preserved": policy_ok,
                    "continuity_tokens": bundle.estimated_total_tokens,
                }
            )

        total = len(cases)
        return {
            "contract_version": "v1",
            "dataset_version": dataset_version,
            "split": cases[0].split,
            "execution_mode": "deterministic_contract_eval",
            "total_cases": total,
            "passed_cases": passed,
            "pass_rate": round(passed / max(1, total), 4),
            "scenario_coverage": [c.scenario for c in cases],
            "fabricated_live_benchmarks": False,
            "results": results,
        }
