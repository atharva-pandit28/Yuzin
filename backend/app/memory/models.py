from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Any


class MemoryType(str, Enum):
    SHORT_TERM = "SHORT_TERM"
    EPISODIC = "EPISODIC"
    SEMANTIC = "SEMANTIC"
    PROCEDURAL = "PROCEDURAL"
    PROJECT = "PROJECT"
    INTERACTION = "INTERACTION"

    @classmethod
    def parse(cls, raw: str | None) -> "MemoryType":
        norm = (raw or "").strip().upper()
        for member in cls:
            if member.value == norm or member.name == norm:
                return member
        if norm in {"FACT", "PREFERENCE", "IDENTITY", "INTEREST"}:
            return cls.SEMANTIC
        if norm in {"GOAL", "PROJECT"}:
            return cls.PROJECT
        if norm in {"MILESTONE", "EVENT", "EPISODE"}:
            return cls.EPISODIC
        if norm in {"WORKFLOW", "RULE", "CONVENTION", "FORMAT", "TOOL_PREF"}:
            return cls.PROCEDURAL
        if norm in {"STYLE", "TONE", "LANGUAGE", "COMMUNICATION_STYLE"}:
            return cls.INTERACTION
        return cls.SEMANTIC


class MemoryLifecycleState(str, Enum):
    CANDIDATE = "CANDIDATE"
    PENDING_APPROVAL = "PENDING_APPROVAL"
    ACTIVE = "ACTIVE"
    OUTDATED = "OUTDATED"
    SUPERSEDED = "SUPERSEDED"
    EXPIRED = "EXPIRED"
    DELETED = "DELETED"


class MemoryCertainty(str, Enum):
    EXPLICIT_STATED = "EXPLICIT_STATED"
    USER_APPROVED = "USER_APPROVED"
    REPEATED_OBSERVED = "REPEATED_OBSERVED"
    INFERRED = "INFERRED"


class MemorySensitivity(str, Enum):
    SAFE = "SAFE"
    PERSONAL_PRIVATE = "PERSONAL_PRIVATE"
    SENSITIVE_BLOCKED = "SENSITIVE_BLOCKED"
    CREDENTIAL_SECRET = "CREDENTIAL_SECRET"


class MemoryRetentionPolicy(str, Enum):
    TRANSIENT_7D = "TRANSIENT_7D"
    SHORT_30D = "SHORT_30D"
    STANDARD_180D = "STANDARD_180D"
    PERSISTENT = "PERSISTENT"

    def ttl_ms(self) -> int | None:
        day = 86_400_000
        if self == MemoryRetentionPolicy.TRANSIENT_7D:
            return 7 * day
        if self == MemoryRetentionPolicy.SHORT_30D:
            return 30 * day
        if self == MemoryRetentionPolicy.STANDARD_180D:
            return 180 * day
        return None


class MemoryRetrievalMode(str, Enum):
    KEYWORD_ONLY = "KEYWORD_ONLY"
    HYBRID = "HYBRID"
    SEMANTIC_ONLY = "SEMANTIC_ONLY"
    DISABLED = "DISABLED"
    UNAVAILABLE = "UNAVAILABLE"


class MemoryEngineState(str, Enum):
    EMPTY = "EMPTY"
    DISABLED = "DISABLED"
    CANDIDATES_AVAILABLE = "CANDIDATES_AVAILABLE"
    PENDING_APPROVAL = "PENDING_APPROVAL"
    ACTIVE = "ACTIVE"
    RETRIEVING = "RETRIEVING"
    UNAVAILABLE = "UNAVAILABLE"
    FAILED = "FAILED"


@dataclass(frozen=True)
class MemoryQuotaLimits:
    max_active_memories: int = 500
    max_pending_candidates: int = 100
    max_content_chars: int = 400
    max_retrieved_per_turn: int = 6
    max_context_chars: int = 2400

    def to_dict(self) -> dict[str, Any]:
        return {
            "max_active_memories": self.max_active_memories,
            "max_pending_candidates": self.max_pending_candidates,
            "max_content_chars": self.max_content_chars,
            "max_retrieved_per_turn": self.max_retrieved_per_turn,
            "max_context_chars": self.max_context_chars,
        }


@dataclass(frozen=True)
class MemorySettings:
    owner_uid: str
    memory_enabled: bool = True
    auto_suggest_enabled: bool = True
    auto_save_explicit: bool = False
    default_retention_policy: MemoryRetentionPolicy = MemoryRetentionPolicy.STANDARD_180D
    allow_procedural_memories: bool = True
    allow_sensitive_personal_with_consent: bool = False
    updated_at_ms: int = 0

    def to_dict(self) -> dict[str, Any]:
        return {
            "owner_uid": self.owner_uid,
            "memory_enabled": self.memory_enabled,
            "auto_suggest_enabled": self.auto_suggest_enabled,
            "auto_save_explicit": self.auto_save_explicit,
            "default_retention_policy": self.default_retention_policy.value,
            "allow_procedural_memories": self.allow_procedural_memories,
            "allow_sensitive_personal_with_consent": self.allow_sensitive_personal_with_consent,
            "updated_at_ms": self.updated_at_ms,
            "used_for_model_training": False,
        }

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> "MemorySettings":
        raw_ret = str(data.get("default_retention_policy") or MemoryRetentionPolicy.STANDARD_180D.value)
        try:
            retention = MemoryRetentionPolicy(raw_ret)
        except ValueError:
            retention = MemoryRetentionPolicy.STANDARD_180D
        return cls(
            owner_uid=str(data.get("owner_uid") or ""),
            memory_enabled=bool(data.get("memory_enabled", True)),
            auto_suggest_enabled=bool(data.get("auto_suggest_enabled", True)),
            auto_save_explicit=bool(data.get("auto_save_explicit", False)),
            default_retention_policy=retention,
            allow_procedural_memories=bool(data.get("allow_procedural_memories", True)),
            allow_sensitive_personal_with_consent=bool(
                data.get("allow_sensitive_personal_with_consent", False)
            ),
            updated_at_ms=int(data.get("updated_at_ms") or 0),
        )


@dataclass(frozen=True)
class MemoryVersionEntry:
    version: int
    content: str
    lifecycle_state: str
    updated_at_ms: int
    reason: str

    def to_dict(self) -> dict[str, Any]:
        return {
            "version": self.version,
            "content": self.content,
            "lifecycle_state": self.lifecycle_state,
            "updated_at_ms": self.updated_at_ms,
            "reason": self.reason,
        }

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> "MemoryVersionEntry":
        return cls(
            version=int(data.get("version") or 1),
            content=str(data.get("content") or ""),
            lifecycle_state=str(data.get("lifecycle_state") or MemoryLifecycleState.ACTIVE.value),
            updated_at_ms=int(data.get("updated_at_ms") or 0),
            reason=str(data.get("reason") or ""),
        )


@dataclass(frozen=True)
class MemoryCandidate:
    candidate_id: str
    owner_uid: str
    content: str
    normalized_key: str
    category: str
    memory_type: MemoryType
    certainty: MemoryCertainty
    sensitivity: MemorySensitivity
    retention_policy: MemoryRetentionPolicy
    importance_score: float
    confidence_score: float
    source_conversation_id: str = ""
    source_excerpt: str = ""
    topic_key: str = ""
    is_explicit_correction: bool = False
    requires_approval: bool = True
    state: MemoryLifecycleState = MemoryLifecycleState.PENDING_APPROVAL
    expires_at_ms: int | None = None
    created_at_ms: int = 0
    rationale: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "candidate_id": self.candidate_id,
            "owner_uid": self.owner_uid,
            "content": self.content,
            "normalized_key": self.normalized_key,
            "category": self.category,
            "memory_type": self.memory_type.value,
            "certainty": self.certainty.value,
            "sensitivity": self.sensitivity.value,
            "retention_policy": self.retention_policy.value,
            "importance_score": round(self.importance_score, 4),
            "confidence_score": round(self.confidence_score, 4),
            "source_conversation_id": self.source_conversation_id,
            "source_excerpt": self.source_excerpt,
            "topic_key": self.topic_key,
            "is_explicit_correction": self.is_explicit_correction,
            "requires_approval": self.requires_approval,
            "state": self.state.value,
            "expires_at_ms": self.expires_at_ms,
            "created_at_ms": self.created_at_ms,
            "rationale": self.rationale,
        }

    @classmethod
    def from_dict(cls, d: dict[str, Any]) -> "MemoryCandidate":
        return cls(
            candidate_id=str(d["candidate_id"]),
            owner_uid=str(d["owner_uid"]),
            content=str(d["content"]),
            normalized_key=str(d.get("normalized_key") or ""),
            category=str(d.get("category") or "Fact"),
            memory_type=MemoryType.parse(str(d.get("memory_type") or "SEMANTIC")),
            certainty=MemoryCertainty(str(d.get("certainty") or MemoryCertainty.INFERRED.value)),
            sensitivity=MemorySensitivity(str(d.get("sensitivity") or MemorySensitivity.SAFE.value)),
            retention_policy=MemoryRetentionPolicy(
                str(d.get("retention_policy") or MemoryRetentionPolicy.STANDARD_180D.value)
            ),
            importance_score=float(d.get("importance_score") or 0.5),
            confidence_score=float(d.get("confidence_score") or 0.5),
            source_conversation_id=str(d.get("source_conversation_id") or ""),
            source_excerpt=str(d.get("source_excerpt") or ""),
            topic_key=str(d.get("topic_key") or ""),
            is_explicit_correction=bool(d.get("is_explicit_correction", False)),
            requires_approval=bool(d.get("requires_approval", True)),
            state=MemoryLifecycleState(str(d.get("state") or MemoryLifecycleState.PENDING_APPROVAL.value)),
            expires_at_ms=int(d["expires_at_ms"]) if d.get("expires_at_ms") is not None else None,
            created_at_ms=int(d.get("created_at_ms") or 0),
            rationale=str(d.get("rationale") or ""),
        )


@dataclass(frozen=True)
class MemoryRecord:
    memory_id: str
    owner_uid: str
    content: str
    normalized_key: str
    category: str
    memory_type: MemoryType
    certainty: MemoryCertainty
    lifecycle_state: MemoryLifecycleState
    sensitivity: MemorySensitivity
    retention_policy: MemoryRetentionPolicy
    importance_score: float
    confidence_score: float
    keywords: tuple[str, ...] = ()
    topic_key: str = ""
    source_conversation_id: str = ""
    source_excerpt: str = ""
    pinned: bool = False
    user_approved: bool = False
    version: int = 1
    superseded_by_id: str | None = None
    supersedes_id: str | None = None
    version_history: tuple[MemoryVersionEntry, ...] = ()
    access_count: int = 0
    observation_count: int = 1
    created_at_ms: int = 0
    updated_at_ms: int = 0
    last_accessed_at_ms: int = 0
    expires_at_ms: int | None = None
    deleted_at_ms: int | None = None
    embedding: tuple[float, ...] | None = None
    embedding_model: str | None = None
    has_injection_signal: bool = False

    def is_retrievable(self, now_ms: int) -> bool:
        if self.lifecycle_state != MemoryLifecycleState.ACTIVE:
            return False
        if self.deleted_at_ms is not None:
            return False
        if self.expires_at_ms is not None and now_ms >= self.expires_at_ms:
            return False
        return True

    def to_dict(self) -> dict[str, Any]:
        return {
            "memory_id": self.memory_id,
            "owner_uid": self.owner_uid,
            "content": self.content,
            "normalized_key": self.normalized_key,
            "category": self.category,
            "memory_type": self.memory_type.value,
            "certainty": self.certainty.value,
            "lifecycle_state": self.lifecycle_state.value,
            "sensitivity": self.sensitivity.value,
            "retention_policy": self.retention_policy.value,
            "importance_score": round(self.importance_score, 4),
            "confidence_score": round(self.confidence_score, 4),
            "keywords": list(self.keywords),
            "topic_key": self.topic_key,
            "source_conversation_id": self.source_conversation_id,
            "source_excerpt": self.source_excerpt,
            "pinned": self.pinned,
            "user_approved": self.user_approved,
            "version": self.version,
            "superseded_by_id": self.superseded_by_id,
            "supersedes_id": self.supersedes_id,
            "version_history": [v.to_dict() for v in self.version_history],
            "access_count": self.access_count,
            "observation_count": self.observation_count,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
            "last_accessed_at_ms": self.last_accessed_at_ms,
            "expires_at_ms": self.expires_at_ms,
            "deleted_at_ms": self.deleted_at_ms,
            "embedding": list(self.embedding) if self.embedding is not None else None,
            "embedding_model": self.embedding_model,
            "has_injection_signal": self.has_injection_signal,
            "used_for_model_training": False,
        }

    @classmethod
    def from_dict(cls, d: dict[str, Any]) -> "MemoryRecord":
        raw_emb = d.get("embedding")
        emb = tuple(float(v) for v in raw_emb) if isinstance(raw_emb, list) else None
        raw_hist = d.get("version_history") or ()
        return cls(
            memory_id=str(d["memory_id"]),
            owner_uid=str(d["owner_uid"]),
            content=str(d["content"]),
            normalized_key=str(d.get("normalized_key") or ""),
            category=str(d.get("category") or "Fact"),
            memory_type=MemoryType.parse(str(d.get("memory_type") or "SEMANTIC")),
            certainty=MemoryCertainty(str(d.get("certainty") or MemoryCertainty.EXPLICIT_STATED.value)),
            lifecycle_state=MemoryLifecycleState(
                str(d.get("lifecycle_state") or MemoryLifecycleState.ACTIVE.value)
            ),
            sensitivity=MemorySensitivity(str(d.get("sensitivity") or MemorySensitivity.SAFE.value)),
            retention_policy=MemoryRetentionPolicy(
                str(d.get("retention_policy") or MemoryRetentionPolicy.STANDARD_180D.value)
            ),
            importance_score=float(d.get("importance_score") or 0.5),
            confidence_score=float(d.get("confidence_score") or 0.5),
            keywords=tuple(str(k) for k in (d.get("keywords") or ())),
            topic_key=str(d.get("topic_key") or ""),
            source_conversation_id=str(d.get("source_conversation_id") or ""),
            source_excerpt=str(d.get("source_excerpt") or ""),
            pinned=bool(d.get("pinned", False)),
            user_approved=bool(d.get("user_approved", False)),
            version=int(d.get("version") or 1),
            superseded_by_id=d.get("superseded_by_id"),
            supersedes_id=d.get("supersedes_id"),
            version_history=tuple(MemoryVersionEntry.from_dict(x) for x in raw_hist),
            access_count=int(d.get("access_count") or 0),
            observation_count=int(d.get("observation_count") or 1),
            created_at_ms=int(d.get("created_at_ms") or 0),
            updated_at_ms=int(d.get("updated_at_ms") or 0),
            last_accessed_at_ms=int(d.get("last_accessed_at_ms") or 0),
            expires_at_ms=int(d["expires_at_ms"]) if d.get("expires_at_ms") is not None else None,
            deleted_at_ms=int(d["deleted_at_ms"]) if d.get("deleted_at_ms") is not None else None,
            embedding=emb,
            embedding_model=d.get("embedding_model"),
            has_injection_signal=bool(d.get("has_injection_signal", False)),
        )


@dataclass(frozen=True)
class MemoryConflict:
    conflict_id: str
    owner_uid: str
    existing_memory_id: str
    conflicting_candidate_id: str | None
    existing_content: str
    new_content: str
    topic_key: str
    status: str = "OPEN"  # OPEN | RESOLVED_KEEP_EXISTING | RESOLVED_USE_NEW | DISMISSED
    created_at_ms: int = 0
    resolved_at_ms: int | None = None

    def to_dict(self) -> dict[str, Any]:
        return {
            "conflict_id": self.conflict_id,
            "owner_uid": self.owner_uid,
            "existing_memory_id": self.existing_memory_id,
            "conflicting_candidate_id": self.conflicting_candidate_id,
            "existing_content": self.existing_content,
            "new_content": self.new_content,
            "topic_key": self.topic_key,
            "status": self.status,
            "created_at_ms": self.created_at_ms,
            "resolved_at_ms": self.resolved_at_ms,
        }

    @classmethod
    def from_dict(cls, d: dict[str, Any]) -> "MemoryConflict":
        return cls(
            conflict_id=str(d["conflict_id"]),
            owner_uid=str(d["owner_uid"]),
            existing_memory_id=str(d["existing_memory_id"]),
            conflicting_candidate_id=d.get("conflicting_candidate_id"),
            existing_content=str(d.get("existing_content") or ""),
            new_content=str(d.get("new_content") or ""),
            topic_key=str(d.get("topic_key") or ""),
            status=str(d.get("status") or "OPEN"),
            created_at_ms=int(d.get("created_at_ms") or 0),
            resolved_at_ms=int(d["resolved_at_ms"]) if d.get("resolved_at_ms") is not None else None,
        )


@dataclass(frozen=True)
class MemoryAuditEvent:
    event_id: str
    owner_uid: str
    action: str
    memory_id: str | None = None
    candidate_id: str | None = None
    detail: str = ""
    created_at_ms: int = 0

    def to_dict(self) -> dict[str, Any]:
        return {
            "event_id": self.event_id,
            "owner_uid": self.owner_uid,
            "action": self.action,
            "memory_id": self.memory_id,
            "candidate_id": self.candidate_id,
            "detail": self.detail,
            "created_at_ms": self.created_at_ms,
        }

    @classmethod
    def from_dict(cls, d: dict[str, Any]) -> "MemoryAuditEvent":
        return cls(
            event_id=str(d["event_id"]),
            owner_uid=str(d["owner_uid"]),
            action=str(d.get("action") or ""),
            memory_id=d.get("memory_id"),
            candidate_id=d.get("candidate_id"),
            detail=str(d.get("detail") or ""),
            created_at_ms=int(d.get("created_at_ms") or 0),
        )


@dataclass(frozen=True)
class MemoryRetrievalHit:
    memory: MemoryRecord
    relevance_score: float
    keyword_score: float
    semantic_score: float
    importance_component: float
    recency_component: float
    matched_terms: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "memory_id": self.memory.memory_id,
            "memory_type": self.memory.memory_type.value,
            "certainty": self.memory.certainty.value,
            "lifecycle_state": self.memory.lifecycle_state.value,
            "category": self.memory.category,
            "content": self.memory.content,
            "relevance_score": round(self.relevance_score, 4),
            "keyword_score": round(self.keyword_score, 4),
            "semantic_score": round(self.semantic_score, 4),
            "importance_component": round(self.importance_component, 4),
            "recency_component": round(self.recency_component, 4),
            "matched_terms": list(self.matched_terms),
            "pinned": self.memory.pinned,
        }


@dataclass(frozen=True)
class MemoryRetrievalResult:
    owner_uid: str
    query: str
    retrieval_mode: MemoryRetrievalMode
    engine_state: MemoryEngineState
    hits: tuple[MemoryRetrievalHit, ...]
    filtered_expired_count: int = 0
    filtered_superseded_count: int = 0
    filtered_sensitive_count: int = 0
    total_active_memories: int = 0
    latency_ms: int = 0
    reason: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "owner_uid": self.owner_uid,
            "query": self.query,
            "retrieval_mode": self.retrieval_mode.value,
            "engine_state": self.engine_state.value,
            "hit_count": len(self.hits),
            "hits": [h.to_dict() for h in self.hits],
            "filtered_expired_count": self.filtered_expired_count,
            "filtered_superseded_count": self.filtered_superseded_count,
            "filtered_sensitive_count": self.filtered_sensitive_count,
            "total_active_memories": self.total_active_memories,
            "latency_ms": self.latency_ms,
            "reason": self.reason,
        }


@dataclass(frozen=True)
class MemoryContextBundle:
    context_text: str
    included_memory_ids: tuple[str, ...]
    included_count: int
    total_chars: int
    retrieval_mode: MemoryRetrievalMode
    injection_flagged_count: int = 0
    procedural_count: int = 0
    uncertain_count: int = 0

    def to_dict(self) -> dict[str, Any]:
        return {
            "context_text": self.context_text,
            "included_memory_ids": list(self.included_memory_ids),
            "included_count": self.included_count,
            "total_chars": self.total_chars,
            "retrieval_mode": self.retrieval_mode.value,
            "injection_flagged_count": self.injection_flagged_count,
            "procedural_count": self.procedural_count,
            "uncertain_count": self.uncertain_count,
        }


@dataclass(frozen=True)
class MemoryExtractionOutcome:
    status: str  # SAVED | PENDING_APPROVAL | UPDATED | CONFLICT | DUPLICATE | REJECTED_SENSITIVE | DISABLED | IGNORED
    reason: str
    created_records: tuple[MemoryRecord, ...] = ()
    created_candidates: tuple[MemoryCandidate, ...] = ()
    updated_records: tuple[MemoryRecord, ...] = ()
    superseded_records: tuple[MemoryRecord, ...] = ()
    conflicts: tuple[MemoryConflict, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "status": self.status,
            "reason": self.reason,
            "created_records": [r.to_dict() for r in self.created_records],
            "created_candidates": [c.to_dict() for c in self.created_candidates],
            "updated_records": [r.to_dict() for r in self.updated_records],
            "superseded_records": [r.to_dict() for r in self.superseded_records],
            "conflicts": [c.to_dict() for c in self.conflicts],
        }
