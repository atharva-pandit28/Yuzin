from __future__ import annotations

import re

from app.research.models import (
    ClaimEvidenceRecord,
    EvidenceStatus,
    RecencyStatus,
    RetrievedSourceRecord,
    StatementKind,
)


_POSITIVE_MARKERS = re.compile(
    r"\b(supports?|confirms?|verified|shows?|demonstrates?|provides?|introduced|released|available|yes|enables?)\b",
    re.IGNORECASE,
)
_NEGATIVE_MARKERS = re.compile(
    r"\b(does not|do not|cannot|can't|disputed|contradicts?|refutes?|false|deprecated|removed|unavailable|no longer|however|contrary)\b",
    re.IGNORECASE,
)
_ESTIMATE_MARKERS = re.compile(
    r"\b(approximately|about|around|estimated?|roughly|projected|forecast|expected|likely|may|might)\b",
    re.IGNORECASE,
)
_OPINION_MARKERS = re.compile(
    r"\b(best|worst|prefer|recommended|subjective|opinion|argues?|believes?|feels?)\b",
    re.IGNORECASE,
)
_DATE_OR_UNIT_PATTERN = re.compile(
    r"\b(?:\d+(?:\.\d+)?\s*(?:ms|s|sec|seconds|minutes|hours|days|%|gb|mb|kb|tb|usd|\$|eur|version|v\d+)|20\d{2}|19\d{2})\b",
    re.IGNORECASE,
)


class EvidenceAndClaimEngine:
    """
    Constructs structured ClaimEvidenceRecords grounded strictly in retrieved sources,
    detecting agreement, conflict, outdatedness, and missing evidence, while keeping facts,
    interpretations, estimates, and opinions distinct.
    """

    def extract_claims(
        self,
        *,
        query: str,
        sub_questions: tuple[str, ...],
        sources: list[RetrievedSourceRecord],
        is_time_sensitive: bool,
    ) -> tuple[list[ClaimEvidenceRecord], EvidenceStatus]:
        if not sources:
            insufficient = ClaimEvidenceRecord(
                claim_id="clm_insufficient",
                claim_text=f"Evidence for '{query}' could not be independently verified from available sources.",
                statement_kind=StatementKind.FACT,
                status=EvidenceStatus.INSUFFICIENT_EVIDENCE,
                confidence=0.1,
                supporting_source_ids=(),
                contradicting_source_ids=(),
                supporting_citation_indices=(),
                contradicting_citation_indices=(),
                time_sensitive=is_time_sensitive,
                caveat="No verified sources matched the query.",
            )
            return [insufficient], EvidenceStatus.INSUFFICIENT_EVIDENCE

        # Group primary candidate claims from sub-questions + top verified source statements
        claims: list[ClaimEvidenceRecord] = []
        candidate_units: list[tuple[str, list[RetrievedSourceRecord]]] = []

        if len(sub_questions) > 1:
            for sq in sub_questions[:3]:
                relevant = [
                    s for s in sources
                    if self._overlaps_topic(sq, f"{s.title} {s.snippet}")
                ]
                if not relevant:
                    relevant = sources[:2]
                candidate_units.append((self._best_claim_sentence(sq, relevant), relevant))
        else:
            candidate_units.append((self._best_claim_sentence(query, sources), sources))

        # Add a second distinct claim if multiple independent domains or dates/numbers exist
        if len(sources) >= 2 and len(candidate_units) == 1:
            second_src = sources[1]
            second_sent = self._extract_primary_sentence(second_src.snippet)
            if second_sent and second_sent.lower() != candidate_units[0][0].lower():
                candidate_units.append((second_sent, sources))

        for idx, (claim_text, group) in enumerate(candidate_units, start=1):
            sup_sources: list[RetrievedSourceRecord] = []
            con_sources: list[RetrievedSourceRecord] = []
            for src in group:
                if _NEGATIVE_MARKERS.search(src.snippet):
                    if _POSITIVE_MARKERS.search(src.snippet) and not _NEGATIVE_MARKERS.search(claim_text):
                        # Mixed nuance in snippet -> treat conservatively as potential disagreement/conflict check
                        con_sources.append(src)
                    else:
                        con_sources.append(src)
                else:
                    sup_sources.append(src)

            if not sup_sources and con_sources:
                sup_sources = [con_sources[0]]
                con_sources = con_sources[1:]

            # Check distinct contradicting claims across all sources when keywords diverge
            for src in sources:
                if src in sup_sources or src in con_sources:
                    continue
                if self._has_opposite_polarity(claim_text, src.snippet):
                    con_sources.append(src)

            outdated_only = all(
                (s.quality and s.quality.recency_status == RecencyStatus.OUTDATED)
                for s in (sup_sources or sources)
            ) and is_time_sensitive

            stmt_kind = self._classify_statement_kind(claim_text, sup_sources)
            unique_domains = {s.domain for s in sup_sources if s.domain}
            avg_quality = sum((s.quality.quality_score if s.quality else 0.5) for s in sup_sources) / max(1, len(sup_sources))

            if con_sources:
                status = EvidenceStatus.CONFLICTING
                confidence = min(0.55, max(0.25, avg_quality * 0.55))
                caveat = "Retrieved sources contain conflicting or qualifying claims."
            elif outdated_only:
                status = EvidenceStatus.OUTDATED
                confidence = min(0.45, max(0.20, avg_quality * 0.50))
                caveat = "Available sources appear outdated for a time-sensitive question."
            elif len(unique_domains) >= 2 and avg_quality >= 0.65:
                status = EvidenceStatus.SUPPORTED
                confidence = min(0.95, avg_quality)
                caveat = ""
            elif len(sup_sources) >= 1 and avg_quality >= 0.45:
                missing_date = is_time_sensitive and not any(s.published_at for s in sup_sources)
                single_source_overall = len({s.domain for s in sources if s.domain}) < 2 and len(sources) == 1
                status = (
                    EvidenceStatus.PARTIALLY_SUPPORTED
                    if (missing_date or single_source_overall or avg_quality < 0.60)
                    else EvidenceStatus.SUPPORTED
                )
                confidence = min(0.82, avg_quality * 0.9)
                caveat = (
                    "Verified by single source or missing explicit publication timestamp."
                    if status == EvidenceStatus.PARTIALLY_SUPPORTED
                    else ""
                )
            else:
                status = EvidenceStatus.UNVERIFIED
                confidence = min(0.45, avg_quality * 0.6)
                caveat = "Source quality or corroboration is limited."

            claims.append(
                ClaimEvidenceRecord(
                    claim_id=f"clm_{idx}",
                    claim_text=claim_text,
                    statement_kind=stmt_kind,
                    status=status,
                    confidence=confidence,
                    supporting_source_ids=tuple(s.source_id for s in sup_sources),
                    contradicting_source_ids=tuple(s.source_id for s in con_sources),
                    supporting_citation_indices=tuple(s.citation_index for s in sup_sources),
                    contradicting_citation_indices=tuple(s.citation_index for s in con_sources),
                    time_sensitive=is_time_sensitive,
                    caveat=caveat,
                )
            )

        overall = self._rollup_status(claims)
        return claims, overall

    @staticmethod
    def _extract_primary_sentence(snippet: str) -> str:
        parts = [p.strip() for p in re.split(r"(?<=[.!?])\s+", snippet.strip()) if p.strip()]
        return (parts[0] if parts else snippet.strip())[:240]

    def _best_claim_sentence(self, prompt: str, sources: list[RetrievedSourceRecord]) -> str:
        best = self._extract_primary_sentence(sources[0].snippet)
        if _DATE_OR_UNIT_PATTERN.search(best):
            return best
        for src in sources:
            cand = self._extract_primary_sentence(src.snippet)
            if _DATE_OR_UNIT_PATTERN.search(cand):
                return cand
        return best or f"Retrieved summary related to {prompt[:120]}"

    @staticmethod
    def _classify_statement_kind(claim_text: str, sources: list[RetrievedSourceRecord]) -> StatementKind:
        if _ESTIMATE_MARKERS.search(claim_text):
            return StatementKind.ESTIMATE
        if _OPINION_MARKERS.search(claim_text):
            return StatementKind.OPINION
        if len(sources) > 1:
            return StatementKind.FACT
        return StatementKind.FACT if _DATE_OR_UNIT_PATTERN.search(claim_text) else StatementKind.INTERPRETATION

    @staticmethod
    def _overlaps_topic(a: str, b: str) -> bool:
        ta = {t for t in re.findall(r"[a-z0-9]{3,}", a.lower()) if t not in {"key", "verified", "official", "for", "and"}}
        tb = set(re.findall(r"[a-z0-9]{3,}", b.lower()))
        return len(ta & tb) >= 1

    @staticmethod
    def _has_opposite_polarity(claim_text: str, candidate_text: str) -> bool:
        claim_neg = bool(_NEGATIVE_MARKERS.search(claim_text))
        cand_neg = bool(_NEGATIVE_MARKERS.search(candidate_text))
        return claim_neg != cand_neg and EvidenceAndClaimEngine._overlaps_topic(claim_text, candidate_text)

    @staticmethod
    def _rollup_status(claims: list[ClaimEvidenceRecord]) -> EvidenceStatus:
        statuses = {c.status for c in claims}
        if EvidenceStatus.CONFLICTING in statuses:
            return EvidenceStatus.CONFLICTING
        if statuses == {EvidenceStatus.OUTDATED}:
            return EvidenceStatus.OUTDATED
        if statuses == {EvidenceStatus.INSUFFICIENT_EVIDENCE}:
            return EvidenceStatus.INSUFFICIENT_EVIDENCE
        if EvidenceStatus.SUPPORTED in statuses and len(statuses) == 1:
            return EvidenceStatus.SUPPORTED
        if EvidenceStatus.PARTIALLY_SUPPORTED in statuses or EvidenceStatus.SUPPORTED in statuses:
            return EvidenceStatus.PARTIALLY_SUPPORTED
        return EvidenceStatus.UNVERIFIED
