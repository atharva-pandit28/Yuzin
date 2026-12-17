from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

from app.providers.base import ModelCapabilityTag, ProviderDeploymentRole


@dataclass(frozen=True)
class ModelCapabilityProfile:
    provider_id: str
    model_id: str
    display_name: str
    deployment_role: str
    context_window: int | None
    max_output_tokens: int | None
    supports_streaming: bool
    supports_structured_output: bool
    supports_tool_calling: bool
    verified_capabilities: tuple[str, ...]
    unknown_capabilities: tuple[str, ...] = ()
    suitability_scores: dict[str, float] = field(default_factory=dict)
    pricing_input_per_1m_usd: float | None = None
    pricing_output_per_1m_usd: float | None = None
    requires_paid_tier: bool = False
    is_live_implemented: bool = True
    notes: str = ""

    def supports(self, capability: str) -> bool:
        clean = capability.strip().lower()
        return clean in self.verified_capabilities

    def to_dict(self) -> dict[str, Any]:
        return {
            "provider_id": self.provider_id,
            "model_id": self.model_id,
            "display_name": self.display_name,
            "deployment_role": self.deployment_role,
            "context_window": self.context_window,
            "max_output_tokens": self.max_output_tokens,
            "supports_streaming": self.supports_streaming,
            "supports_structured_output": self.supports_structured_output,
            "supports_tool_calling": self.supports_tool_calling,
            "verified_capabilities": list(self.verified_capabilities),
            "unknown_capabilities": list(self.unknown_capabilities),
            "suitability_scores": dict(self.suitability_scores),
            "pricing_input_per_1m_usd": self.pricing_input_per_1m_usd,
            "pricing_output_per_1m_usd": self.pricing_output_per_1m_usd,
            "requires_paid_tier": self.requires_paid_tier,
            "is_live_implemented": self.is_live_implemented,
            "notes": self.notes,
        }


class ModelCapabilityRegistry:
    """
    Maintains verified model capability declarations across registered providers and future slots.
    Capabilities that have not been verified stay explicitly listed in `unknown_capabilities`.
    """

    def __init__(self, profiles: list[ModelCapabilityProfile] | None = None) -> None:
        self._profiles: dict[tuple[str, str], ModelCapabilityProfile] = {}
        for profile in profiles if profiles is not None else _default_model_profiles():
            self.register_model(profile)

    def register_model(self, profile: ModelCapabilityProfile) -> None:
        key = (profile.provider_id.strip().lower(), profile.model_id.strip())
        self._profiles[key] = profile

    def get_model(self, provider_id: str, model_id: str) -> ModelCapabilityProfile | None:
        return self._profiles.get((provider_id.strip().lower(), model_id.strip()))

    def list_models(self, provider_id: str | None = None) -> list[ModelCapabilityProfile]:
        if provider_id is None:
            return sorted(self._profiles.values(), key=lambda p: (p.provider_id, p.model_id))
        clean = provider_id.strip().lower()
        return sorted(
            (p for p in self._profiles.values() if p.provider_id.lower() == clean),
            key=lambda p: p.model_id,
        )

    def find_capable_models(
        self,
        required_capabilities: tuple[str, ...] | list[str],
        *,
        min_context_tokens: int = 0,
    ) -> list[ModelCapabilityProfile]:
        required = {c.strip().lower() for c in required_capabilities if c and c.strip()}
        matches: list[ModelCapabilityProfile] = []
        for profile in self._profiles.values():
            if not profile.is_live_implemented:
                continue
            if required and not required.issubset(set(profile.verified_capabilities)):
                continue
            if min_context_tokens > 0 and (profile.context_window is None or profile.context_window < min_context_tokens):
                continue
            matches.append(profile)
        return sorted(matches, key=lambda p: (p.provider_id, p.model_id))


def _default_model_profiles() -> list[ModelCapabilityProfile]:
    return [
        # Gemini (Active Production via Android Firebase AI Logic)
        ModelCapabilityProfile(
            provider_id="gemini",
            model_id="gemini-3.8-flash",
            display_name="Gemini 3.8 Flash (Production Firebase AI Logic)",
            deployment_role=ProviderDeploymentRole.PRODUCTION,
            context_window=1_000_000,
            max_output_tokens=8_192,
            supports_streaming=True,
            supports_structured_output=True,
            supports_tool_calling=True,
            verified_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.COMPLEX_REASONING,
                ModelCapabilityTag.CODING,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.TOOL_PLANNING,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.LONG_CONTEXT,
                ModelCapabilityTag.RESEARCH_ASSISTANCE,
            ),
            suitability_scores={
                "general_conversation": 0.94,
                "complex_reasoning": 0.88,
                "coding": 0.87,
                "research": 0.92,
                "structured_planning": 0.90,
                "knowledge_memory": 0.92,
            },
            requires_paid_tier=False,
            is_live_implemented=True,
            notes="Active Android production model via Firebase AI Logic (Spark & Blaze).",
        ),
        ModelCapabilityProfile(
            provider_id="gemini",
            model_id="gemini-3.5-flash-lite",
            display_name="Gemini 3.5 Flash Lite (Fast Production Tier)",
            deployment_role=ProviderDeploymentRole.PRODUCTION,
            context_window=1_000_000,
            max_output_tokens=4_096,
            supports_streaming=True,
            supports_structured_output=True,
            supports_tool_calling=False,
            verified_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.LONG_CONTEXT,
            ),
            unknown_capabilities=(ModelCapabilityTag.TOOL_PLANNING,),
            suitability_scores={
                "general_conversation": 0.90,
                "complex_reasoning": 0.72,
                "coding": 0.75,
                "research": 0.76,
                "structured_planning": 0.78,
                "knowledge_memory": 0.84,
            },
            requires_paid_tier=False,
            is_live_implemented=True,
            notes="Low-latency fallback and Economy tier on Android Firebase AI Logic.",
        ),
        ModelCapabilityProfile(
            provider_id="gemini",
            model_id="gemini-4-argon",
            display_name="Gemini 4 Argon (Deep Reasoning Opt-In)",
            deployment_role=ProviderDeploymentRole.PRODUCTION,
            context_window=1_000_000,
            max_output_tokens=8_192,
            supports_streaming=True,
            supports_structured_output=True,
            supports_tool_calling=True,
            verified_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.COMPLEX_REASONING,
                ModelCapabilityTag.CODING,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.TOOL_PLANNING,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.LONG_CONTEXT,
                ModelCapabilityTag.RESEARCH_ASSISTANCE,
            ),
            suitability_scores={
                "general_conversation": 0.88,
                "complex_reasoning": 0.96,
                "coding": 0.95,
                "research": 0.94,
                "structured_planning": 0.94,
                "knowledge_memory": 0.91,
            },
            requires_paid_tier=True,
            is_live_implemented=True,
            notes="Requires Firebase Blaze billing opt-in; disabled by default on Spark builds.",
        ),
        # Groq (Server-side Staging / Evaluation Candidate)
        ModelCapabilityProfile(
            provider_id="groq",
            model_id="llama-3.3-70b-versatile",
            display_name="Llama 3.3 70B Versatile (Groq Server Staging)",
            deployment_role=ProviderDeploymentRole.STAGING,
            context_window=131_072,
            max_output_tokens=32_768,
            supports_streaming=True,
            supports_structured_output=True,
            supports_tool_calling=True,
            verified_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.COMPLEX_REASONING,
                ModelCapabilityTag.CODING,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.TOOL_PLANNING,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.LONG_CONTEXT,
            ),
            unknown_capabilities=(ModelCapabilityTag.RESEARCH_ASSISTANCE,),
            suitability_scores={
                "general_conversation": 0.89,
                "complex_reasoning": 0.88,
                "coding": 0.89,
                "research": 0.78,
                "structured_planning": 0.86,
                "knowledge_memory": 0.87,
            },
            requires_paid_tier=False,
            is_live_implemented=True,
            notes="Server-side staging adapter; live API key unverified in offline test environment.",
        ),
        ModelCapabilityProfile(
            provider_id="groq",
            model_id="llama-3.1-8b-instant",
            display_name="Llama 3.1 8B Instant (Groq Low-Latency Staging)",
            deployment_role=ProviderDeploymentRole.STAGING,
            context_window=131_072,
            max_output_tokens=8_192,
            supports_streaming=True,
            supports_structured_output=True,
            supports_tool_calling=False,
            verified_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.LONG_CONTEXT,
            ),
            unknown_capabilities=(ModelCapabilityTag.TOOL_PLANNING, ModelCapabilityTag.RESEARCH_ASSISTANCE),
            suitability_scores={
                "general_conversation": 0.82,
                "complex_reasoning": 0.68,
                "coding": 0.72,
                "research": 0.65,
                "structured_planning": 0.74,
                "knowledge_memory": 0.76,
            },
            requires_paid_tier=False,
            is_live_implemented=True,
            notes="Fast server-side candidate; not enabled for production traffic without approval.",
        ),
        # OpenAI Future Slot (Truthfully unconfigured & unimplemented)
        ModelCapabilityProfile(
            provider_id="openai",
            model_id="unconfigured",
            display_name="OpenAI Server Adapter (Future Slot)",
            deployment_role=ProviderDeploymentRole.FUTURE_SLOT,
            context_window=None,
            max_output_tokens=None,
            supports_streaming=False,
            supports_structured_output=False,
            supports_tool_calling=False,
            verified_capabilities=(),
            unknown_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.COMPLEX_REASONING,
                ModelCapabilityTag.CODING,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.TOOL_PLANNING,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.LONG_CONTEXT,
                ModelCapabilityTag.RESEARCH_ASSISTANCE,
            ),
            is_live_implemented=False,
            notes="Future server-side provider slot. Capabilities remain UNKNOWN until configured and verified.",
        ),
        # Local Model Interface Slot (Truthfully unconfigured & unimplemented)
        ModelCapabilityProfile(
            provider_id="local",
            model_id="unconfigured",
            display_name="Local Inference Provider (Future Interface)",
            deployment_role=ProviderDeploymentRole.FUTURE_SLOT,
            context_window=None,
            max_output_tokens=None,
            supports_streaming=False,
            supports_structured_output=False,
            supports_tool_calling=False,
            verified_capabilities=(),
            unknown_capabilities=(
                ModelCapabilityTag.GENERAL_CONVERSATION,
                ModelCapabilityTag.COMPLEX_REASONING,
                ModelCapabilityTag.CODING,
                ModelCapabilityTag.STRUCTURED_OUTPUT,
                ModelCapabilityTag.TOOL_PLANNING,
                ModelCapabilityTag.STREAMING,
                ModelCapabilityTag.LONG_CONTEXT,
                ModelCapabilityTag.RESEARCH_ASSISTANCE,
            ),
            is_live_implemented=False,
            notes="Future local engine interface only; no local model binary is installed or running.",
        ),
    ]
