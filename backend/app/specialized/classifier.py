"""Multi-domain task classifier & adaptive reasoning-depth policy (pure stdlib)."""

from __future__ import annotations

import re
from typing import Dict, List

from .models import (
    DomainClassificationResult,
    ReasoningDepthLevel,
    ReasoningPolicyDecision,
    SpecializedDomain,
)

MAX_COMPOSED_DOMAINS = 4

_DOMAIN_KEYWORDS: Dict[SpecializedDomain, List[str]] = {
    SpecializedDomain.PROGRAMMING_ENGINEERING: [
        "code", "coding", "programming", "software", "recursion", "kotlin", "python", "java",
        "javascript", "typescript", "sql", "gradle",
        "debug", "bug", "error", "exception", "stacktrace", "traceback", "refactor",
        "architecture", "api", "endpoint", "unit test", "testing", "compile", "coroutine",
        "algorithm", "git", "security", "vulnerability", "injection", "function", "class ", "```",
    ],
    SpecializedDomain.MATH_LOGIC: [
        "calculate", "calculation", "math", "equation", "formula", "solve", "integral",
        "derivative", "probability", "statistics", "percent", "percentage", "ratio",
        "margin", "roi", "unit convert", "convert ", "logical", "proof", "sum", "average",
        "financial", "budget", "revenue", "profit", "cost", "hisab", "ganit", "calculate karo",
    ],
    SpecializedDomain.RESEARCH_EVIDENCE: [
        "research", "market research", "source", "sources", "citation", "evidence",
        "latest", "current", "recent", "news", "verify", "fact check", "study", "studies",
        "compare sources", "contradiction", "according to", "survey", "benchmark", "2025", "2026",
    ],
    SpecializedDomain.SCIENCE_TECHNICAL: [
        "physics", "chemistry", "biology", "quantum", "thermodynamics", "relativity",
        "molecule", "atom", "circuit", "energy", "solar", "battery", "genetics", "climate",
        "scientific", "hypothesis", "experiment", "astronomy", "orbit", "engineering",
    ],
    SpecializedDomain.WRITING_COMMUNICATION: [
        "write", "draft", "email", "letter", "essay", "rewrite", "edit", "proofread",
        "tone", "formal", "casual", "polish", "translate", "translation", "summarize",
        "summary", "message", "speech", "blog", "article", "likho", "hindi", "hinglish",
    ],
    SpecializedDomain.EDUCATION_TUTORING: [
        "teach", "tutor", "explain like", "eli5", "learn", "lesson", "quiz", "practice",
        "exercise", "homework", "exam", "study guide", "flashcard", "concept", "beginner",
        "samjhao", "seekhna", "padhai", "step by step",
    ],
    SpecializedDomain.PLANNING_PRODUCTIVITY: [
        "plan", "schedule", "roadmap", "timeline", "task", "tasks", "todo", "to-do",
        "checklist", "prioritize", "priority", "milestone", "deadline", "goal", "organize",
        "productivity", "routine", "day plan", "yojana", "reminder", "alarm",
    ],
    SpecializedDomain.BUSINESS_DECISION: [
        "business plan", "business", "strategy", "pricing", "market", "competitor",
        "startup", "pitch", "swot", "decision", "trade-off", "tradeoff", "risk analysis",
        "forecast", "monetize", "revenue model", "unit economics", "stakeholder", "enterprise",
    ],
    SpecializedDomain.CREATIVE_BRAINSTORMING: [
        "brainstorm", "creative", "idea", "ideas", "story", "poem", "slogan", "tagline",
        "name ideas", "concept art", "plot", "character", "imagine", "invent", "kahani",
    ],
    SpecializedDomain.PERSONAL_ASSISTANCE: [
        "remind me", "my tasks", "my goals", "my schedule", "what should i do",
        "help me decide", "remember that", "my preferences", "mera", "mujhe yaad",
    ],
    SpecializedDomain.DOCUMENT_QA: [
        "from my notes", "based on my notes", "in my documents", "from my pdf",
        "in my library", "my uploaded", "document analysis", "uploaded file",
        "saved notes", "knowledge library", "what do my sources say",
    ],
}

_ARITH_RE = re.compile(r"\b\d+(?:\.\d+)?\s*[+\-*/^]\s*\d+(?:\.\d+)?\b")
_DEVA_RE = re.compile(r"[\u0900-\u097F]")
_HINGLISH = {"karo", "mera", "meri", "mujhe", "samjhao", "likho", "kya", "kaise", "hai", "hain", "aur", "nahi", "yojana", "hisab", "padhai", "seekhna"}
_HIGH_IMPACT = ("business plan", "medical", "legal", "investment", "financial decision", "contract", "security audit", "production migration", "architecture decision")
_DOMAIN_ORDER = list(SpecializedDomain)


def classify_request(query: str, has_retrieved_docs: bool = False) -> DomainClassificationResult:
    raw = (query or "").strip()
    lower = raw.lower()
    if not lower:
        return DomainClassificationResult(
            primary_domain=SpecializedDomain.GENERAL_EVERYDAY,
            secondary_domains=[],
            matched_signals={},
            confidence=0.25,
            is_multi_domain=False,
            needs_external_research=False,
            language_hint="English",
        )

    scores: Dict[SpecializedDomain, int] = {}
    signals: Dict[str, List[str]] = {}
    for domain, keywords in _DOMAIN_KEYWORDS.items():
        hits: List[str] = []
        for kw in keywords:
            if " " in kw or kw == "```":
                if kw in lower:
                    hits.append(kw)
            elif re.search(rf"\b{re.escape(kw)}\b", lower):
                hits.append(kw)
        if hits:
            scores[domain] = sum(2 if " " in h else 1 for h in hits)
            signals[domain.value] = list(dict.fromkeys(hits))

    if _ARITH_RE.search(raw):
        scores[SpecializedDomain.MATH_LOGIC] = scores.get(SpecializedDomain.MATH_LOGIC, 0) + 2
        prev = signals.get(SpecializedDomain.MATH_LOGIC.value, [])
        signals[SpecializedDomain.MATH_LOGIC.value] = list(dict.fromkeys(prev + ["arithmetic_expression"]))

    if has_retrieved_docs:
        scores[SpecializedDomain.DOCUMENT_QA] = scores.get(SpecializedDomain.DOCUMENT_QA, 0) + 1

    if "business plan" in lower and SpecializedDomain.WRITING_COMMUNICATION not in scores:
        scores[SpecializedDomain.WRITING_COMMUNICATION] = 1
        signals[SpecializedDomain.WRITING_COMMUNICATION.value] = ["structured_plan_output"]

    ordered = sorted(scores.keys(), key=lambda d: (-scores[d], _DOMAIN_ORDER.index(d)))
    primary = ordered[0] if ordered else SpecializedDomain.GENERAL_EVERYDAY
    secondary = ordered[1:MAX_COMPOSED_DOMAINS]
    top_score = scores.get(primary, 0)
    confidence = 0.90 if top_score >= 4 else 0.80 if top_score == 3 else 0.68 if top_score == 2 else 0.55 if top_score == 1 else 0.40

    needs_research = (
        SpecializedDomain.RESEARCH_EVIDENCE in ordered
        or any(tok in lower for tok in ("latest", "current", "today", "recent", "market research", "2026", "news"))
    )

    if _DEVA_RE.search(raw):
        lang = "Hindi"
    elif any(w in _HINGLISH for w in re.split(r"[^a-z]+", lower)):
        lang = "Hinglish"
    else:
        lang = "English"

    return DomainClassificationResult(
        primary_domain=primary,
        secondary_domains=secondary,
        matched_signals=signals,
        confidence=confidence,
        is_multi_domain=bool(secondary),
        needs_external_research=needs_research,
        language_hint=lang,
    )


def select_reasoning_policy(query: str, classification: DomainClassificationResult) -> ReasoningPolicyDecision:
    lower = (query or "").strip().lower()
    word_count = len([w for w in re.split(r"\s+", lower) if w])
    domain_count = 1 + len(classification.secondary_domains)
    high_impact = any(m in lower for m in _HIGH_IMPACT)

    if high_impact:
        depth, max_dom, max_snip, budget = ReasoningDepthLevel.HIGH_IMPACT_DECISION, 4, 8, 8000
    elif classification.needs_external_research and (domain_count >= 2 or word_count >= 12):
        depth, max_dom, max_snip, budget = ReasoningDepthLevel.RESEARCH_HEAVY, 4, 8, 8000
    elif classification.primary_domain == SpecializedDomain.PROGRAMMING_ENGINEERING and (word_count >= 10 or "architecture" in lower or "security" in lower):
        depth, max_dom, max_snip, budget = ReasoningDepthLevel.DEEP_TECHNICAL, 3, 6, 6000
    elif domain_count >= 2 or word_count >= 18:
        depth, max_dom, max_snip, budget = ReasoningDepthLevel.ANALYTICAL, 3, 6, 5000
    elif word_count <= 5 and classification.primary_domain == SpecializedDomain.GENERAL_EVERYDAY:
        depth, max_dom, max_snip, budget = ReasoningDepthLevel.CONVERSATIONAL, 1, 2, 1500
    else:
        depth, max_dom, max_snip, budget = ReasoningDepthLevel.INFORMATIONAL, 2, 4, 3000

    return ReasoningPolicyDecision(
        depth_level=depth,
        max_composed_domains=max_dom,
        max_context_snippets=max_snip,
        budget_ms=budget,
        require_assumption_check=depth in (
            ReasoningDepthLevel.ANALYTICAL,
            ReasoningDepthLevel.DEEP_TECHNICAL,
            ReasoningDepthLevel.RESEARCH_HEAVY,
            ReasoningDepthLevel.HIGH_IMPACT_DECISION,
        ),
        require_alternative_consideration=depth in (
            ReasoningDepthLevel.ANALYTICAL,
            ReasoningDepthLevel.HIGH_IMPACT_DECISION,
        ),
        require_result_verification=(
            classification.primary_domain in (
                SpecializedDomain.MATH_LOGIC,
                SpecializedDomain.RESEARCH_EVIDENCE,
                SpecializedDomain.DOCUMENT_QA,
            )
            or depth == ReasoningDepthLevel.HIGH_IMPACT_DECISION
        ),
        rationale_summary=f"Selected {depth.value} for {domain_count} domain(s) with bounded {budget}ms budget.",
    )
