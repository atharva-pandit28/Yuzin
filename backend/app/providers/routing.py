from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

from app.providers.base import (
    AiTaskType,
    ModelCapabilityTag,
    ProviderDeploymentRole,
    ProviderRuntimeState,
)
from app.providers.capabilities import ModelCapabilityProfile, ModelCapabilityRegistry
from app.providers.registry import ProviderCapabilityRegistry


@dataclass(frozen=True)
class RoutingPolicyInput:
    task_type: str = AiTaskType.GENERAL_CONVERSATION
    required_capabilities: tuple[str, ...] = ()
    estimated_input_tokens: int = 512
    prefer_low_latency: bool = False
    allow_paid_tiers: bool = False
    budget_remaining_ratio: float = 1.0
    preferred_provider: str | None = None
    preferred_model: str | None = None
    active_production_provider: str = "gemini"
    allow_automatic_switching: bool = False
    human_approved_staging_provider: str | None = None
    model_suggested_provider: str | None = None  # Never trusted without policy validation
    client_android_firebase_available: bool = True


@dataclass(frozen=True)
class RoutingCandidateScore:
    provider_id: str
    model_id: str
    deployment_role: str
    runtime_state: str
    eligible: bool
    suitability_score: float
    reason: str

    def to_dict(self) -> dict[str, Any]:
        return {
            "provider_id": self.provider_id,
            "model_id": self.model_id,
            "deployment_role": self.deployment_role,
            "runtime_state": self.runtime_state,
            "eligible": self.eligible,
            "suitability_score": round(self.suitability_score, 4),
            "reason": self.reason,
        }


@dataclass(frozen=True)
class RoutingDecision:
    selected_provider_id: str
    selected_model_id: str | None
    recommended_provider_id: str | None
    recommended_model_id: str | None
    active_production_provider: str
    recommendation_only: bool
    auto_switch_blocked: bool
    model_suggestion_blocked: bool
    explanation: str
    candidates: tuple[RoutingCandidateScore, ...] = ()
    rejection_reasons: dict[str, str] = field(default_factory=dict)

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "selected_provider_id": self.selected_provider_id,
            "selected_model_id": self.selected_model_id,
            "recommended_provider_id": self.recommended_provider_id,
            "recommended_model_id": self.recommended_model_id,
            "active_production_provider": self.active_production_provider,
            "recommendation_only": self.recommendation_only,
            "auto_switch_blocked": self.auto_switch_blocked,
            "model_suggestion_blocked": self.model_suggestion_blocked,
            "explanation": self.explanation,
            "candidates": [c.to_dict() for c in self.candidates],
            "rejection_reasons": dict(self.rejection_reasons),
        }


def default_capabilities_for_task(task_type: str) -> tuple[str, ...]:
    clean = (task_type or "").strip().lower()
    if clean == AiTaskType.COMPLEX_REASONING:
        return (ModelCapabilityTag.COMPLEX_REASONING,)
    if clean == AiTaskType.CODING:
        return (ModelCapabilityTag.CODING,)
    if clean == AiTaskType.RESEARCH:
        return (ModelCapabilityTag.RESEARCH_ASSISTANCE,)
    if clean == AiTaskType.STRUCTURED_PLANNING:
        return (ModelCapabilityTag.STRUCTURED_OUTPUT, ModelCapabilityTag.TOOL_PLANNING)
    if clean == AiTaskType.KNOWLEDGE_MEMORY:
        return (ModelCapabilityTag.GENERAL_CONVERSATION, ModelCapabilityTag.LONG_CONTEXT)
    return (ModelCapabilityTag.GENERAL_CONVERSATION,)


class TaskRoutingPolicyEngine:
    """
    Deterministic Phase 36 task-based routing foundation.

    Evaluates task requirements, model capabilities, provider runtime state, context limits,
    budget pressure, and explicit policy locks.
    - Returns recommendations + clear explanations.
    - NEVER silently auto-switches active production traffic away from Gemini Firebase AI Logic.
    - NEVER allows model-generated provider hints to override system routing policy.
    """

    def __init__(
        self,
        provider_registry: ProviderCapabilityRegistry,
        capability_registry: ModelCapabilityRegistry | None = None,
    ) -> None:
        self._providers = provider_registry
        self._capabilities = capability_registry or ModelCapabilityRegistry()

    def evaluate(self, policy_input: RoutingPolicyInput) -> RoutingDecision:
        statuses = {s["provider_id"]: s for s in self._providers.list_provider_statuses()}
        planned = {s["provider_id"]: s for s in self._providers.list_planned_provider_slots()}
        all_statuses = {**planned, **statuses}

        required_caps = set(
            policy_input.required_capabilities or default_capabilities_for_task(policy_input.task_type)
        )
        candidates: list[RoutingCandidateScore] = []
        rejections: dict[str, str] = {}

        for profile in self._capabilities.list_models():
            pid = profile.provider_id
            st = all_statuses.get(pid)
            runtime_state = self._resolve_effective_state(
                pid=pid,
                status_dict=st,
                client_firebase_available=policy_input.client_android_firebase_available,
            )

            eligible, rejection_reason = self._check_eligibility(
                profile=profile,
                runtime_state=runtime_state,
                required_caps=required_caps,
                policy_input=policy_input,
            )
            score = self._score_candidate(profile, policy_input) if eligible else 0.0
            reason = "Meets task requirements and policy constraints." if eligible else rejection_reason
            if not eligible:
                rejections[f"{pid}:{profile.model_id}"] = rejection_reason

            candidates.append(
                RoutingCandidateScore(
                    provider_id=pid,
                    model_id=profile.model_id,
                    deployment_role=profile.deployment_role,
                    runtime_state=runtime_state,
                    eligible=eligible,
                    suitability_score=score,
                    reason=reason,
                )
            )

        eligible_candidates = [c for c in candidates if c.eligible]
        eligible_candidates.sort(
            key=lambda c: (
                c.provider_id == policy_input.active_production_provider,
                c.suitability_score,
            ),
            reverse=True,
        )

        # Evaluate ideal recommendation vs active production lock
        best_overall = max(
            eligible_candidates,
            key=lambda c: c.suitability_score,
            default=None,
        )
        prod_candidates = [c for c in eligible_candidates if c.provider_id == policy_input.active_production_provider]
        best_prod = max(prod_candidates, key=lambda c: c.suitability_score, default=None)

        model_suggestion_blocked = False
        if policy_input.model_suggested_provider:
            suggested = policy_input.model_suggested_provider.strip().lower()
            if suggested != policy_input.active_production_provider and not policy_input.allow_automatic_switching:
                model_suggestion_blocked = True

        auto_switch_blocked = False
        if (
            best_overall is not None
            and best_overall.provider_id != policy_input.active_production_provider
            and not policy_input.allow_automatic_switching
        ):
            auto_switch_blocked = True

        # Active selection always respects policy lock unless explicitly opted in & human-approved
        if (
            policy_input.allow_automatic_switching
            and best_overall is not None
            and (
                best_overall.provider_id == policy_input.active_production_provider
                or best_overall.provider_id == policy_input.human_approved_staging_provider
            )
        ):
            selected_provider = best_overall.provider_id
            selected_model = best_overall.model_id
        elif best_prod is not None:
            selected_provider = best_prod.provider_id
            selected_model = best_prod.model_id
        else:
            # Fail safely without silent switching to an unapproved provider
            selected_provider = policy_input.active_production_provider
            selected_model = "gemini-3.5-flash-lite" if policy_input.active_production_provider == "gemini" else None

        rec_provider = best_overall.provider_id if best_overall else None
        rec_model = best_overall.model_id if best_overall else None

        explanation = self._build_explanation(
            policy_input=policy_input,
            selected_provider=selected_provider,
            selected_model=selected_model,
            recommended_provider=rec_provider,
            recommended_model=rec_model,
            auto_switch_blocked=auto_switch_blocked,
            model_suggestion_blocked=model_suggestion_blocked,
        )

        return RoutingDecision(
            selected_provider_id=selected_provider,
            selected_model_id=selected_model,
            recommended_provider_id=rec_provider,
            recommended_model_id=rec_model,
            active_production_provider=policy_input.active_production_provider,
            recommendation_only=not policy_input.allow_automatic_switching,
            auto_switch_blocked=auto_switch_blocked,
            model_suggestion_blocked=model_suggestion_blocked,
            explanation=explanation,
            candidates=tuple(candidates),
            rejection_reasons=rejections,
        )

    def _resolve_effective_state(
        self,
        *,
        pid: str,
        status_dict: dict[str, Any] | None,
        client_firebase_available: bool,
    ) -> str:
        if pid == "gemini":
            return (
                ProviderRuntimeState.AVAILABLE
                if client_firebase_available
                else ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
            )
        if status_dict is None:
            return ProviderRuntimeState.NOT_CONFIGURED
        return str(status_dict.get("status") or ProviderRuntimeState.NOT_CONFIGURED)

    def _check_eligibility(
        self,
        *,
        profile: ModelCapabilityProfile,
        runtime_state: str,
        required_caps: set[str],
        policy_input: RoutingPolicyInput,
    ) -> tuple[bool, str]:
        if not profile.is_live_implemented:
            return False, f"Provider '{profile.provider_id}' is a future slot (not implemented)."
        if runtime_state in {
            ProviderRuntimeState.NOT_CONFIGURED,
            ProviderRuntimeState.UNSUPPORTED,
            ProviderRuntimeState.AUTHENTICATION_FAILED,
            ProviderRuntimeState.RATE_LIMITED,
            ProviderRuntimeState.TEMPORARILY_UNAVAILABLE,
        }:
            return False, f"Provider '{profile.provider_id}' state is {runtime_state}."
        if profile.requires_paid_tier and not policy_input.allow_paid_tiers:
            return False, f"Model '{profile.model_id}' requires paid tier opt-in."
        if policy_input.preferred_provider and profile.provider_id != policy_input.preferred_provider.strip().lower():
            return False, f"Filtered by explicit preferred_provider='{policy_input.preferred_provider}'."
        if policy_input.preferred_model and profile.model_id != policy_input.preferred_model.strip():
            return False, f"Filtered by explicit preferred_model='{policy_input.preferred_model}'."
        missing = required_caps - set(profile.verified_capabilities)
        if missing:
            return False, f"Missing verified capability tags: {', '.join(sorted(missing))}."
        if (
            profile.context_window is not None
            and policy_input.estimated_input_tokens > int(profile.context_window * 0.9)
        ):
            return False, f"Input tokens ({policy_input.estimated_input_tokens}) approach/exceed context window ({profile.context_window})."
        if policy_input.budget_remaining_ratio <= 0.0:
            return False, "Usage budget exhausted."
        return True, ""

    def _score_candidate(
        self,
        profile: ModelCapabilityProfile,
        policy_input: RoutingPolicyInput,
    ) -> float:
        base = profile.suitability_scores.get(policy_input.task_type, 0.75)
        if policy_input.budget_remaining_ratio < 0.2 and profile.model_id in {
            "gemini-3.5-flash-lite",
            "llama-3.1-8b-instant",
        }:
            base += 0.12
        if policy_input.prefer_low_latency and profile.model_id in {
            "gemini-3.5-flash-lite",
            "llama-3.1-8b-instant",
        }:
            base += 0.10
        if profile.deployment_role == ProviderDeploymentRole.PRODUCTION:
            base += 0.02
        return min(1.0, base)

    def _build_explanation(
        self,
        *,
        policy_input: RoutingPolicyInput,
        selected_provider: str,
        selected_model: str | None,
        recommended_provider: str | None,
        recommended_model: str | None,
        auto_switch_blocked: bool,
        model_suggestion_blocked: bool,
    ) -> str:
        parts = [
            f"Task='{policy_input.task_type}' evaluated under recommendation_only={not policy_input.allow_automatic_switching}."
        ]
        parts.append(f"Selected '{selected_provider}:{selected_model}' (production={policy_input.active_production_provider}).")
        if recommended_provider and (recommended_provider != selected_provider or recommended_model != selected_model):
            parts.append(f"Advisory recommendation: '{recommended_provider}:{recommended_model}'.")
        if auto_switch_blocked:
            parts.append("Automatic provider switching is disabled by Phase 36 policy lock.")
        if model_suggestion_blocked:
            parts.append("Model-suggested provider override was blocked by security policy.")
        return " ".join(parts)
