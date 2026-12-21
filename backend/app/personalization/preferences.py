"""Phase 46 controlled preference learning & adaptive communication (pure stdlib)."""

from __future__ import annotations

import re
import uuid
from typing import List, Optional

from app.knowledge_intel.sanitizer import sanitize_retrieved_content

from .models import (
    AdaptiveCommunicationPlan,
    PreferenceCategory,
    PreferenceProvenance,
    PreferenceUpdateOutcome,
    TemporaryTurnOverride,
    UserPreferenceRecord,
)

DEFAULT_INFERRED_TTL_S = 30.0 * 24.0 * 3600.0
DEFAULT_CONFIRMED_TTL_S = 365.0 * 24.0 * 3600.0

_SENSITIVE_ATTR_RE = re.compile(
    r"\b(?:diagnosed with|my diagnosis is|prescription for|taking medication|chronic illness|diabetes|hypertension|"
    r"depression|bipolar|hiv|cancer|political party|political affiliation|i vote for|my religion is|"
    r"sexual orientation|my sexuality is|password|passwd|secret\s*key|api[_-]?key|credit card|ssn|aadhaar)\b",
    re.IGNORECASE,
)


def _is_blocked_sensitive(raw_value: str, explicit_sensitive_consent: bool, user_explicit: bool) -> bool:
    if not raw_value:
        return False
    san = sanitize_retrieved_content(raw_value, max_chars=400)
    if "credential_redacted" in san.matched_patterns:
        return True
    if _SENSITIVE_ATTR_RE.search(raw_value):
        if re.search(r"\b(password|passwd|secret\s*key|api[_-]?key|credit card|ssn|aadhaar)\b", raw_value, re.IGNORECASE):
            return True
        return not (explicit_sensitive_consent and user_explicit)
    return False


def evaluate_preference_update(
    owner_id: str,
    category: PreferenceCategory,
    key: str,
    raw_value: str,
    provenance: PreferenceProvenance,
    existing: List[UserPreferenceRecord],
    now_s: float,
    explicit_sensitive_consent: bool = False,
    source_note: str = "",
) -> PreferenceUpdateOutcome:
    safe_owner = (owner_id or "").strip()
    if not safe_owner:
        return PreferenceUpdateOutcome(saved=False, blocked_reason="Missing trusted owner_id.")

    if provenance == PreferenceProvenance.TEMPORARY_INSTRUCTION:
        return PreferenceUpdateOutcome(
            saved=False,
            blocked_reason="Temporary instructions apply to the current turn only and are not persisted.",
        )

    clean_key = re.sub(r"[^a-z0-9_.-]+", "_", (key or "").strip().lower())[:64]
    san = sanitize_retrieved_content(raw_value or "", max_chars=240)
    clean_val = san.sanitized_text.strip()
    if not clean_key or not clean_val:
        return PreferenceUpdateOutcome(saved=False, blocked_reason="Preference key and value must be non-empty.")

    user_explicit = provenance in (PreferenceProvenance.EXPLICITLY_STATED, PreferenceProvenance.USER_CORRECTED)
    if _is_blocked_sensitive(raw_value or "", explicit_sensitive_consent, user_explicit):
        return PreferenceUpdateOutcome(
            saved=False,
            blocked_reason="Blocked sensitive personal attribute or credential from preference storage.",
        )

    current_same = next(
        (r for r in existing if r.owner_id == safe_owner and r.category == category and r.key == clean_key),
        None,
    )
    if (
        current_same is not None
        and current_same.provenance != PreferenceProvenance.OUTDATED
        and current_same.provenance.priority_rank > provenance.priority_rank
    ):
        return PreferenceUpdateOutcome(
            saved=False,
            record=current_same,
            conflict_note=f"Existing {current_same.provenance.value} preference takes priority over {provenance.value}.",
            requires_user_confirmation=True,
        )

    conflict_note = None
    if current_same is not None and current_same.value.lower() != clean_val.lower():
        conflict_note = f"Replaced prior '{current_same.value}' ({current_same.provenance.value}) with '{clean_val}' ({provenance.value})."

    observed = current_same.observed_count + 1 if (current_same and current_same.value.lower() == clean_val.lower()) else 1
    confirmed = user_explicit
    if provenance == PreferenceProvenance.USER_CORRECTED:
        confidence = 1.0
    elif provenance == PreferenceProvenance.EXPLICITLY_STATED:
        confidence = 0.95
    elif provenance == PreferenceProvenance.REPEATED_BEHAVIOR:
        confidence = min(0.79, 0.45 + observed * 0.08)
    elif provenance == PreferenceProvenance.UNCERTAIN_INFERENCE:
        confidence = 0.35
    else:
        confidence = 0.1

    ttl = DEFAULT_CONFIRMED_TTL_S if confirmed else DEFAULT_INFERRED_TTL_S
    rec = UserPreferenceRecord(
        id=current_same.id if current_same else f"pref_{uuid.uuid4().hex[:10]}",
        owner_id=safe_owner,
        category=category,
        key=clean_key,
        value=clean_val,
        provenance=provenance,
        confidence=confidence,
        observed_count=observed,
        confirmed_by_user=confirmed,
        created_at_s=current_same.created_at_s if current_same else now_s,
        updated_at_s=now_s,
        expires_at_s=now_s + ttl,
        source_note=sanitize_retrieved_content(source_note or "", max_chars=140).sanitized_text,
    )
    return PreferenceUpdateOutcome(
        saved=True,
        record=rec,
        conflict_note=conflict_note,
        requires_user_confirmation=(not confirmed and provenance == PreferenceProvenance.REPEATED_BEHAVIOR),
    )


def expire_outdated(records: List[UserPreferenceRecord], now_s: float) -> List[UserPreferenceRecord]:
    out: List[UserPreferenceRecord] = []
    for r in records:
        if r.expires_at_s is not None and now_s > r.expires_at_s and r.provenance != PreferenceProvenance.OUTDATED:
            out.append(
                UserPreferenceRecord(
                    id=r.id,
                    owner_id=r.owner_id,
                    category=r.category,
                    key=r.key,
                    value=r.value,
                    provenance=PreferenceProvenance.OUTDATED,
                    confidence=min(r.confidence, 0.2),
                    observed_count=r.observed_count,
                    confirmed_by_user=r.confirmed_by_user,
                    created_at_s=r.created_at_s,
                    updated_at_s=r.updated_at_s,
                    expires_at_s=r.expires_at_s,
                    source_note=r.source_note,
                )
            )
        else:
            out.append(r)
    return out


def extract_temporary_override(message: str) -> TemporaryTurnOverride:
    lower = (message or "").lower()
    length = None
    if re.search(r"\b(be concise|keep it short|briefly|short answer|in one line|tldr|tl;dr|chhota answer)\b", lower):
        length = "concise"
    elif re.search(r"\b(in detail|detailed|deep dive|thoroughly|comprehensive|step by step)\b", lower):
        length = "detailed"
    depth = None
    if re.search(r"\b(eli5|beginner|for beginners|simply|like i'm new|aasan bhasha)\b", lower):
        depth = "beginner"
    elif re.search(r"\b(advanced|expert level|production grade|deep technical)\b", lower):
        depth = "advanced"
    lang = None
    if re.search(r"\b(in hindi|hindi mein)\b", lower):
        lang = "Hindi"
    elif re.search(r"\b(in hinglish|hinglish mein)\b", lower):
        lang = "Hinglish"
    elif re.search(r"\b(in english|english mein)\b", lower):
        lang = "English"
    fmt = None
    if re.search(r"\b(bullet points|bullets|as a list)\b", lower):
        fmt = "bullets"
    elif re.search(r"\b(in a table|table format)\b", lower):
        fmt = "table"
    return TemporaryTurnOverride(length, depth, lang, fmt)


def build_communication_plan(
    owner_id: str,
    preferences: List[UserPreferenceRecord],
    current_override: Optional[TemporaryTurnOverride] = None,
    is_voice_output: bool = False,
) -> AdaptiveCommunicationPlan:
    ov = current_override or TemporaryTurnOverride()
    active = sorted(
        (p for p in preferences if p.owner_id == owner_id and p.provenance != PreferenceProvenance.OUTDATED),
        key=lambda p: p.provenance.priority_rank,
        reverse=True,
    )
    applied: List[str] = []

    def pick(cat: PreferenceCategory, fallback: str) -> str:
        found = next((p for p in active if p.category == cat and (p.confirmed_by_user or p.confidence >= 0.55)), None)
        if found:
            applied.append(found.id)
            return found.value
        return fallback

    has_ov = any(x for x in (ov.preferred_length, ov.preferred_depth, ov.language_hint, ov.formatting_hint, ov.tone_hint))
    eff_len = ov.preferred_length or pick(PreferenceCategory.RESPONSE_LENGTH, "concise" if is_voice_output else "balanced")
    eff_depth = ov.preferred_depth or pick(PreferenceCategory.EXPLANATION_DEPTH, "intermediate")
    eff_lang = ov.language_hint or pick(PreferenceCategory.LANGUAGE, "English")
    eff_fmt = "spoken_plain" if is_voice_output else (ov.formatting_hint or pick(PreferenceCategory.FORMATTING, "structured_clean"))
    eff_tone = ov.tone_hint or pick(PreferenceCategory.COMMUNICATION, "warm_natural")
    summary = f"length={eff_len}, depth={eff_depth}, lang={eff_lang}, fmt={eff_fmt}, tone={eff_tone}"
    if has_ov:
        summary += " [current-turn override active]"
    return AdaptiveCommunicationPlan(
        effective_length=eff_len,
        effective_depth=eff_depth,
        language_hint=eff_lang,
        formatting_style=eff_fmt,
        tone_hint=eff_tone,
        is_voice_output=is_voice_output,
        applied_preference_ids=list(dict.fromkeys(applied)),
        overridden_by_current_message=has_ov,
        directive_summary=summary,
    )
