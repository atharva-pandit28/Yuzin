from __future__ import annotations

import re

from app.research.models import (
    ClaimEvidenceRecord,
    EvidenceStatus,
    RetrievedSourceRecord,
    StatementKind,
)


_CITATION_TOKEN_RE = re.compile(r"\[(\d+)\]")


class GroundedAnswerSynthesizer:
    """
    Produces concise, balanced, citation-grounded answers using ONLY retrieved and verified sources.
    Strictly enforces citation integrity (never permits citation indices outside verified sources).
    """

    def synthesize(
        self,
        *,
        query: str,
        sources: list[RetrievedSourceRecord],
        claims: list[ClaimEvidenceRecord],
        overall_status: EvidenceStatus,
        unavailable_adapters: list[str],
        partial_warnings: list[str],
    ) -> tuple[str, float]:
        if not sources or overall_status == EvidenceStatus.INSUFFICIENT_EVIDENCE:
            adapter_note = (
                f" Unavailable adapters: {', '.join(unavailable_adapters)}."
                if unavailable_adapters
                else ""
            )
            answer = (
                f"I could not verify sufficient source-backed evidence for \"{query}\" using currently configured "
                f"retrieval adapters.{adapter_note} No live web claims or URLs were invented."
            )
            return answer, 0.0

        valid_indices = {s.citation_index for s in sources}
        lines: list[str] = []

        if overall_status == EvidenceStatus.CONFLICTING:
            lines.append("Available sources disagree or include important caveats:")
        elif overall_status == EvidenceStatus.OUTDATED:
            lines.append("Available sources appear outdated for a time-sensitive query:")
        elif overall_status == EvidenceStatus.PARTIALLY_SUPPORTED:
            lines.append("Findings are partially verified across available sources:")
        else:
            lines.append("Verified findings from retrieved sources:")

        grounded_claims = 0
        for claim in claims:
            sup_cites = [idx for idx in claim.supporting_citation_indices if idx in valid_indices]
            con_cites = [idx for idx in claim.contradicting_citation_indices if idx in valid_indices]
            cite_tags = " ".join(f"[{idx}]" for idx in sup_cites)
            if sup_cites:
                grounded_claims += 1
            kind_prefix = {
                StatementKind.FACT: "",
                StatementKind.INTERPRETATION: "(Interpretation) ",
                StatementKind.ESTIMATE: "(Estimate) ",
                StatementKind.OPINION: "(Perspective) ",
            }[claim.statement_kind]
            line = f"- {kind_prefix}{claim.claim_text} {cite_tags}".strip()
            if con_cites:
                con_tags = " ".join(f"[{idx}]" for idx in con_cites)
                line += f" (Counter-evidence/caveat in {con_tags})"
            elif claim.caveat:
                line += f" ({claim.caveat})"
            lines.append(line)

        if partial_warnings:
            lines.append(f"Retrieval limitations: {'; '.join(partial_warnings[:3])}.")
        if unavailable_adapters:
            lines.append(f"Unconfigured/offline adapters not queried: {', '.join(unavailable_adapters)}.")

        lines.append("")
        lines.append("Sources:")
        for src in sources:
            date_note = f"Published {src.published_at}" if src.published_at else "Publication date unavailable"
            tier_label = src.quality.authority_tier.value if src.quality else "UNRATED"
            ref = src.url or f"user://{src.source_id}"
            lines.append(f"[{src.citation_index}] {src.title} ({tier_label}, {date_note}) — {ref}")

        rendered = self._strip_invalid_citations("\n".join(lines), valid_indices)
        coverage = grounded_claims / max(1, len(claims))
        return rendered, round(coverage, 3)

    @staticmethod
    def _strip_invalid_citations(text: str, valid_indices: set[int]) -> str:
        def _repl(match: re.Match[str]) -> str:
            idx = int(match.group(1))
            return match.group(0) if idx in valid_indices else ""

        return _CITATION_TOKEN_RE.sub(_repl, text)
