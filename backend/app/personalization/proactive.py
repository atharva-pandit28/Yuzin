"""Phase 46 governed proactive assistance engine (pure stdlib)."""

from __future__ import annotations

from typing import Dict, List, Set, Tuple

from .models import (
    GovernedProactiveSuggestion,
    GovernedSuggestionCategory,
    ProactiveGovernancePrefs,
    SuggestionActionRisk,
)


def is_quiet_hour(hour_of_day: int, prefs: ProactiveGovernancePrefs) -> bool:
    if not prefs.quiet_hours_enabled:
        return False
    h = hour_of_day % 24
    start = max(0, min(23, prefs.quiet_start_hour))
    end = max(0, min(23, prefs.quiet_end_hour))
    if start <= end:
        return start <= h < end
    return h >= start or h < end


def generate_governed_suggestions(
    owner_id: str,
    candidates: List[GovernedProactiveSuggestion],
    prefs: ProactiveGovernancePrefs,
    dismissed_ids: Set[str],
    snoozed_until_by_id: Dict[str, float],
    now_s: float,
    hour_of_day: int,
) -> Tuple[List[GovernedProactiveSuggestion], int]:
    safe_owner = (owner_id or "").strip()
    if not safe_owner:
        return [], 0

    quiet = is_quiet_hour(hour_of_day, prefs)
    global_reason = None
    if not prefs.enabled:
        global_reason = "Proactive suggestions disabled by user"
    elif quiet:
        global_reason = f"Suppressed during Quiet Hours ({prefs.quiet_start_hour}:00-{prefs.quiet_end_hour}:00)"

    seen = set()
    deduped: List[GovernedProactiveSuggestion] = []
    for c in sorted(candidates, key=lambda x: x.relevance_score, reverse=True):
        if c.owner_id != safe_owner:
            continue
        if c.id in seen:
            continue
        seen.add(c.id)
        deduped.append(c)

    suppressed = 0
    active_count = 0
    out: List[GovernedProactiveSuggestion] = []
    cap = max(0, min(20, prefs.max_suggestions_per_day))

    for sug in deduped:
        if now_s > sug.expires_at_s:
            suppressed += 1
            continue
        if prefs.respect_dismissals and sug.id in dismissed_ids:
            suppressed += 1
            sug.dismissed = True
            sug.suppressed_reason = "Dismissed by user"
            out.append(sug)
            continue
        snz = snoozed_until_by_id.get(sug.id)
        if snz is not None and now_s < snz:
            suppressed += 1
            sug.snoozed_until_s = snz
            sug.suppressed_reason = "Snoozed by user"
            out.append(sug)
            continue
        if sug.category not in prefs.allowed_categories:
            suppressed += 1
            sug.suppressed_reason = "Category muted by user"
            out.append(sug)
            continue
        if global_reason is not None:
            suppressed += 1
            sug.suppressed_reason = global_reason
            out.append(sug)
            continue
        if active_count >= cap:
            suppressed += 1
            sug.suppressed_reason = f"Daily suggestion frequency cap reached ({cap}/day)"
            out.append(sug)
            continue
        sug.suppressed_reason = None
        if sug.action_risk == SuggestionActionRisk.HIGH_CONSEQUENTIAL:
            sug.requires_confirmation = True
        active_count += 1
        out.append(sug)

    return out, suppressed
