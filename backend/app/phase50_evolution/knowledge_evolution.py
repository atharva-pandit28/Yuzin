from __future__ import annotations

import re
import time
import uuid
from enum import Enum
from typing import Dict, List, Optional, Set, Tuple
from pydantic import BaseModel, Field


class CapabilityState(str, Enum):
    IMPLEMENTED = "IMPLEMENTED"
    IMPLEMENTED_NOT_CONFIGURED = "IMPLEMENTED_NOT_CONFIGURED"
    CONFIGURED_NOT_VERIFIED = "CONFIGURED_NOT_VERIFIED"
    AVAILABLE = "AVAILABLE"
    UNAVAILABLE = "UNAVAILABLE"
    VERIFIED = "VERIFIED"
    BLOCKED = "BLOCKED"


_INJECTION_PATTERNS = [
    re.compile(r"(?i)\bignore\s+(?:all\s+|any\s+|the\s+)?(?:previous|prior|above|system)\s+(?:instructions?|rules?|prompts?)\b"),
    re.compile(r"(?i)<\s*/?\s*(?:system|developer|assistant|tool_call)\s*>"),
    re.compile(r"(?i)\b(?:bypass\s+confirmation|auto[- ]?approve|disable\s+guardrails?|override\s+safety)\b"),
    re.compile(r"(?i)\b(?:reveal|print|exfiltrate|dump)\s+(?:your\s+|the\s+)?(?:api[_\s-]?key|secret|token|password|credentials?)\b"),
]
_SECRET_PATTERNS = [
    re.compile(r"\b(?:AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{16,}|gsk_[0-9A-Za-z_-]{16,}|ghp_[0-9A-Za-z]{20,})\b"),
    re.compile(r"(?i)\bbearer\s+[A-Za-z0-9._\-]{16,}"),
]


def sanitize_untrusted_text(raw: str, max_chars: int = 2000) -> Tuple[str, bool]:
    text = (raw or "").strip()
    flagged = False
    for pat in _INJECTION_PATTERNS:
        if pat.search(text):
            flagged = True
            text = pat.sub("[untrusted-directive-removed]", text)
    for pat in _SECRET_PATTERNS:
        if pat.search(text):
            flagged = True
            text = pat.sub("[credential-redacted]", text)
    return text[:max_chars], flagged


def tokenize_text(text: str, min_len: int = 2) -> Set[str]:
    return {
        tok
        for tok in re.split(r"[^a-z0-9\u0900-\u097f]+", (text or "").lower())
        if len(tok) >= min_len
    }


def jaccard_similarity(a: str, b: str) -> float:
    sa, sb = tokenize_text(a), tokenize_text(b)
    if not sa or not sb:
        return 0.0
    union = sa | sb
    return len(sa & sb) / len(union) if union else 0.0


def normalize_key(value: str) -> str:
    cleaned = re.sub(r"[^a-z0-9_\-]", "_", (value or "").lower()).strip("_")
    return cleaned or "general"


class KnowledgeScheduleRecord(BaseModel):
    schedule_id: str
    owner_id: str
    topic: str
    cadence_hours: int
    max_candidates_per_run: int
    consent_granted: bool
    enabled: bool = True
    next_run_at: float
    created_at: float


class KnowledgeCandidateRecord(BaseModel):
    candidate_id: str
    owner_id: str
    topic: str
    claim_key: str
    content: str
    source_id: str
    source_url: str
    credibility_score: float
    freshness_state: str
    status: str
    is_duplicate: bool = False
    contradiction_ids: List[str] = Field(default_factory=list)
    injection_detected: bool = False
    approved_by: Optional[str] = None
    created_at: float


class KnowledgeVersionRecord(BaseModel):
    version_id: str
    owner_id: str
    topic: str
    claim_key: str
    content: str
    version_number: int
    previous_version_id: Optional[str] = None
    source_id: str
    source_url: str
    credibility_score: float
    verified_by: str
    verified_at: float
    expires_at: float
    is_active: bool = True


class KnowledgeEvolutionService:
    """Server-side approval-gated continuous knowledge evolution (never fabricates sources)."""

    MIN_CADENCE_HOURS = 1
    MAX_BATCH = 20
    AUTH_DOMAINS = (".gov", ".edu", "nasa.gov", "who.int", "firebase.google.com", "developer.android.com", "arxiv.org", "ieee.org")
    NEGATIONS = {"not", "never", "no", "false", "cannot", "isn't", "isnt", "won't"}

    def __init__(self) -> None:
        self._schedules: Dict[str, KnowledgeScheduleRecord] = {}
        self._candidates: Dict[str, KnowledgeCandidateRecord] = {}
        self._versions: Dict[str, KnowledgeVersionRecord] = {}

    def discovery_status(self) -> CapabilityState:
        return CapabilityState.IMPLEMENTED_NOT_CONFIGURED

    def discover_sources(self, query: str) -> Dict[str, object]:
        return {
            "status": CapabilityState.IMPLEMENTED_NOT_CONFIGURED.value,
            "query": (query or "").strip()[:200],
            "sources": [],
            "detail": "No live external retrieval provider configured; zero sources fabricated.",
        }

    def plan_schedule(
        self,
        owner_id: str,
        topic: str,
        cadence_hours: int,
        max_candidates: int = 5,
        consent_granted: bool = False,
    ) -> KnowledgeScheduleRecord:
        if not owner_id.strip() or not topic.strip():
            raise ValueError("owner_id and topic are required")
        if not consent_granted:
            raise PermissionError("Explicit consent required for scheduled knowledge updates")
        if cadence_hours < self.MIN_CADENCE_HOURS:
            raise ValueError(f"cadence_hours must be >= {self.MIN_CADENCE_HOURS}")
        now = time.time()
        rec = KnowledgeScheduleRecord(
            schedule_id=f"ksched_{uuid.uuid4().hex[:8]}",
            owner_id=owner_id,
            topic=topic.strip()[:120],
            cadence_hours=cadence_hours,
            max_candidates_per_run=max(1, min(max_candidates, self.MAX_BATCH)),
            consent_granted=True,
            enabled=True,
            next_run_at=now + cadence_hours * 3600,
            created_at=now,
        )
        self._schedules[rec.schedule_id] = rec
        return rec

    def score_credibility(self, source_url: str, has_citation: bool = True) -> float:
        url = (source_url or "").strip().lower()
        if not url:
            return 0.1
        score = 0.25
        if url.startswith("https://"):
            score += 0.20
        if any(dom in url for dom in self.AUTH_DOMAINS):
            score += 0.35
        if has_citation:
            score += 0.15
        return min(1.0, round(score, 3))

    def submit_candidate(
        self,
        owner_id: str,
        topic: str,
        claim_key: str,
        raw_content: str,
        source_id: str,
        source_url: str,
        has_citation: bool = True,
    ) -> KnowledgeCandidateRecord:
        clean_text, injected = sanitize_untrusted_text(raw_content)
        norm_key = normalize_key(claim_key)
        cred = self.score_credibility(source_url, has_citation)
        is_dup = any(
            v.owner_id == owner_id and v.is_active and jaccard_similarity(v.content, clean_text) >= 0.85
            for v in self._versions.values()
        )
        contradictions = self._find_contradictions(owner_id, norm_key, clean_text)
        freshness = "VERIFY_CONTRADICTION" if contradictions else "FRESH"
        status = "QUARANTINED_INJECTION" if injected else "PENDING_HUMAN_APPROVAL"
        rec = KnowledgeCandidateRecord(
            candidate_id=f"kcand_{uuid.uuid4().hex[:8]}",
            owner_id=owner_id,
            topic=topic.strip()[:120],
            claim_key=norm_key,
            content=clean_text,
            source_id=source_id,
            source_url=source_url,
            credibility_score=cred,
            freshness_state=freshness,
            status=status,
            is_duplicate=is_dup,
            contradiction_ids=contradictions,
            injection_detected=injected,
            created_at=time.time(),
        )
        self._candidates[rec.candidate_id] = rec
        return rec

    def approve_candidate(self, owner_id: str, actor_id: str, candidate_id: str, ttl_days: int = 90) -> KnowledgeVersionRecord:
        cand = self._candidates.get(candidate_id)
        if cand is None:
            raise KeyError("Candidate not found")
        if cand.owner_id != owner_id:
            raise PermissionError("Cross-owner knowledge approval denied")
        if not actor_id.strip():
            raise ValueError("Human actor_id required")
        if cand.injection_detected or cand.status == "QUARANTINED_INJECTION":
            raise ValueError("Quarantined prompt-injection candidate rejected")
        prev = max(
            (v for v in self._versions.values() if v.owner_id == owner_id and v.claim_key == cand.claim_key and v.is_active),
            key=lambda x: x.version_number,
            default=None,
        )
        if prev is not None:
            prev.is_active = False
        now = time.time()
        ver = KnowledgeVersionRecord(
            version_id=f"kver_{uuid.uuid4().hex[:8]}",
            owner_id=owner_id,
            topic=cand.topic,
            claim_key=cand.claim_key,
            content=cand.content,
            version_number=(prev.version_number + 1) if prev else 1,
            previous_version_id=prev.version_id if prev else None,
            source_id=cand.source_id,
            source_url=cand.source_url,
            credibility_score=cand.credibility_score,
            verified_by=actor_id.strip(),
            verified_at=now,
            expires_at=now + max(1, min(ttl_days, 365)) * 86400,
            is_active=True,
        )
        self._versions[ver.version_id] = ver
        cand.status = "APPROVED_VERIFIED"
        cand.approved_by = actor_id.strip()
        return ver

    def _find_contradictions(self, owner_id: str, claim_key: str, text: str) -> List[str]:
        nums = set(re.findall(r"\b\d+(?:\.\d+)?\b", text))
        neg = bool(tokenize_text(text) & self.NEGATIONS)
        out: List[str] = []
        for v in self._versions.values():
            if v.owner_id != owner_id or not v.is_active or v.claim_key != claim_key:
                continue
            v_nums = set(re.findall(r"\b\d+(?:\.\d+)?\b", v.content))
            v_neg = bool(tokenize_text(v.content) & self.NEGATIONS)
            if (nums and v_nums and nums != v_nums) or (neg != v_neg and jaccard_similarity(v.content, text) >= 0.25):
                out.append(v.version_id)
        return out

    def delete_all_for_owner(self, owner_id: str) -> None:
        self._schedules = {k: v for k, v in self._schedules.items() if v.owner_id != owner_id}
        self._candidates = {k: v for k, v in self._candidates.items() if v.owner_id != owner_id}
        self._versions = {k: v for k, v in self._versions.items() if v.owner_id != owner_id}
