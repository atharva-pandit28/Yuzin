"""Knowledge quality and freshness auditing (never assumes old docs are false)."""

from __future__ import annotations

import datetime as dt
import re
from typing import Dict, List, Optional

from .models import CorpusQualityReport, QualityReport

_YEAR_RE = re.compile(r"\b(19\d{2}|20[0-3]\d)\b")
_FAST_MOVING_DOMAINS = {
    "Current Affairs",
    "Cybersecurity",
    "Computer Science & Programming",
    "Medicine & Health Education",
    "Business & Economics",
}


def audit_knowledge_corpus(
    owner_id: str,
    documents: List[Dict],
    chunks_by_doc: Dict[str, List[Dict]] | None = None,
    failed_ingestion_count: int = 0,
    contradiction_count: int = 0,
    current_year: Optional[int] = None,
) -> CorpusQualityReport:
    safe_owner = (owner_id or "local_user").strip() or "local_user"
    year_now = current_year or dt.datetime.now(dt.timezone.utc).year
    chunks_map = chunks_by_doc or {}
    owner_docs = [d for d in documents if d.get("owner_id") == safe_owner]

    reports: List[QualityReport] = []
    for doc in owner_docs:
        doc_id = str(doc.get("doc_id", ""))
        title = str(doc.get("title", "")).strip()
        source = str(doc.get("source", "")).strip()
        author = str(doc.get("author", "") or "").strip()
        pub_date = str(doc.get("publication_date", "") or "").strip()
        domain = str(doc.get("domain", "")).strip()
        reliability = float(doc.get("reliability_score", 0.7))
        reliability = max(0.1, min(1.0, reliability))
        ingestion_q = max(0.0, min(1.0, float(doc.get("quality_score", 0.8))))
        is_dup = bool(doc.get("duplicate_of_doc_id"))

        missing: List[str] = []
        if not title:
            missing.append("title")
        if not source:
            missing.append("source")
        if not author:
            missing.append("author")
        if not pub_date:
            missing.append("publication_date")

        completeness = (4 - len(missing)) / 4.0

        year_match = _YEAR_RE.search(pub_date)
        pub_year = int(year_match.group(1)) if year_match else None
        age_years = max(0, year_now - pub_year) if pub_year is not None else None
        fast_moving = domain in _FAST_MOVING_DOMAINS
        needs_revalidation = (age_years is not None and fast_moving and age_years >= 3)
        reason: Optional[str] = None
        if needs_revalidation:
            reason = (
                f"Published in {pub_year} ({age_years}y ago) in fast-moving domain '{domain}'. "
                "Consider revalidating — age alone does not mean it is false."
            )
        elif not pub_date and fast_moving:
            reason = "Missing publication date in a fast-moving domain; verify recency for time-sensitive claims."

        doc_chunks = chunks_map.get(doc_id, [])
        citation_ok = bool(doc_chunks) and bool(title) and bool(source)

        overall = (reliability * 0.35) + (ingestion_q * 0.25) + (completeness * 0.20) + (0.20 if citation_ok else 0.05)
        if is_dup:
            overall -= 0.15
        overall = max(0.05, min(1.0, overall))

        reports.append(
            QualityReport(
                doc_id=doc_id,
                title=title or doc_id,
                overall_score=round(overall, 3),
                source_reliability=round(reliability, 3),
                completeness_score=round(completeness, 3),
                age_years=age_years,
                needs_revalidation=needs_revalidation or (not pub_date and fast_moving),
                revalidation_reason=reason,
                is_duplicate=is_dup,
                citation_integrity_ok=citation_ok,
                missing_metadata=missing,
            )
        )

    avg = round(sum(r.overall_score for r in reports) / len(reports), 3) if reports else 0.0
    return CorpusQualityReport(
        owner_id=safe_owner,
        evaluated_count=len(reports),
        average_quality=avg,
        duplicate_count=sum(1 for r in reports if r.is_duplicate),
        missing_metadata_count=sum(1 for r in reports if r.missing_metadata),
        stale_revalidation_count=sum(1 for r in reports if r.needs_revalidation),
        contradiction_count=contradiction_count,
        failed_ingestion_count=failed_ingestion_count,
        document_reports=reports,
    )
