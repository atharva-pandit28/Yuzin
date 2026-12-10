from __future__ import annotations

import math

from app.memory.models import MemoryCertainty, MemoryRecord, MemoryType


class MemoryImportanceScorer:
    """
    Explainable deterministic scoring for memory importance and conservative recency decay.
    Pinned, user-approved, procedural rules, and explicit semantic preferences remain durable.
    """

    _TYPE_WEIGHTS: dict[MemoryType, float] = {
        MemoryType.PROCEDURAL: 0.90,
        MemoryType.PROJECT: 0.85,
        MemoryType.INTERACTION: 0.85,
        MemoryType.SEMANTIC: 0.78,
        MemoryType.EPISODIC: 0.65,
        MemoryType.SHORT_TERM: 0.40,
    }

    _CERTAINTY_WEIGHTS: dict[MemoryCertainty, float] = {
        MemoryCertainty.USER_APPROVED: 1.00,
        MemoryCertainty.EXPLICIT_STATED: 0.92,
        MemoryCertainty.REPEATED_OBSERVED: 0.76,
        MemoryCertainty.INFERRED: 0.50,
    }

    def score_initial(
        self,
        *,
        memory_type: MemoryType,
        certainty: MemoryCertainty,
        pinned: bool = False,
        user_approved: bool = False,
        observation_count: int = 1,
    ) -> float:
        type_w = self._TYPE_WEIGHTS.get(memory_type, 0.7)
        cert_w = self._CERTAINTY_WEIGHTS.get(certainty, 0.5)
        rep_bonus = min(0.12, max(0, observation_count - 1) * 0.04)
        pin_bonus = 0.10 if pinned else 0.0
        approval_bonus = 0.06 if user_approved else 0.0
        raw = (0.45 * type_w) + (0.45 * cert_w) + rep_bonus + pin_bonus + approval_bonus
        return round(max(0.05, min(1.0, raw)), 4)

    def compute_decayed_importance(self, record: MemoryRecord, now_ms: int) -> float:
        if record.pinned:
            return max(record.importance_score, 0.85)
        anchor_ms = max(record.last_accessed_at_ms, record.updated_at_ms, record.created_at_ms)
        if anchor_ms <= 0 or now_ms <= anchor_ms:
            return record.importance_score
        elapsed_days = (now_ms - anchor_ms) / 86_400_000.0
        # Conservative half-life: short-term decays fast (7d), semantic/procedural decay very slowly (180d)
        half_life_days = {
            MemoryType.SHORT_TERM: 7.0,
            MemoryType.EPISODIC: 60.0,
            MemoryType.SEMANTIC: 180.0,
            MemoryType.PROJECT: 150.0,
            MemoryType.INTERACTION: 240.0,
            MemoryType.PROCEDURAL: 240.0,
        }.get(record.memory_type, 120.0)
        decay_factor = math.pow(0.5, elapsed_days / half_life_days)
        # Keep explicit/user-approved durable floor >= 0.25 so stable preferences are never erased accidentally
        floor = 0.25 if record.certainty in {MemoryCertainty.EXPLICIT_STATED, MemoryCertainty.USER_APPROVED} else 0.10
        access_boost = min(0.15, record.access_count * 0.025)
        decayed = max(floor, record.importance_score * decay_factor + access_boost)
        return round(min(1.0, decayed), 4)
