from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass

from app.memory.extractor import normalize_memory_text
from app.memory.models import (
    MemoryCandidate,
    MemoryConflict,
    MemoryLifecycleState,
    MemoryRecord,
    MemoryType,
)


def _token_set(text: str) -> set[str]:
    stop = {"i", "am", "im", "the", "a", "an", "to", "in", "my", "is", "are", "for", "and", "user"}
    return {
        t
        for t in re.findall(r"[a-z0-9]+", (text or "").lower())
        if (len(t) >= 2 or t.isdigit()) and t not in stop
    }


def jaccard_similarity(a: str, b: str) -> float:
    ta = _token_set(a)
    tb = _token_set(b)
    if not ta or not tb:
        return 0.0
    inter = len(ta & tb)
    union = len(ta | tb)
    return inter / union if union else 0.0


@dataclass(frozen=True)
class DeduplicationMatch:
    matched_record: MemoryRecord
    similarity: float
    is_exact: bool


class MemoryDeduplicationService:
    """Detects exact and near-duplicate memories cleanly to avoid noisy repetition."""

    def find_duplicate(
        self,
        *,
        normalized_key: str,
        content: str,
        memory_type: MemoryType,
        existing_records: list[MemoryRecord],
    ) -> DeduplicationMatch | None:
        active = [r for r in existing_records if r.lifecycle_state == MemoryLifecycleState.ACTIVE]
        for rec in active:
            if rec.normalized_key == normalized_key and normalized_key:
                return DeduplicationMatch(matched_record=rec, similarity=1.0, is_exact=True)
            if rec.memory_type == memory_type:
                sim = jaccard_similarity(rec.content, content)
                if sim >= 0.84:
                    return DeduplicationMatch(matched_record=rec, similarity=sim, is_exact=False)
        return None


@dataclass(frozen=True)
class ConflictDecision:
    kind: str  # "NONE" | "SUPERSEDE" | "AMBIGUOUS_CONFLICT"
    existing_record: MemoryRecord | None = None
    reason: str = ""


class MemoryConflictResolver:
    """
    Detects factual contradictions and manages either:
    - Explicit user correction -> supersede old memory while retaining version history
    - Ambiguous / conflicting observation -> record open conflict without silently overwriting
    """

    _CORRECTION_MARKERS = (
        "actually", "correction", "instead", "switched to", "moved to",
        "now i", "no longer", "changed to", "updated:",
    )

    def detect_conflict(
        self,
        *,
        candidate: MemoryCandidate,
        existing_records: list[MemoryRecord],
    ) -> ConflictDecision:
        active = [r for r in existing_records if r.lifecycle_state == MemoryLifecycleState.ACTIVE]
        cand_lower = candidate.content.lower()

        for rec in active:
            if rec.normalized_key == candidate.normalized_key:
                continue
            same_topic = bool(candidate.topic_key and rec.topic_key == candidate.topic_key)
            semantic_clash = self._is_value_contradiction(rec.content.lower(), cand_lower)
            if not (same_topic or semantic_clash):
                continue

            # Identical meaning -> let dedup handle
            if jaccard_similarity(rec.content, candidate.content) >= 0.85:
                continue

            is_explicit_correction = candidate.is_explicit_correction or any(
                m in cand_lower for m in self._CORRECTION_MARKERS
            )
            if is_explicit_correction:
                return ConflictDecision(
                    kind="SUPERSEDE",
                    existing_record=rec,
                    reason=f"Explicit user correction supersedes prior memory ({rec.memory_id}).",
                )
            return ConflictDecision(
                kind="AMBIGUOUS_CONFLICT",
                existing_record=rec,
                reason=f"Potential conflict on topic '{candidate.topic_key or rec.category}' requires confirmation.",
            )

        return ConflictDecision(kind="NONE")

    def build_conflict_record(
        self,
        *,
        owner_uid: str,
        existing_record: MemoryRecord,
        new_content: str,
        candidate_id: str | None,
        now_ms: int,
    ) -> MemoryConflict:
        cid = f"conf_{hashlib.sha256(f'{owner_uid}:{existing_record.memory_id}:{new_content}:{now_ms}'.encode()).hexdigest()[:14]}"
        return MemoryConflict(
            conflict_id=cid,
            owner_uid=owner_uid,
            existing_memory_id=existing_record.memory_id,
            conflicting_candidate_id=candidate_id,
            existing_content=existing_record.content,
            new_content=new_content,
            topic_key=existing_record.topic_key or existing_record.category,
            status="OPEN",
            created_at_ms=now_ms,
        )

    @staticmethod
    def _is_value_contradiction(old_lower: str, new_lower: str) -> bool:
        langs = ("hinglish", "hindi", "english", "spanish", "french")
        old_l = next((x for x in langs if x in old_lower), None)
        new_l = next((x for x in langs if x in new_lower), None)
        if old_l and new_l and old_l != new_l:
            return True

        old_short = any(w in old_lower for w in ("short", "concise", "brief"))
        new_short = any(w in new_lower for w in ("short", "concise", "brief"))
        old_det = "detail" in old_lower or "in-depth" in old_lower
        new_det = "detail" in new_lower or "in-depth" in new_lower
        if (old_short and new_det) or (old_det and new_short):
            return True

        diets = ("vegetarian", "vegan", "pescatarian", "eat meat", "carnivore")
        old_d = next((d for d in diets if d in old_lower), None)
        new_d = next((d for d in diets if d in new_lower), None)
        if old_d and new_d and old_d != new_d:
            return True

        loc_cues = ("live in", "moved to", "based in")
        if any(c in old_lower for c in loc_cues) and any(c in new_lower for c in loc_cues):
            return True

        stacks = ("flutter", "kotlin", "compose", "react", "vue", "swift", "python", "java")
        old_s = next((s for s in stacks if s in old_lower), None)
        new_s = next((s for s in stacks if s in new_lower), None)
        if old_s and new_s and old_s != new_s and (
            "use" in new_lower or "switch" in new_lower or "develop" in new_lower or "build" in new_lower
        ):
            return True

        return False
