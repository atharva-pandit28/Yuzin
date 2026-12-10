from __future__ import annotations

import hashlib
import re

from app.memory.classification import MemoryClassificationService
from app.memory.importance import MemoryImportanceScorer
from app.memory.models import (
    MemoryCandidate,
    MemoryCertainty,
    MemoryLifecycleState,
    MemoryQuotaLimits,
    MemorySensitivity,
    MemorySettings,
    MemoryType,
)
from app.memory.validation import MemoryValidationService


def normalize_memory_text(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", " ", (text or "").lower()).strip()


def extract_keywords(text: str, max_terms: int = 16) -> tuple[str, ...]:
    stop = {
        "the", "and", "for", "that", "this", "with", "from", "have", "user", "always",
        "never", "about", "into", "your", "their", "they", "when", "what", "will",
    }
    seen: list[str] = []
    for tok in re.findall(r"[a-z0-9]{2,}", (text or "").lower()):
        if tok in stop:
            continue
        if tok not in seen:
            seen.append(tok)
        if len(seen) >= max_terms:
            break
    return tuple(seen)


class MemoryCandidateExtractor:
    """
    Bounded deterministic extractor separating:
    - Explicit user commands ("remember that...", "save this...")
    - Explicit user self-disclosures / corrections
    - Model-observed / inferred suggestions (always marked INFERRED + PENDING_APPROVAL)
    """

    _REMEMBER_COMMAND = re.compile(
        r"(?i)^\s*(?:please\s+)?(?:remember\s+(?:that|this)?|save\s+this\s+to\s+memory|note\s+that)\s*[:\-]?\s*(.+)$"
    )
    _CORRECTION_CUES = re.compile(
        r"(?i)\b(?:actually|correction|instead|not\s+anymore|switched\s+to|moved\s+to|no\s+longer|now\s+i)\b"
    )
    _EXTRACTION_PATTERNS: tuple[tuple[MemoryType, str, re.Pattern[str]], ...] = (
        (
            MemoryType.INTERACTION,
            "Communication Style",
            re.compile(r"(?i)\b(?:speak in|talk to me in|reply in|keep (?:it|replies?|answers?) (?:short|concise|brief|detailed)|give (?:me )?(?:straight|detailed) answers?)\b.*"),
        ),
        (
            MemoryType.PROCEDURAL,
            "Procedural Preference",
            re.compile(r"(?i)\b(?:always\s+(?:use|include|format|explain|respond)|never\s+(?:use|include|auto)|prefer\s+step[- ]by[- ]step|when\s+(?:coding|writing|reviewing)\s+.*)\b.*"),
        ),
        (
            MemoryType.PROJECT,
            "Project",
            re.compile(r"(?i)\b(?:i am|i'm|we are)\s+(?:building|working on|developing|creating)\s+([^.\n!]+)|\bmy project is\s+([^.\n!]+)|\bswitched to\s+([^.\n!]+)"),
        ),
        (
            MemoryType.EPISODIC,
            "Milestone",
            re.compile(r"(?i)\b(?:i just|today i|finally|last week i)\s+(?:passed|graduated|launched|finished|completed|started a new job)\s+([^.\n!]+)"),
        ),
        (
            MemoryType.SEMANTIC,
            "Fact",
            re.compile(r"(?i)\b(?:i am a|i'm a|i work as a|i live in|now i live in|actually i live in|i moved to|based in|my favorite \w+ is|i am vegetarian|i'm vegan)\b[^.\n!]*"),
        ),
    )

    def __init__(
        self,
        validator: MemoryValidationService | None = None,
        classifier: MemoryClassificationService | None = None,
        scorer: MemoryImportanceScorer | None = None,
    ) -> None:
        self._validator = validator or MemoryValidationService()
        self._classifier = classifier or MemoryClassificationService()
        self._scorer = scorer or MemoryImportanceScorer()

    def extract_from_message(
        self,
        *,
        owner_uid: str,
        user_message: str,
        conversation_id: str,
        settings: MemorySettings,
        limits: MemoryQuotaLimits,
        now_ms: int,
        inferred_hint: tuple[str, str] | None = None,
    ) -> tuple[list[MemoryCandidate], list[tuple[str, str]]]:
        """Returns `(candidates, rejections)` where each rejection is `(reason_code, detail)`."""
        if not settings.memory_enabled:
            return [], [("memory_disabled", "Memory intelligence is disabled by user setting.")]

        candidates: list[MemoryCandidate] = []
        rejections: list[tuple[str, str]] = []
        trimmed = (user_message or "").strip()
        if not trimmed:
            return [], []

        allowed_msg, sensitivity_msg, rej_msg = self._validator._privacy.is_allowed_for_storage(
            trimmed,
            settings,
            user_explicitly_requested=bool(self._REMEMBER_COMMAND.match(trimmed)),
        )
        if not allowed_msg and sensitivity_msg != MemorySensitivity.SAFE:
            return [], [(rej_msg or "rejected_by_privacy_policy", trimmed[:60])]

        cmd_match = self._REMEMBER_COMMAND.match(trimmed)
        if cmd_match:
            payload = cmd_match.group(1).strip()
            ok, cleaned, sensitivity, rej = self._validator.validate_text(
                payload, settings, limits, user_explicitly_requested=True
            )
            if not ok:
                rejections.append((rej or "rejected", payload[:60]))
                return [], rejections
            m_type, cat = self._classifier.classify_type(cleaned)
            if m_type == MemoryType.PROCEDURAL and not settings.allow_procedural_memories:
                m_type = MemoryType.SEMANTIC
            certainty = MemoryCertainty.EXPLICIT_STATED
            retention = self._classifier.resolve_retention(m_type, certainty, settings, cleaned)
            ttl = retention.ttl_ms()
            cand_id = f"cand_{hashlib.sha256(f'{owner_uid}:{cleaned}:{now_ms}'.encode()).hexdigest()[:14]}"
            candidates.append(
                MemoryCandidate(
                    candidate_id=cand_id,
                    owner_uid=owner_uid,
                    content=cleaned,
                    normalized_key=normalize_memory_text(cleaned),
                    category=cat,
                    memory_type=m_type,
                    certainty=certainty,
                    sensitivity=sensitivity,
                    retention_policy=retention,
                    importance_score=self._scorer.score_initial(
                        memory_type=m_type, certainty=certainty, user_approved=True
                    ),
                    confidence_score=0.95,
                    source_conversation_id=conversation_id,
                    source_excerpt=trimmed[:180],
                    topic_key=self._classifier.derive_topic_key(cleaned, m_type),
                    is_explicit_correction=bool(self._CORRECTION_CUES.search(trimmed)),
                    requires_approval=self._classifier.requires_approval(
                        certainty=certainty,
                        memory_type=m_type,
                        settings=settings,
                        user_explicitly_commanded=True,
                    ),
                    state=MemoryLifecycleState.CANDIDATE,
                    expires_at_ms=(now_ms + ttl) if ttl else None,
                    created_at_ms=now_ms,
                    rationale="Explicit user command to remember.",
                )
            )
            return candidates, rejections

        # Check pattern-matched explicit disclosures if auto_suggest or auto_save_explicit is enabled
        for matched_type, matched_cat, pat in self._EXTRACTION_PATTERNS:
            m = pat.search(trimmed)
            if m is None:
                continue
            snippet = m.group(0).strip()
            ok, cleaned, sensitivity, rej = self._validator.validate_text(
                snippet, settings, limits, user_explicitly_requested=False
            )
            if not ok:
                rejections.append((rej or "rejected", snippet[:60]))
                return [], rejections
            if not settings.auto_suggest_enabled and not settings.auto_save_explicit:
                return [], [("auto_suggest_disabled", "Automatic candidate extraction is disabled.")]
            eff_type, eff_cat = self._classifier.classify_type(cleaned, matched_cat)
            if eff_type == MemoryType.PROCEDURAL and not settings.allow_procedural_memories:
                eff_type = MemoryType.SEMANTIC
            certainty = MemoryCertainty.EXPLICIT_STATED
            retention = self._classifier.resolve_retention(eff_type, certainty, settings, cleaned)
            ttl = retention.ttl_ms()
            needs_approval = self._classifier.requires_approval(
                certainty=certainty,
                memory_type=eff_type,
                settings=settings,
                user_explicitly_commanded=False,
            )
            cand_id = f"cand_{hashlib.sha256(f'{owner_uid}:{cleaned}:{now_ms}'.encode()).hexdigest()[:14]}"
            candidates.append(
                MemoryCandidate(
                    candidate_id=cand_id,
                    owner_uid=owner_uid,
                    content=cleaned,
                    normalized_key=normalize_memory_text(cleaned),
                    category=eff_cat,
                    memory_type=eff_type,
                    certainty=certainty,
                    sensitivity=sensitivity,
                    retention_policy=retention,
                    importance_score=self._scorer.score_initial(
                        memory_type=eff_type, certainty=certainty
                    ),
                    confidence_score=0.88,
                    source_conversation_id=conversation_id,
                    source_excerpt=trimmed[:180],
                    topic_key=self._classifier.derive_topic_key(cleaned, eff_type),
                    is_explicit_correction=bool(self._CORRECTION_CUES.search(trimmed)),
                    requires_approval=needs_approval,
                    state=MemoryLifecycleState.PENDING_APPROVAL
                    if needs_approval
                    else MemoryLifecycleState.CANDIDATE,
                    expires_at_ms=(now_ms + ttl) if ttl else None,
                    created_at_ms=now_ms,
                    rationale=f"Extracted from explicit statement ({eff_type.value}).",
                )
            )
            return candidates, rejections

        # Model-inferred hint (must ALWAYS require user approval and be marked INFERRED)
        if inferred_hint is not None and settings.auto_suggest_enabled:
            hint_cat, hint_text = inferred_hint
            ok, cleaned, sensitivity, rej = self._validator.validate_text(
                hint_text, settings, limits, user_explicitly_requested=False
            )
            if ok:
                eff_type, eff_cat = self._classifier.classify_type(cleaned, hint_cat)
                certainty = MemoryCertainty.INFERRED
                retention = self._classifier.resolve_retention(eff_type, certainty, settings, cleaned)
                ttl = retention.ttl_ms()
                cand_id = f"cand_{hashlib.sha256(f'{owner_uid}:inf:{cleaned}:{now_ms}'.encode()).hexdigest()[:14]}"
                candidates.append(
                    MemoryCandidate(
                        candidate_id=cand_id,
                        owner_uid=owner_uid,
                        content=cleaned,
                        normalized_key=normalize_memory_text(cleaned),
                        category=eff_cat,
                        memory_type=eff_type,
                        certainty=certainty,
                        sensitivity=sensitivity,
                        retention_policy=retention,
                        importance_score=self._scorer.score_initial(
                            memory_type=eff_type, certainty=certainty
                        ),
                        confidence_score=0.58,
                        source_conversation_id=conversation_id,
                        source_excerpt=trimmed[:180],
                        topic_key=self._classifier.derive_topic_key(cleaned, eff_type),
                        is_explicit_correction=False,
                        requires_approval=True,
                        state=MemoryLifecycleState.PENDING_APPROVAL,
                        expires_at_ms=(now_ms + ttl) if ttl else None,
                        created_at_ms=now_ms,
                        rationale="Inferred observation pending user approval.",
                    )
                )
            else:
                rejections.append((rej or "rejected", hint_text[:60]))

        return candidates, rejections
