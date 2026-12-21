"""Phase 44 backend SpecializedIntelligenceEngine (pure stdlib, owner-isolated, bounded)."""

from __future__ import annotations

import hashlib
import time
import uuid
from typing import Callable, Dict, List, Optional

from app.knowledge_intel.sanitizer import sanitize_retrieved_content

from .classifier import MAX_COMPOSED_DOMAINS, classify_request, select_reasoning_policy
from .models import (
    EvidenceLayerLabel,
    MultiDomainPlan,
    SpecializedDomain,
)
from .quality import validate_plan
from .registry import build_capability_registry, capability_id_for
from .strategies import execute_domain_strategy


def _hash_owner(owner_id: str) -> str:
    return hashlib.sha256((owner_id or "local_user").encode("utf-8")).hexdigest()[:8]


class SpecializedIntelligenceEngine:
    def __init__(
        self,
        embedding_available: bool = False,
        research_adapter_available: bool = False,
        live_web_search_configured: bool = False,
        memory_enabled: bool = True,
        assistant_available: bool = True,
        model_provider_available: bool = True,
        clock_ms: Optional[Callable[[], int]] = None,
    ) -> None:
        self.embedding_available = embedding_available
        self.research_adapter_available = research_adapter_available
        self.live_web_search_configured = live_web_search_configured
        self.memory_enabled = memory_enabled
        self.assistant_available = assistant_available
        self.model_provider_available = model_provider_available
        self._clock_ms = clock_ms or (lambda: int(time.time() * 1000))
        self.total_requests = 0
        self.total_fallbacks = 0
        self.total_aborted = 0
        self.total_injections_neutralized = 0
        self.last_failure_redacted: Optional[str] = None
        self.failed_capability_id: Optional[str] = None

    def get_registry(self, approved_docs_count: int = 0):
        return build_capability_registry(
            embedding_available=self.embedding_available,
            approved_docs_count=approved_docs_count,
            research_adapter_available=self.research_adapter_available,
            live_web_search_configured=self.live_web_search_configured,
            memory_enabled=self.memory_enabled,
            assistant_available=self.assistant_available,
            model_provider_available=self.model_provider_available,
            failed_capability_id=self.failed_capability_id,
        )

    def plan_turn(
        self,
        query: str,
        owner_id: str,
        approved_documents: Optional[List[Dict]] = None,
        research_items: Optional[List[Dict]] = None,
        approved_memories: Optional[List[Dict]] = None,
        cancelled: bool = False,
        timeout_ms: Optional[int] = None,
        simulated_elapsed_ms: int = 0,
    ) -> MultiDomainPlan:
        if not owner_id or not str(owner_id).strip():
            raise ValueError("Trusted authenticated owner_id is required")
        if not isinstance(query, str):
            raise ValueError("query must be a string")
        if len(query) > 8000:
            raise ValueError("query exceeds maximum length (8000 chars)")

        started = self._clock_ms()
        safe_owner = owner_id.strip()
        owner_hash = _hash_owner(safe_owner)
        req_id = f"p44_{uuid.uuid4().hex[:8]}"

        q_san = sanitize_retrieved_content(query, max_chars=2400)
        clean_query = q_san.sanitized_text
        q_inj = len(q_san.matched_patterns) if q_san.injection_detected else 0
        secret_redacted = "credential_redacted" in q_san.matched_patterns

        classification = classify_request(clean_query)
        policy = select_reasoning_policy(clean_query, classification)
        budget = max(50, min(10_000, timeout_ms if timeout_ms is not None else policy.budget_ms))

        if cancelled or simulated_elapsed_ms > budget:
            self.total_aborted += 1
            self.total_fallbacks += 1
            reason = "Request cancelled by caller." if cancelled else f"Exceeded budget ({simulated_elapsed_ms}ms > {budget}ms)."
            self.last_failure_redacted = reason
            fb = execute_domain_strategy(SpecializedDomain.GENERAL_EVERYDAY, clean_query, None, classification.language_hint)
            fb.used_fallback = True
            fb.caveats.append(reason)
            report = validate_plan(clean_query, classification, policy, [fb], injection_neutralized_count=q_inj, secret_redacted=secret_redacted)
            return MultiDomainPlan(
                request_id=req_id,
                owner_id_hash=owner_hash,
                sanitized_query=clean_query,
                classification=classification,
                reasoning_policy=policy,
                domain_artifacts=[fb],
                evidence_layers_present=[EvidenceLayerLabel.MODEL_INTERPRETATION],
                unified_prompt_directive="Fallback active: answer clearly and note uncertainty.",
                user_visible_caveats=fb.caveats,
                quality_report=report,
                cancelled=cancelled,
                timed_out=(not cancelled and simulated_elapsed_ms > budget),
                latency_ms=max(0, self._clock_ms() - started),
            )

        # Strict owner isolation across documents, research, and memories
        owner_docs = [d for d in (approved_documents or []) if d.get("owner_id") == safe_owner and d.get("approved", True)]
        owner_research = [r for r in (research_items or []) if r.get("owner_id") == safe_owner]
        owner_memories = [m for m in (approved_memories or []) if m.get("owner_id") == safe_owner and m.get("content")]

        has_docs = bool(owner_docs)
        has_research = bool(owner_research)
        has_mem = self.memory_enabled and bool(owner_memories)

        if has_docs and classification.primary_domain != SpecializedDomain.DOCUMENT_QA and SpecializedDomain.DOCUMENT_QA not in classification.secondary_domains:
            classification = classify_request(clean_query, has_retrieved_docs=True)

        caps = {c.capability_id: c for c in self.get_registry(approved_docs_count=len(owner_docs))}
        active_domains = list(dict.fromkeys([classification.primary_domain] + classification.secondary_domains))[
            : min(policy.max_composed_domains, MAX_COMPOSED_DOMAINS)
        ]
        artifacts = [
            execute_domain_strategy(
                domain=d,
                query=clean_query,
                capability=caps.get(capability_id_for(d)),
                language_hint=classification.language_hint,
                has_approved_knowledge=has_docs,
                has_research_evidence=has_research,
                has_memory_context=has_mem,
            )
            for d in active_domains
        ]

        layers: List[EvidenceLayerLabel] = []
        for a in artifacts:
            for l in a.evidence_layers:
                if l not in layers:
                    layers.append(l)
        if has_mem and EvidenceLayerLabel.PERSONAL_MEMORY not in layers:
            layers.append(EvidenceLayerLabel.PERSONAL_MEMORY)

        retrieved_ids = {str(d.get("doc_id")) for d in owner_docs if d.get("doc_id")} | {
            str(r.get("source_id")) for r in owner_research if r.get("source_id")
        }
        quality = validate_plan(
            query=query,
            classification=classification,
            policy=policy,
            artifacts=artifacts,
            retrieved_citation_ids=retrieved_ids,
            injection_neutralized_count=q_inj,
            secret_redacted=secret_redacted,
        )

        directive_lines = [
            "INTERNAL SPECIALIZED GUIDANCE (Do NOT expose internal domain labels unless asked)",
            f"- Language: {classification.language_hint}; keep Yuzin's single warm voice.",
            f"- Depth: {policy.depth_level.value} (no hidden CoT).",
        ]
        for a in artifacts:
            directive_lines.append(f"* [{a.domain.value}]: {' '.join(a.guidance_lines)}")

        caveats = list(dict.fromkeys([cv for a in artifacts for cv in a.caveats] + quality.warnings))
        self.total_requests += 1
        if any(a.used_fallback for a in artifacts):
            self.total_fallbacks += 1
        self.total_injections_neutralized += quality.injection_neutralized_count

        return MultiDomainPlan(
            request_id=req_id,
            owner_id_hash=owner_hash,
            sanitized_query=clean_query,
            classification=classification,
            reasoning_policy=policy,
            domain_artifacts=artifacts,
            evidence_layers_present=layers,
            unified_prompt_directive="\n".join(directive_lines),
            user_visible_caveats=caveats,
            quality_report=quality,
            latency_ms=max(0, self._clock_ms() - started),
        )
