"""Phase 46 personalized memory recall & bounded feedback loop (pure stdlib)."""

from __future__ import annotations

import math
import re
import uuid
from typing import Dict, List, Optional, Set, Tuple

from .models import (
    MemoryEntryAdapter,
    PersonalizationFeedbackEvent,
    PersonalizationFeedbackKind,
    PersonalizedRecallResult,
    PreferenceCategory,
    PreferenceProvenance,
    UserPreferenceRecord,
)
from .preferences import evaluate_preference_update

_STALE_SECONDS = 180.0 * 24.0 * 3600.0
_HALF_LIFE_DAYS = 45.0


def _tokenize(text: str) -> Set[str]:
    return {t for t in re.split(r"[^a-z0-9]+", (text or "").lower()) if len(t) >= 3}


def rank_memories(
    owner_id: str,
    query: str,
    memories: List[MemoryEntryAdapter],
    active_goal_titles: Optional[List[str]] = None,
    now_s: float = 0.0,
    max_results: int = 6,
) -> PersonalizedRecallResult:
    safe_owner = (owner_id or "").strip()
    q_tok = _tokenize(query)
    g_tok: Set[str] = set()
    for gt in (active_goal_titles or []):
        g_tok.update(_tokenize(gt))

    owner_items = sorted(
        (m for m in memories if not m.is_deleted and m.owner_id == safe_owner and m.content.strip()),
        key=lambda m: m.timestamp_s,
        reverse=True,
    )
    seen_norm: Set[str] = set()
    deduped: List[MemoryEntryAdapter] = []
    dup_count = 0
    for m in owner_items:
        norm = re.sub(r"\s+", " ", m.content.lower()).strip()
        if norm in seen_norm:
            dup_count += 1
        else:
            seen_norm.add(norm)
            deduped.append(m)

    conflicts: List[str] = []
    by_cat: Dict[str, Set[str]] = {}
    for m in deduped:
        cat = m.category.lower()
        if m.confirmed and cat in ("language", "style", "preference"):
            by_cat.setdefault(cat, set()).add(m.content.lower().strip())
    for cat, vals in by_cat.items():
        if len(vals) >= 2:
            conflicts.append(f"Multiple confirmed '{cat}' memories found — review which is current.")

    outdated_ids: List[str] = []
    reasons: Dict[str, str] = {}
    scored: List[Tuple[MemoryEntryAdapter, float]] = []

    for m in deduped:
        m_tok = _tokenize(m.content + " " + m.category)
        overlap = (len(m_tok & q_tok) / len(q_tok)) if q_tok else 0.0
        g_overlap = (len(m_tok & g_tok) / max(1, len(g_tok))) if g_tok else 0.0
        age_days = max(0.0, now_s - m.timestamp_s) / (24.0 * 3600.0)
        recency = math.exp(-age_days / _HALF_LIFE_DAYS)
        conf_boost = 0.25 if m.confirmed else 0.05
        layer_boost = 0.12 if m.layer.upper() in ("INTERACTION", "PROCEDURAL", "PROJECT") else 0.05
        if (now_s - m.timestamp_s) > _STALE_SECONDS:
            outdated_ids.append(m.id)
        score = overlap * 0.55 + g_overlap * 0.15 + recency * 0.15 + conf_boost + layer_boost
        parts = []
        if overlap > 0:
            parts.append("query overlap")
        if g_overlap > 0:
            parts.append("goal-related")
        parts.append("confirmed" if m.confirmed else "inferred")
        if (now_s - m.timestamp_s) > _STALE_SECONDS:
            parts.append("outdated>180d")
        reasons[m.id] = ", ".join(parts)
        if score > 0.20 or not q_tok:
            scored.append((m, score))

    scored.sort(key=lambda x: x[1], reverse=True)
    ranked = [m for m, _ in scored[: max(1, min(20, max_results))]]
    ranked_ids = {m.id for m in ranked}
    return PersonalizedRecallResult(
        query=query,
        ranked_memories=ranked,
        relevance_reasons={k: v for k, v in reasons.items() if k in ranked_ids},
        suppressed_duplicate_count=dup_count,
        conflicts_detected=conflicts,
        outdated_ids=outdated_ids,
        semantic_embeddings_configured=False,
    )


def apply_feedback(
    owner_id: str,
    kind: PersonalizationFeedbackKind,
    existing_preferences: List[UserPreferenceRecord],
    target_preference_id: Optional[str] = None,
    target_suggestion_id: Optional[str] = None,
    note: str = "",
    split: str = "production",
    now_s: float = 0.0,
) -> Tuple[bool, Optional[PersonalizationFeedbackEvent], Optional[UserPreferenceRecord], Optional[str], Optional[str]]:
    safe_owner = (owner_id or "").strip()
    if not safe_owner:
        return False, None, None, None, "Missing trusted owner_id."
    if split.lower() == "held_out":
        return False, None, None, None, "Held-out evaluation feedback is isolated and blocked from updating preferences."

    updated_pref: Optional[UserPreferenceRecord] = None
    dismiss_sug: Optional[str] = None
    summary = ""

    if kind == PersonalizationFeedbackKind.TOO_DETAILED:
        out = evaluate_preference_update(
            safe_owner, PreferenceCategory.RESPONSE_LENGTH, "default_length", "concise",
            PreferenceProvenance.USER_CORRECTED, existing_preferences, now_s, source_note="Feedback: Too Detailed",
        )
        updated_pref = out.record
        summary = "Updated response length to 'concise' (no model weights modified)."
    elif kind == PersonalizationFeedbackKind.TOO_BRIEF:
        out = evaluate_preference_update(
            safe_owner, PreferenceCategory.RESPONSE_LENGTH, "default_length", "detailed",
            PreferenceProvenance.USER_CORRECTED, existing_preferences, now_s, source_note="Feedback: Too Brief",
        )
        updated_pref = out.record
        summary = "Updated response length to 'detailed' (no model weights modified)."
    elif kind in (PersonalizationFeedbackKind.IRRELEVANT, PersonalizationFeedbackKind.UNWANTED):
        dismiss_sug = target_suggestion_id
        summary = f"Dismissed suggestion {target_suggestion_id}." if target_suggestion_id else "Recorded negative feedback."
    elif kind == PersonalizationFeedbackKind.OUTDATED_CONTEXT:
        tgt = next((p for p in existing_preferences if p.owner_id == safe_owner and p.id == target_preference_id), None)
        if tgt is not None:
            updated_pref = UserPreferenceRecord(
                tgt.id, tgt.owner_id, tgt.category, tgt.key, tgt.value,
                PreferenceProvenance.OUTDATED, 0.1, tgt.observed_count, False,
                tgt.created_at_s, now_s, tgt.expires_at_s, tgt.source_note,
            )
        dismiss_sug = target_suggestion_id
        summary = "Marked referenced preference as outdated."
    elif kind == PersonalizationFeedbackKind.INCORRECTLY_PERSONALIZED:
        tgt = next((p for p in existing_preferences if p.owner_id == safe_owner and p.id == target_preference_id), None)
        if tgt is not None:
            updated_pref = UserPreferenceRecord(
                tgt.id, tgt.owner_id, tgt.category, tgt.key, tgt.value,
                PreferenceProvenance.UNCERTAIN_INFERENCE, 0.2, tgt.observed_count, False,
                tgt.created_at_s, now_s, tgt.expires_at_s, tgt.source_note,
            )
        summary = "Downgraded preference confidence for review."
    else:
        summary = "Recorded positive feedback (no private chat used for training)."

    ev = PersonalizationFeedbackEvent(
        id=f"fb_{uuid.uuid4().hex[:8]}",
        owner_id=safe_owner,
        kind=kind,
        target_preference_id=target_preference_id,
        target_suggestion_id=target_suggestion_id,
        note=(note or "")[:200],
        split=split,
        outcome_summary=summary,
        timestamp_s=now_s,
    )
    return True, ev, updated_pref, dismiss_sug, None
