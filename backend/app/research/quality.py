from __future__ import annotations

from datetime import datetime, timezone
import re
from typing import Iterable

from app.research.models import (
    RecencyStatus,
    ResearchDomain,
    RetrievedSourceRecord,
    SourceAuthorityTier,
    SourceQualityAssessment,
    SourceType,
)


_OFFICIAL_DOMAIN_HINTS = (
    "developer.android.com",
    "kotlinlang.org",
    "firebase.google.com",
    "ai.google.dev",
    "docs.python.org",
    "fastapi.tiangolo.com",
    "ietf.org",
    "w3.org",
    "who.int",
    "nih.gov",
    "cdc.gov",
    "nasa.gov",
)

_ACADEMIC_HINTS = (".edu", "arxiv.org", "acm.org", "ieee.org", "nature.com", "science.org", "pubmed", "doi.org")
_INSTITUTIONAL_HINTS = (".gov", ".gov.", "reuters.com", "apnews.com", "pewresearch.org", "nist.gov", "europa.eu")
_REFERENCE_HINTS = ("wikipedia.org", "britannica.com", "github.com", "stackoverflow.com")
_LOW_CONFIDENCE_HINTS = ("reddit.com", "quora.com", "forum", "blogspot", "substack", "medium.com")
_SPONSORED_OR_BIAS_MARKERS = ("sponsored", "affiliate link", "paid partnership", "promotional", "advertorial")

_YEAR_PATTERN = re.compile(r"\b(19\d{2}|20\d{2})\b")


class SourceQualityAssessor:
    """
    Evaluates source authority, primary vs. secondary status, recency, topical relevance,
    conflict-of-interest signals, and prompt-injection exposure without inventing metadata.
    """

    def assess(
        self,
        source: RetrievedSourceRecord,
        *,
        query: str,
        domain: ResearchDomain,
        is_time_sensitive: bool,
        now_ms: int,
    ) -> RetrievedSourceRecord:
        tier, is_primary = self._classify_authority(source)
        recency = self._evaluate_recency(source, is_time_sensitive=is_time_sensitive, now_ms=now_ms)
        relevance = self._score_relevance(query, f"{source.title} {source.snippet}")
        coi_risk = any(marker in source.snippet.lower() for marker in _SPONSORED_OR_BIAS_MARKERS)

        score = {
            SourceAuthorityTier.PRIMARY_OFFICIAL: 0.94,
            SourceAuthorityTier.ACADEMIC_PEER_REVIEWED: 0.92,
            SourceAuthorityTier.INSTITUTIONAL_RESEARCH: 0.88,
            SourceAuthorityTier.ESTABLISHED_REFERENCE: 0.74,
            SourceAuthorityTier.GENERAL_WEB: 0.56,
            SourceAuthorityTier.USER_PROVIDED: 0.62,
            SourceAuthorityTier.LOW_CONFIDENCE: 0.32,
        }[tier]

        if is_primary:
            score += 0.04
        if domain in {ResearchDomain.TECHNICAL_DOCS, ResearchDomain.POLICY_LEGAL} and tier == SourceAuthorityTier.PRIMARY_OFFICIAL:
            score += 0.04
        if recency == RecencyStatus.OUTDATED and is_time_sensitive:
            score -= 0.30
        elif recency == RecencyStatus.POTENTIALLY_STALE and is_time_sensitive:
            score -= 0.14
        elif recency == RecencyStatus.UNKNOWN and is_time_sensitive:
            score -= 0.08
        if coi_risk:
            score -= 0.18
        if source.sanitized_from_injection:
            score -= 0.25

        score = max(0.05, min(1.0, (score * 0.7) + (relevance * 0.3)))

        notes: list[str] = []
        notes.append(f"Authority: {tier.value}")
        if is_primary:
            notes.append("Primary/first-party source")
        if source.published_at:
            notes.append(f"Published: {source.published_at}")
        else:
            notes.append("Publication date not reported by source")
        if coi_risk:
            notes.append("Potential promotional or conflict-of-interest language detected")
        if source.sanitized_from_injection:
            notes.append("Untrusted instruction patterns stripped from source text")
        if is_time_sensitive and recency in {RecencyStatus.OUTDATED, RecencyStatus.POTENTIALLY_STALE}:
            notes.append("Source may be outdated for a time-sensitive query")

        assessed_quality = SourceQualityAssessment(
            authority_tier=tier,
            is_primary_source=is_primary,
            recency_status=recency,
            quality_score=score,
            relevance_score=relevance,
            conflict_of_interest_risk=coi_risk,
            injection_risk_detected=source.sanitized_from_injection,
            assessment_notes=tuple(notes),
        )
        return RetrievedSourceRecord(
            source_id=source.source_id,
            citation_index=source.citation_index,
            source_type=source.source_type,
            adapter_id=source.adapter_id,
            title=source.title,
            url=source.url,
            domain=source.domain,
            snippet=source.snippet,
            published_at=source.published_at,
            updated_at=source.updated_at,
            retrieved_at_ms=source.retrieved_at_ms,
            query_used=source.query_used,
            author_or_publisher=source.author_or_publisher,
            doc_id=source.doc_id,
            chunk_id=source.chunk_id,
            raw_metadata=source.raw_metadata,
            url_validated=source.url_validated,
            sanitized_from_injection=source.sanitized_from_injection,
            quality=assessed_quality,
        )

    def _classify_authority(self, source: RetrievedSourceRecord) -> tuple[SourceAuthorityTier, bool]:
        dom = (source.domain or "").lower()
        if source.source_type == SourceType.OFFICIAL_DOCS_CONNECTOR:
            return SourceAuthorityTier.PRIMARY_OFFICIAL, True
        if any(h in dom for h in _OFFICIAL_DOMAIN_HINTS):
            return SourceAuthorityTier.PRIMARY_OFFICIAL, True
        if any(h in dom for h in _ACADEMIC_HINTS):
            return SourceAuthorityTier.ACADEMIC_PEER_REVIEWED, True
        if any(h in dom for h in _INSTITUTIONAL_HINTS):
            return SourceAuthorityTier.INSTITUTIONAL_RESEARCH, True
        if source.source_type == SourceType.CURATED_REFERENCE:
            return SourceAuthorityTier.ESTABLISHED_REFERENCE, False
        if source.source_type == SourceType.KNOWLEDGE_LIBRARY:
            return SourceAuthorityTier.USER_PROVIDED, False
        if source.source_type == SourceType.USER_SUPPLIED_DOCUMENT:
            return SourceAuthorityTier.USER_PROVIDED, False
        if any(h in dom for h in _REFERENCE_HINTS):
            return SourceAuthorityTier.ESTABLISHED_REFERENCE, False
        if any(h in dom for h in _LOW_CONFIDENCE_HINTS):
            return SourceAuthorityTier.LOW_CONFIDENCE, False
        return SourceAuthorityTier.GENERAL_WEB, False

    def _evaluate_recency(
        self,
        source: RetrievedSourceRecord,
        *,
        is_time_sensitive: bool,
        now_ms: int,
    ) -> RecencyStatus:
        date_str = source.updated_at or source.published_at
        if not date_str:
            # Check explicit year mentions only if safely present; never guess a month/day
            years = [int(y) for y in _YEAR_PATTERN.findall(f"{source.title} {source.snippet}")]
            if not years:
                return RecencyStatus.UNKNOWN
            newest_year = max(years)
            current_year = datetime.fromtimestamp(now_ms / 1000.0, tz=timezone.utc).year
            age_years = current_year - newest_year
            if is_time_sensitive and age_years >= 2:
                return RecencyStatus.OUTDATED
            if is_time_sensitive and age_years == 1:
                return RecencyStatus.POTENTIALLY_STALE
            return RecencyStatus.ACCEPTABLE

        try:
            normalized = date_str.strip()[:10]
            parsed = datetime.strptime(normalized, "%Y-%m-%d").replace(tzinfo=timezone.utc)
        except ValueError:
            years = [int(y) for y in _YEAR_PATTERN.findall(date_str)]
            if not years:
                return RecencyStatus.UNKNOWN
            current_year = datetime.fromtimestamp(now_ms / 1000.0, tz=timezone.utc).year
            age_years = current_year - max(years)
            if is_time_sensitive and age_years >= 2:
                return RecencyStatus.OUTDATED
            return RecencyStatus.ACCEPTABLE if age_years <= 1 else RecencyStatus.POTENTIALLY_STALE

        now_dt = datetime.fromtimestamp(now_ms / 1000.0, tz=timezone.utc)
        age_days = max(0, (now_dt - parsed).days)
        if is_time_sensitive:
            if age_days <= 90:
                return RecencyStatus.FRESH
            if age_days <= 270:
                return RecencyStatus.ACCEPTABLE
            if age_days <= 540:
                return RecencyStatus.POTENTIALLY_STALE
            return RecencyStatus.OUTDATED
        if age_days <= 365:
            return RecencyStatus.FRESH
        if age_days <= 1825:
            return RecencyStatus.ACCEPTABLE
        return RecencyStatus.POTENTIALLY_STALE

    @staticmethod
    def _score_relevance(query: str, text: str) -> float:
        q_tokens = {tok for tok in re.findall(r"[a-z0-9]{3,}", query.lower()) if tok not in {"what", "when", "where", "which", "about", "compare", "latest"}}
        if not q_tokens:
            return 0.5
        t_tokens = set(re.findall(r"[a-z0-9]{3,}", text.lower()))
        overlap = len(q_tokens & t_tokens)
        return min(1.0, overlap / max(1.0, len(q_tokens) * 0.6))

    @staticmethod
    def deduplicate_and_rank(sources: Iterable[RetrievedSourceRecord], limit: int) -> list[RetrievedSourceRecord]:
        seen_keys: set[str] = set()
        unique: list[RetrievedSourceRecord] = []
        for src in sources:
            key = (src.url.strip().lower() if src.url else f"{src.title.strip().lower()}::{src.snippet[:60].lower()}")
            if key in seen_keys:
                continue
            seen_keys.add(key)
            unique.append(src)
        unique.sort(key=lambda s: s.quality.quality_score if s.quality else 0.0, reverse=True)
        bounded = unique[: max(1, limit)]
        # Re-assign clean sequential 1-based citation indices after ranking
        reindexed: list[RetrievedSourceRecord] = []
        for idx, src in enumerate(bounded, start=1):
            reindexed.append(
                RetrievedSourceRecord(
                    source_id=src.source_id,
                    citation_index=idx,
                    source_type=src.source_type,
                    adapter_id=src.adapter_id,
                    title=src.title,
                    url=src.url,
                    domain=src.domain,
                    snippet=src.snippet,
                    published_at=src.published_at,
                    updated_at=src.updated_at,
                    retrieved_at_ms=src.retrieved_at_ms,
                    query_used=src.query_used,
                    author_or_publisher=src.author_or_publisher,
                    doc_id=src.doc_id,
                    chunk_id=src.chunk_id,
                    raw_metadata=src.raw_metadata,
                    url_validated=src.url_validated,
                    sanitized_from_injection=src.sanitized_from_injection,
                    quality=src.quality,
                )
            )
        return reindexed
