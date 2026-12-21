"""Truthful 7-state Phase 44 capability registry (pure stdlib)."""

from __future__ import annotations

from typing import List, Optional

from .models import CapabilityRegistryEntry, CapabilityRuntimeState, SpecializedDomain


def capability_id_for(domain: SpecializedDomain) -> str:
    return f"cap_{domain.value}"


def build_capability_registry(
    embedding_available: bool = False,
    approved_docs_count: int = 0,
    research_adapter_available: bool = False,
    live_web_search_configured: bool = False,
    memory_enabled: bool = True,
    assistant_available: bool = True,
    model_provider_available: bool = True,
    failed_capability_id: Optional[str] = None,
) -> List[CapabilityRegistryEntry]:
    base_state = (
        CapabilityRuntimeState.AVAILABLE
        if model_provider_available
        else CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE
    )
    if approved_docs_count > 0 and embedding_available:
        doc_state = CapabilityRuntimeState.AVAILABLE
    elif approved_docs_count > 0:
        doc_state = CapabilityRuntimeState.DEGRADED
    elif not embedding_available:
        doc_state = CapabilityRuntimeState.NOT_CONFIGURED
    else:
        doc_state = CapabilityRuntimeState.CONFIGURED

    if live_web_search_configured and research_adapter_available:
        research_state = CapabilityRuntimeState.AVAILABLE
    elif research_adapter_available:
        research_state = CapabilityRuntimeState.DEGRADED
    else:
        research_state = CapabilityRuntimeState.NOT_CONFIGURED

    def make(
        cap_id: str,
        name: str,
        domains: List[SpecializedDomain],
        deps: List[str],
        state: CapabilityRuntimeState,
        limitations: str,
        fallback: str,
    ) -> CapabilityRegistryEntry:
        resolved = CapabilityRuntimeState.FAILED if failed_capability_id == cap_id else state
        return CapabilityRegistryEntry(
            capability_id=cap_id,
            display_name=name,
            supported_domains=domains,
            dependencies=deps,
            runtime_state=resolved,
            available=resolved in (CapabilityRuntimeState.AVAILABLE, CapabilityRuntimeState.DEGRADED),
            limitations=limitations,
            fallback_behavior=fallback,
            evaluation_status="DEV/HELD_OUT local unit tested",
            local_tested=True,
            externally_verified=False,
        )

    return [
        make(
            "cap_general_everyday",
            "General & Everyday Assistance",
            [SpecializedDomain.GENERAL_EVERYDAY],
            ["active_model_provider", "conversation_intel"],
            base_state,
            "Shared model only; no real-time knowledge without research adapters.",
            "Clear uncertainty response when offline or context is missing.",
        ),
        make(
            "cap_research_evidence",
            "Research & Evidence Synthesis",
            [SpecializedDomain.RESEARCH_EVIDENCE],
            ["research_engine", "knowledge_intel"],
            research_state,
            "Live web provider not configured; local/saved evidence only." if not live_web_search_configured else "Bounded retrieved-source citations only.",
            "Abstains on unverifiable current claims.",
        ),
        make(
            "cap_programming_engineering",
            "Programming & Software Engineering",
            [SpecializedDomain.PROGRAMMING_ENGINEERING],
            ["active_model_provider", "static_security_scan"],
            CapabilityRuntimeState.DEGRADED if model_provider_available else CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE,
            "No sandboxed compiler/runtime; suggestions are not executed or verified.",
            "Provides static security smells and test plan.",
        ),
        make(
            "cap_math_logic",
            "Mathematics & Logical Reasoning",
            [SpecializedDomain.MATH_LOGIC],
            ["local_arithmetic_verifier"],
            CapabilityRuntimeState.AVAILABLE,
            "Deterministic local evaluator covers arithmetic; symbolic proofs remain unverified heuristics.",
            "Shows step-by-step derivation and marks unverified claims.",
        ),
        make(
            "cap_science_technical",
            "Science & Technical Explanations",
            [SpecializedDomain.SCIENCE_TECHNICAL],
            ["knowledge_engine", "research_engine"],
            base_state,
            "Separates consensus from hypotheses; not a live literature search.",
            "States uncertainty and suggests primary sources.",
        ),
        make(
            "cap_writing_communication",
            "Writing & Multilingual Communication",
            [SpecializedDomain.WRITING_COMMUNICATION],
            ["multilingual_intel", "active_model_provider"],
            base_state,
            "English/Hindi/Hinglish tone adaptation depends on shared model.",
            "Preserves user intent and asks clarifying questions if ambiguous.",
        ),
        make(
            "cap_education_tutoring",
            "Education & Adaptive Tutoring",
            [SpecializedDomain.EDUCATION_TUTORING],
            ["conversation_intel", "memory_engine"],
            base_state,
            "Explanation does not prove learner mastery.",
            "Adds worked example and short check question.",
        ),
        make(
            "cap_planning_productivity",
            "Planning & Productivity",
            [SpecializedDomain.PLANNING_PRODUCTIVITY],
            ["personal_assistant"],
            CapabilityRuntimeState.AVAILABLE if assistant_available else CapabilityRuntimeState.DEGRADED,
            "No external calendar sync; mutations require confirmation.",
            "Returns structured plan without mutating tasks silently.",
        ),
        make(
            "cap_business_decision",
            "Business & Analytical Decision Support",
            [SpecializedDomain.BUSINESS_DECISION],
            ["cap_math_logic", "cap_research_evidence"],
            base_state,
            "Not licensed financial, legal, or investment advice.",
            "Lists assumptions, risks, and trade-offs explicitly.",
        ),
        make(
            "cap_creative_brainstorming",
            "Creative Thinking & Brainstorming",
            [SpecializedDomain.CREATIVE_BRAINSTORMING],
            ["active_model_provider"],
            base_state,
            "IP/originality clearance requires human review.",
            "Offers diverse structured concepts.",
        ),
        make(
            "cap_personal_assistance",
            "Personal Assistance & Contextual Guidance",
            [SpecializedDomain.PERSONAL_ASSISTANCE],
            ["memory_engine", "personal_assistant"],
            CapabilityRuntimeState.AVAILABLE if (memory_enabled and assistant_available) else CapabilityRuntimeState.DEGRADED,
            "Consent-gated owner memories only; zero cross-account sharing.",
            "Stateless operation when memory consent is disabled.",
        ),
        make(
            "cap_document_qa",
            "Document Analysis & Grounded Q&A",
            [SpecializedDomain.DOCUMENT_QA],
            ["knowledge_studio", "knowledge_intel"],
            doc_state,
            "Hybrid vector+keyword active." if embedding_available else "Semantic embeddings NOT_CONFIGURED; keyword/BM25 RRF fallback only.",
            "States clearly when approved passages do not match.",
        ),
    ]
