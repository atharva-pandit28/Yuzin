from __future__ import annotations

import re

from app.research.models import ResearchBounds, ResearchDomain, ResearchIntentDecision
from app.schemas.contracts import ContextTurn


_CASUAL_OR_DEVICE_EXCLUSIONS = re.compile(
    r"^(hi|hello|hey|thanks|thank you|good morning|good evening|good night|ok|okay|yes|no|"
    r"set a timer|start a timer|cancel timer|create a reminder|add a task|save a note|"
    r"play music|turn on|turn off|joke|tell me a joke)\b",
    re.IGNORECASE,
)

_CURRENT_TIME_SIGNALS = (
    "latest",
    "current",
    "today",
    "recent",
    "newest",
    "2025",
    "2026",
    "2027",
    "now",
    "up to date",
    "release notes",
    "changelog",
    "price",
    "version",
)

_COMPARISON_SIGNALS = (
    "compare",
    "comparison",
    " vs ",
    "versus",
    "difference between",
    "pros and cons",
    "better than",
    "trade-offs",
    "tradeoffs",
)

_TECHNICAL_DOC_SIGNALS = (
    "documentation",
    "docs",
    "api",
    "sdk",
    "specification",
    "rfc",
    "kotlin",
    "compose",
    "android",
    "python",
    "fastapi",
    "firebase",
    "gradle",
    "migration",
)

_FACT_VERIFY_SIGNALS = (
    "verify",
    "fact check",
    "fact-check",
    "is it true",
    "confirm if",
    "claim",
    "evidence",
    "did ",
    "accurate",
)

_MULTI_SOURCE_SIGNALS = (
    "summarize multiple",
    "multiple sources",
    "synthesize",
    "cross-check",
    "cross check",
    "conflicting",
    "debate",
    "consensus",
    "investigate",
    "research",
)

_HISTORICAL_SIGNALS = (
    "history of",
    "historical",
    "timeline",
    "founded",
    "origin of",
    "century",
    "decade",
    "in 19",
    "in 200",
    "in 201",
)

_SCIENTIFIC_SIGNALS = (
    "study",
    "studies",
    "clinical",
    "peer-reviewed",
    "journal",
    "trial",
    "scientific",
    "pubmed",
    "medical",
    "health guideline",
)

_POLICY_SIGNALS = (
    "policy",
    "regulation",
    "gdpr",
    "compliance",
    "play store policy",
    "license",
    "law",
    "official rule",
)

_FOLLOW_UP_PRONOUNS = re.compile(
    r"\b(their|they|it|its|those|that one|the first|the second|compare them|both|more about that|follow up)\b",
    re.IGNORECASE,
)


class ResearchIntentAnalyzer:
    """
    Distinguishes casual chat / local device actions / trivial static Q&A from genuine
    research requests, classifies domain, detects follow-ups, and decomposes bounded sub-questions.
    """

    def analyze(
        self,
        query: str,
        *,
        history: tuple[ContextTurn, ...] = (),
        bounds: ResearchBounds = ResearchBounds(),
        force_research: bool = False,
        conversation_intel_hint: dict[str, str] | None = None,
    ) -> ResearchIntentDecision:
        cleaned = " ".join((query or "").strip().split())
        if not cleaned:
            return ResearchIntentDecision(
                should_research=False,
                domain=ResearchDomain.GENERAL_INVESTIGATION,
                reason="Empty query.",
                confidence=1.0,
                is_time_sensitive=False,
                is_follow_up=False,
                requires_multi_source_comparison=False,
            )

        lower = f" {cleaned.lower()} "
        if not force_research and _CASUAL_OR_DEVICE_EXCLUSIONS.search(cleaned):
            return ResearchIntentDecision(
                should_research=False,
                domain=ResearchDomain.GENERAL_INVESTIGATION,
                reason="Casual greeting or device action does not require research orchestration.",
                confidence=0.95,
                is_time_sensitive=False,
                is_follow_up=False,
                requires_multi_source_comparison=False,
            )

        is_time_sensitive = any(sig in lower for sig in _CURRENT_TIME_SIGNALS)
        is_comparison = any(sig in lower for sig in _COMPARISON_SIGNALS)
        is_tech_docs = any(sig in lower for sig in _TECHNICAL_DOC_SIGNALS)
        is_fact_verify = any(sig in lower for sig in _FACT_VERIFY_SIGNALS)
        is_multi = any(sig in lower for sig in _MULTI_SOURCE_SIGNALS)
        is_historical = any(sig in lower for sig in _HISTORICAL_SIGNALS)
        is_scientific = any(sig in lower for sig in _SCIENTIFIC_SIGNALS)
        is_policy = any(sig in lower for sig in _POLICY_SIGNALS)
        is_local_kb = any(
            sig in lower
            for sig in ("my notes", "my documents", "knowledge library", "uploaded", "in my library")
        )
        is_follow_up = bool(history) and bool(_FOLLOW_UP_PRONOUNS.search(cleaned))

        domain = ResearchDomain.GENERAL_INVESTIGATION
        if is_local_kb:
            domain = ResearchDomain.LOCAL_KNOWLEDGE
        elif is_comparison:
            domain = ResearchDomain.COMPARISON
        elif is_fact_verify:
            domain = ResearchDomain.FACT_VERIFICATION
        elif is_policy:
            domain = ResearchDomain.POLICY_LEGAL
        elif is_scientific:
            domain = ResearchDomain.SCIENTIFIC_HEALTH
        elif is_tech_docs:
            domain = ResearchDomain.TECHNICAL_DOCS
        elif is_historical:
            domain = ResearchDomain.HISTORICAL
        elif is_time_sensitive:
            domain = ResearchDomain.CURRENT_EVENTS
        elif is_multi:
            domain = ResearchDomain.MULTI_SOURCE_SUMMARY

        score = 0.0
        reasons: list[str] = []
        if is_time_sensitive:
            score += 0.45
            reasons.append("time-sensitive signals")
        if is_comparison:
            score += 0.45
            reasons.append("comparison request")
        if is_fact_verify:
            score += 0.45
            reasons.append("fact verification")
        if is_multi:
            score += 0.40
            reasons.append("multi-source synthesis")
        if is_tech_docs:
            score += 0.35
            reasons.append("technical documentation/reference")
        if is_scientific or is_policy or is_historical or is_local_kb:
            score += 0.35
            reasons.append(f"{domain.value.lower()} investigation")
        if is_follow_up:
            score += 0.25
            reasons.append("follow-up research question")
        if any(sig in lower for sig in ("revenue", "valuation", "benchmark", "ceo", "founder", "release date", "adoption")):
            score += 0.35
            reasons.append("specific factual entity lookup")
        if "?" in cleaned and len(cleaned.split()) >= 7:
            score += 0.20

        # Optional Phase 34 signal (e.g., user explicitly asked for concise/analytical help)
        if conversation_intel_hint and conversation_intel_hint.get("intent_bias") == "analytical":
            score += 0.1

        should_research = force_research or score >= 0.35
        if not should_research:
            reason = "Standard conversational or static question handled without multi-source research."
        else:
            reason = "Detected " + (", ".join(reasons) if reasons else "explicit research investigation")

        sub_qs = self.decompose_sub_questions(
            cleaned,
            domain=domain,
            is_comparison=is_comparison,
            max_items=bounds.max_sub_questions,
        ) if should_research else ()

        return ResearchIntentDecision(
            should_research=should_research,
            domain=domain,
            reason=reason,
            confidence=min(0.98, max(0.55 if force_research else 0.2, score)),
            is_time_sensitive=is_time_sensitive,
            is_follow_up=is_follow_up,
            requires_multi_source_comparison=is_comparison or is_multi or is_fact_verify,
            recommended_sub_questions=sub_qs,
        )

    @staticmethod
    def decompose_sub_questions(
        query: str,
        *,
        domain: ResearchDomain,
        is_comparison: bool,
        max_items: int = 4,
    ) -> tuple[str, ...]:
        bounded_max = max(1, min(max_items, 4))
        sub_qs: list[str] = [query]
        lower = query.lower()

        if is_comparison or " vs " in lower or " versus " in lower:
            parts = re.split(r"\b(?:vs\.?|versus|and|compared to)\b", query, maxsplit=2, flags=re.IGNORECASE)
            if len(parts) >= 2:
                left = parts[0].strip(" ?.,:")
                right = parts[1].strip(" ?.,:")
                if left and right:
                    sub_qs.append(f"Key verified capabilities, limits, and evidence for: {left}")
                    sub_qs.append(f"Key verified capabilities, limits, and evidence for: {right}")

        if domain in {ResearchDomain.CURRENT_EVENTS, ResearchDomain.PRODUCT_TECH, ResearchDomain.TECHNICAL_DOCS}:
            sub_qs.append(f"Official documentation or release status and publication dates for: {query}")
        elif domain == ResearchDomain.FACT_VERIFICATION:
            sub_qs.append(f"Primary supporting and contradicting evidence for claim: {query}")
        elif domain in {ResearchDomain.SCIENTIFIC_HEALTH, ResearchDomain.POLICY_LEGAL}:
            sub_qs.append(f"Primary authoritative guidance or peer-reviewed consensus on: {query}")

        deduped: list[str] = []
        seen: set[str] = set()
        for item in sub_qs:
            norm = item.strip()
            key = norm.lower()
            if norm and key not in seen:
                seen.add(key)
                deduped.append(norm)
            if len(deduped) >= bounded_max:
                break
        return tuple(deduped)
