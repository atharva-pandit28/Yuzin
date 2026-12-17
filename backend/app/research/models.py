from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Any


class ResearchLifecycleState(str, Enum):
    RESEARCHING = "RESEARCHING"
    REVIEWING_SOURCES = "REVIEWING_SOURCES"
    COMPARING_EVIDENCE = "COMPARING_EVIDENCE"
    PREPARING_FINDINGS = "PREPARING_FINDINGS"
    COMPLETED = "COMPLETED"
    PARTIALLY_COMPLETED = "PARTIALLY_COMPLETED"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class ResearchDomain(str, Enum):
    CURRENT_EVENTS = "CURRENT_EVENTS"
    COMPARISON = "COMPARISON"
    TECHNICAL_DOCS = "TECHNICAL_DOCS"
    PRODUCT_TECH = "PRODUCT_TECH"
    MULTI_SOURCE_SUMMARY = "MULTI_SOURCE_SUMMARY"
    HISTORICAL = "HISTORICAL"
    FACT_VERIFICATION = "FACT_VERIFICATION"
    SCIENTIFIC_HEALTH = "SCIENTIFIC_HEALTH"
    POLICY_LEGAL = "POLICY_LEGAL"
    LOCAL_KNOWLEDGE = "LOCAL_KNOWLEDGE"
    GENERAL_INVESTIGATION = "GENERAL_INVESTIGATION"


class SourceType(str, Enum):
    KNOWLEDGE_LIBRARY = "KNOWLEDGE_LIBRARY"
    CURATED_REFERENCE = "CURATED_REFERENCE"
    PUBLIC_WEB_SEARCH = "PUBLIC_WEB_SEARCH"
    OFFICIAL_DOCS_CONNECTOR = "OFFICIAL_DOCS_CONNECTOR"
    USER_SUPPLIED_DOCUMENT = "USER_SUPPLIED_DOCUMENT"
    PROVIDER_GROUNDED_SEARCH = "PROVIDER_GROUNDED_SEARCH"


class SourceAuthorityTier(str, Enum):
    PRIMARY_OFFICIAL = "PRIMARY_OFFICIAL"
    ACADEMIC_PEER_REVIEWED = "ACADEMIC_PEER_REVIEWED"
    INSTITUTIONAL_RESEARCH = "INSTITUTIONAL_RESEARCH"
    ESTABLISHED_REFERENCE = "ESTABLISHED_REFERENCE"
    GENERAL_WEB = "GENERAL_WEB"
    USER_PROVIDED = "USER_PROVIDED"
    LOW_CONFIDENCE = "LOW_CONFIDENCE"


class RecencyStatus(str, Enum):
    FRESH = "FRESH"
    ACCEPTABLE = "ACCEPTABLE"
    POTENTIALLY_STALE = "POTENTIALLY_STALE"
    OUTDATED = "OUTDATED"
    UNKNOWN = "UNKNOWN"


class EvidenceStatus(str, Enum):
    SUPPORTED = "SUPPORTED"
    PARTIALLY_SUPPORTED = "PARTIALLY_SUPPORTED"
    CONFLICTING = "CONFLICTING"
    UNVERIFIED = "UNVERIFIED"
    OUTDATED = "OUTDATED"
    INSUFFICIENT_EVIDENCE = "INSUFFICIENT_EVIDENCE"


class StatementKind(str, Enum):
    FACT = "FACT"
    INTERPRETATION = "INTERPRETATION"
    ESTIMATE = "ESTIMATE"
    OPINION = "OPINION"


class ProposalApprovalState(str, Enum):
    PENDING_REVIEW = "PENDING_REVIEW"
    APPROVED = "APPROVED"
    REJECTED = "REJECTED"


@dataclass(frozen=True)
class ResearchBounds:
    max_sub_questions: int = 4
    max_sources_per_query: int = 8
    max_total_sources: int = 12
    max_retries_per_adapter: int = 1
    task_timeout_seconds: float = 15.0
    cache_ttl_seconds: float = 300.0


@dataclass(frozen=True)
class ResearchIntentDecision:
    should_research: bool
    domain: ResearchDomain
    reason: str
    confidence: float
    is_time_sensitive: bool
    is_follow_up: bool
    requires_multi_source_comparison: bool
    recommended_sub_questions: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "should_research": self.should_research,
            "domain": self.domain.value,
            "reason": self.reason,
            "confidence": round(self.confidence, 3),
            "is_time_sensitive": self.is_time_sensitive,
            "is_follow_up": self.is_follow_up,
            "requires_multi_source_comparison": self.requires_multi_source_comparison,
            "recommended_sub_questions": list(self.recommended_sub_questions),
        }


@dataclass(frozen=True)
class SourceRetrievalAdapterStatus:
    adapter_id: str
    source_type: SourceType
    display_name: str
    configured: bool
    available: bool
    live_web_capable: bool
    detail: str
    last_error: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "adapter_id": self.adapter_id,
            "source_type": self.source_type.value,
            "display_name": self.display_name,
            "configured": self.configured,
            "available": self.available,
            "live_web_capable": self.live_web_capable,
            "detail": self.detail,
            "last_error": self.last_error,
        }


@dataclass(frozen=True)
class SourceQualityAssessment:
    authority_tier: SourceAuthorityTier
    is_primary_source: bool
    recency_status: RecencyStatus
    quality_score: float
    relevance_score: float
    conflict_of_interest_risk: bool
    injection_risk_detected: bool
    assessment_notes: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "authority_tier": self.authority_tier.value,
            "is_primary_source": self.is_primary_source,
            "recency_status": self.recency_status.value,
            "quality_score": round(self.quality_score, 3),
            "relevance_score": round(self.relevance_score, 3),
            "conflict_of_interest_risk": self.conflict_of_interest_risk,
            "injection_risk_detected": self.injection_risk_detected,
            "assessment_notes": list(self.assessment_notes),
        }


@dataclass(frozen=True)
class RetrievedSourceRecord:
    source_id: str
    citation_index: int
    source_type: SourceType
    adapter_id: str
    title: str
    url: str
    domain: str
    snippet: str
    published_at: str | None
    updated_at: str | None
    retrieved_at_ms: int
    query_used: str
    author_or_publisher: str | None = None
    doc_id: str | None = None
    chunk_id: str | None = None
    raw_metadata: dict[str, Any] = field(default_factory=dict)
    url_validated: bool = True
    sanitized_from_injection: bool = False
    quality: SourceQualityAssessment | None = None

    def to_dict(self) -> dict[str, Any]:
        return {
            "source_id": self.source_id,
            "citation_index": self.citation_index,
            "source_type": self.source_type.value,
            "adapter_id": self.adapter_id,
            "title": self.title,
            "url": self.url,
            "domain": self.domain,
            "snippet": self.snippet,
            "published_at": self.published_at,
            "updated_at": self.updated_at,
            "retrieved_at_ms": self.retrieved_at_ms,
            "query_used": self.query_used,
            "author_or_publisher": self.author_or_publisher,
            "doc_id": self.doc_id,
            "chunk_id": self.chunk_id,
            "url_validated": self.url_validated,
            "sanitized_from_injection": self.sanitized_from_injection,
            "quality": self.quality.to_dict() if self.quality else None,
        }


@dataclass(frozen=True)
class ClaimEvidenceRecord:
    claim_id: str
    claim_text: str
    statement_kind: StatementKind
    status: EvidenceStatus
    confidence: float
    supporting_source_ids: tuple[str, ...]
    contradicting_source_ids: tuple[str, ...]
    supporting_citation_indices: tuple[int, ...]
    contradicting_citation_indices: tuple[int, ...]
    time_sensitive: bool
    caveat: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "claim_id": self.claim_id,
            "claim_text": self.claim_text,
            "statement_kind": self.statement_kind.value,
            "status": self.status.value,
            "confidence": round(self.confidence, 3),
            "supporting_source_ids": list(self.supporting_source_ids),
            "contradicting_source_ids": list(self.contradicting_source_ids),
            "supporting_citation_indices": list(self.supporting_citation_indices),
            "contradicting_citation_indices": list(self.contradicting_citation_indices),
            "time_sensitive": self.time_sensitive,
            "caveat": self.caveat,
        }


@dataclass(frozen=True)
class KnowledgeIngestionProposal:
    proposal_id: str
    owner_uid: str
    task_id: str
    title: str
    summary_markdown: str
    source_urls: tuple[str, ...]
    citation_count: int
    retrieved_at_ms: int
    published_at: str | None
    approval_state: ProposalApprovalState = ProposalApprovalState.PENDING_REVIEW
    ingested_doc_id: str | None = None
    ingested_version: int | None = None
    dedup_action: str | None = None

    def to_dict(self) -> dict[str, Any]:
        return {
            "proposal_id": self.proposal_id,
            "owner_uid": self.owner_uid,
            "task_id": self.task_id,
            "title": self.title,
            "summary_markdown": self.summary_markdown,
            "source_urls": list(self.source_urls),
            "citation_count": self.citation_count,
            "retrieved_at_ms": self.retrieved_at_ms,
            "published_at": self.published_at,
            "approval_state": self.approval_state.value,
            "ingested_doc_id": self.ingested_doc_id,
            "ingested_version": self.ingested_version,
            "dedup_action": self.dedup_action,
        }


@dataclass(frozen=True)
class ResearchTaskResult:
    task_id: str
    owner_uid: str
    query: str
    sanitized_external_query: str
    lifecycle_state: ResearchLifecycleState
    stage_history: tuple[str, ...]
    intent: ResearchIntentDecision
    sub_questions: tuple[str, ...]
    sources: tuple[RetrievedSourceRecord, ...]
    claims: tuple[ClaimEvidenceRecord, ...]
    answer_markdown: str
    overall_evidence_status: EvidenceStatus
    adapter_statuses: tuple[SourceRetrievalAdapterStatus, ...]
    unavailable_adapters: tuple[str, ...]
    partial_warnings: tuple[str, ...]
    citation_coverage_ratio: float
    from_cache: bool
    latency_ms: int
    created_at_ms: int
    updated_at_ms: int
    error_message: str = ""
    cost_note: str = "Zero external paid search APIs used; local/configured adapters only."

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "task_id": self.task_id,
            "owner_uid": self.owner_uid,
            "query": self.query,
            "sanitized_external_query": self.sanitized_external_query,
            "lifecycle_state": self.lifecycle_state.value,
            "stage_history": list(self.stage_history),
            "intent": self.intent.to_dict(),
            "sub_questions": list(self.sub_questions),
            "sources": [s.to_dict() for s in self.sources],
            "claims": [c.to_dict() for c in self.claims],
            "answer_markdown": self.answer_markdown,
            "overall_evidence_status": self.overall_evidence_status.value,
            "adapter_statuses": [a.to_dict() for a in self.adapter_statuses],
            "unavailable_adapters": list(self.unavailable_adapters),
            "partial_warnings": list(self.partial_warnings),
            "citation_coverage_ratio": round(self.citation_coverage_ratio, 3),
            "from_cache": self.from_cache,
            "latency_ms": self.latency_ms,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
            "error_message": self.error_message,
            "cost_note": self.cost_note,
        }
