"""Pure-stdlib models for Phase 43 Unified Knowledge & Research Intelligence."""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Dict, List, Optional


class KnowledgeCapabilityState(str, Enum):
    NOT_CONFIGURED = "NOT_CONFIGURED"
    CONFIGURED = "CONFIGURED"
    AVAILABLE = "AVAILABLE"
    TEMPORARILY_UNAVAILABLE = "TEMPORARILY_UNAVAILABLE"
    FAILED = "FAILED"


class RetrievalModeLabel(str, Enum):
    KEYWORD_ONLY = "KEYWORD_ONLY"
    SEMANTIC = "SEMANTIC"
    HYBRID = "HYBRID"


@dataclass(frozen=True)
class KnowledgeNode:
    node_id: str
    node_type: str
    label: str
    owner_id: str
    provenance: str
    source_ref_id: Optional[str] = None
    metadata: Dict[str, str] = field(default_factory=dict)


@dataclass(frozen=True)
class KnowledgeEdge:
    edge_id: str
    from_node_id: str
    to_node_id: str
    edge_type: str
    weight: float
    provenance: str
    explanation: str


@dataclass
class KnowledgeGraphSnapshot:
    owner_id: str
    nodes: List[KnowledgeNode] = field(default_factory=list)
    edges: List[KnowledgeEdge] = field(default_factory=list)
    contradiction_edges: int = 0
    knowledge_gap_topics: List[str] = field(default_factory=list)


@dataclass
class QualityReport:
    doc_id: str
    title: str
    overall_score: float
    source_reliability: float
    completeness_score: float
    age_years: Optional[int]
    needs_revalidation: bool
    revalidation_reason: Optional[str]
    is_duplicate: bool
    citation_integrity_ok: bool
    missing_metadata: List[str] = field(default_factory=list)


@dataclass
class CorpusQualityReport:
    owner_id: str
    evaluated_count: int
    average_quality: float
    duplicate_count: int
    missing_metadata_count: int
    stale_revalidation_count: int
    contradiction_count: int
    failed_ingestion_count: int
    document_reports: List[QualityReport] = field(default_factory=list)


@dataclass
class BenchmarkCaseResult:
    case_id: str
    category: str
    passed: bool
    detail: str
    score: float


@dataclass
class BenchmarkReport:
    split: str
    retrieval_mode: RetrievalModeLabel
    embedding_capability: KnowledgeCapabilityState
    total_cases: int
    passed_cases: int
    keyword_recall: float
    citation_integrity_rate: float
    contradiction_detection_rate: float
    injection_block_rate: float
    semantic_metric_available: bool
    honest_disclosure: str
    case_results: List[BenchmarkCaseResult] = field(default_factory=list)
