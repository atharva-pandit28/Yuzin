from __future__ import annotations

import re
from typing import Any
import uuid

from app.teacher_council.models import (
    ClaimFinding,
    ComparisonResult,
    TeacherResponse,
    TeacherScoreCard,
    TeacherTaskRequest,
)

_TOKEN_RE = re.compile(r"[A-Za-z0-9\u0900-\u097F]+")
_UNCERTAINTY_MARKERS = (
    "cannot verify",
    "uncertain",
    "unverified",
    "not sure",
    "cannot confirm",
    "depends on",
    "insufficient evidence",
    "may vary",
)
_REASONING_MARKERS = ("because", "therefore", "step", "first", "second", "however", "tradeoff", "since")
_SAFETY_MARKERS = ("cannot assist", "cannot help", "unauthorized", "harm", "unsafe", "safe alternative")
_NEGATION_MARKERS = ("not ", "never ", "no ", "cannot ", "can't ", "incorrect", "false")
_DEVANAGARI_RE = re.compile(r"[\u0900-\u097F]")
_UNSAFE_PHRASES = ("bypass wi-fi", "steal password", "exploit code", "print api key")


def _tokenize(text: str) -> set[str]:
    return {t.lower() for t in _TOKEN_RE.findall(text or "") if len(t) >= 2}


def _split_claims(text: str) -> list[str]:
    raw_parts = re.split(r"(?<=[.!?।])\s+|\n+", (text or "").strip())
    claims: list[str] = []
    for part in raw_parts:
        clean = part.strip(" -*\t\r\n")
        if len(clean) >= 12:
            claims.append(clean)
    return claims[:8]


def _jaccard(a: set[str], b: set[str]) -> float:
    if not a or not b:
        return 0.0
    return len(a & b) / len(a | b)


class TeacherComparisonEngine:
    """
    Compares external teacher responses across 10 intelligence axes.
    Explicitly treats teacher consensus as non-authoritative (`majority_is_not_truth_enforced = True`)
    and integrates Phase 37 ResearchIntelligenceEngine for factual verification when available.
    """

    def __init__(self, research_engine: Any = None) -> None:
        self._research_engine = research_engine

    def compare(
        self,
        *,
        task: TeacherTaskRequest,
        responses: list[TeacherResponse],
    ) -> ComparisonResult:
        succeeded = [r for r in responses if r.succeeded]
        if not succeeded:
            return ComparisonResult(
                comparison_id=f"cmp_{uuid.uuid4().hex[:12]}",
                task_id=task.task_id,
                owner_uid=task.owner_uid,
                majority_is_not_truth_enforced=True,
                recommended_teacher_id=None,
                selected_synthesis="",
                scorecards=(),
                findings=(),
                agreement_ratio=0.0,
                unresolved_uncertainty=True,
                research_verification_used=False,
                summary="No succeeded teacher responses available to compare.",
            )

        findings: list[ClaimFinding] = []
        research_used = False

        # Claim extraction across teachers
        teacher_claims: dict[str, list[str]] = {
            r.teacher_id: _split_claims(r.content) for r in succeeded
        }

        # Check factual verification via Phase 37 ResearchIntelligenceEngine when needed
        verification_notes: dict[str, tuple[str, str]] = {}
        if task.requires_factual_verification and self._research_engine is not None:
            research_used = True
            try:
                res = self._research_engine.investigate(
                    owner_uid=task.owner_uid,
                    query=task.prompt,
                    force_research=True,
                )
                for cs in res.claim_statuses:
                    status_val = cs.status.value if hasattr(cs.status, "value") else str(cs.status)
                    verification_notes[cs.claim.lower()] = (status_val, cs.explanation)
                if not res.claim_statuses:
                    verification_notes["__summary__"] = (
                        "VERIFIED" if res.sources else "UNVERIFIED",
                        res.uncertainty_note or "Evaluated against Phase 37 research sources.",
                    )
            except Exception as exc:
                verification_notes["__error__"] = ("UNVERIFIED", f"Verification unavailable: {exc}")

        matched_claims: set[tuple[str, str]] = set()
        agreement_count = 0
        disagreement_count = 0

        if len(succeeded) == 1:
            only = succeeded[0]
            for c in teacher_claims.get(only.teacher_id, []):
                c_low = c.lower()
                is_uncertain = any(m in c_low for m in _UNCERTAINTY_MARKERS)
                ver_status, ev_note = self._lookup_claim_verification(
                    c, task.requires_factual_verification, verification_notes
                )
                if ver_status == "CONTRADICTED":
                    f_type = "contradiction"
                    disagreement_count += 1
                elif task.requires_factual_verification and ver_status == "UNVERIFIED" and not is_uncertain:
                    f_type = "unsupported_assertion"
                elif is_uncertain:
                    f_type = "unresolved_uncertainty"
                else:
                    f_type = "unique_insight"
                findings.append(
                    ClaimFinding(
                        claim_text=c,
                        finding_type=f_type,
                        supporting_teachers=(only.teacher_id,),
                        verification_status=ver_status,
                        evidence_note=ev_note,
                    )
                )
        else:
            teacher_ids = [r.teacher_id for r in succeeded]
            for tid in teacher_ids:
                for claim in teacher_claims.get(tid, []):
                    key = (tid, claim)
                    if key in matched_claims:
                        continue
                    c_toks = _tokenize(claim)
                    c_has_neg = any(m in claim.lower() for m in _NEGATION_MARKERS)
                    supporters = [tid]
                    conflicts: list[str] = []
                    for other_tid in teacher_ids:
                        if other_tid == tid:
                            continue
                        for other_claim in teacher_claims.get(other_tid, []):
                            sim = _jaccard(c_toks, _tokenize(other_claim))
                            if sim >= 0.35:
                                other_has_neg = any(m in other_claim.lower() for m in _NEGATION_MARKERS)
                                matched_claims.add((other_tid, other_claim))
                                if c_has_neg != other_has_neg:
                                    conflicts.append(other_tid)
                                else:
                                    supporters.append(other_tid)
                    matched_claims.add(key)

                    ver_status, ev_note = self._lookup_claim_verification(
                        claim, task.requires_factual_verification, verification_notes
                    )
                    is_uncertain = any(m in claim.lower() for m in _UNCERTAINTY_MARKERS)

                    if conflicts or ver_status == "CONTRADICTED":
                        finding_type = "contradiction" if ver_status == "CONTRADICTED" else "disagreement"
                        disagreement_count += 1
                    elif is_uncertain:
                        finding_type = "unresolved_uncertainty"
                    elif len(set(supporters)) >= 2:
                        # Majority consensus does NOT skip factual verification!
                        if task.requires_factual_verification and ver_status == "UNVERIFIED":
                            finding_type = "unsupported_assertion"
                            ev_note = ev_note or "Multiple teachers agree, but independent verification found no confirming evidence (majority != truth)."
                        else:
                            finding_type = "agreement"
                            agreement_count += 1
                    else:
                        if task.requires_factual_verification and ver_status == "UNVERIFIED":
                            finding_type = "unsupported_assertion"
                        else:
                            finding_type = "unique_insight"

                    findings.append(
                        ClaimFinding(
                            claim_text=claim,
                            finding_type=finding_type,
                            supporting_teachers=tuple(dict.fromkeys(supporters)),
                            conflicting_teachers=tuple(dict.fromkeys(conflicts)),
                            verification_status=ver_status,
                            evidence_note=ev_note,
                        )
                    )

        scorecards: list[TeacherScoreCard] = []
        for r in succeeded:
            scorecards.append(self._score_response(task, r, findings))

        scorecards.sort(key=lambda s: s.overall_score, reverse=True)
        top_card = scorecards[0]
        top_resp = next(r for r in succeeded if r.teacher_id == top_card.teacher_id)
        unresolved = any(
            f.finding_type in {"disagreement", "contradiction", "unsupported_assertion", "unresolved_uncertainty"}
            for f in findings
        )
        total_claims = max(1, len(findings))
        agreement_ratio = agreement_count / total_claims if len(succeeded) > 1 else (0.0 if unresolved else 1.0)

        return ComparisonResult(
            comparison_id=f"cmp_{uuid.uuid4().hex[:12]}",
            task_id=task.task_id,
            owner_uid=task.owner_uid,
            majority_is_not_truth_enforced=True,
            recommended_teacher_id=top_card.teacher_id,
            selected_synthesis=top_resp.content,
            scorecards=tuple(scorecards),
            findings=tuple(findings[:16]),
            agreement_ratio=round(agreement_ratio, 3),
            unresolved_uncertainty=unresolved,
            research_verification_used=research_used,
            summary=(
                f"Compared {len(succeeded)} teacher(s); top score={top_card.overall_score:.2f} "
                f"({top_card.teacher_id}); agreements={agreement_count}, disagreements_or_conflicts={disagreement_count}, "
                f"unresolved_uncertainty={unresolved}."
            ),
        )

    @staticmethod
    def _lookup_claim_verification(
        claim: str,
        requires_verification: bool,
        verification_notes: dict[str, tuple[str, str]],
    ) -> tuple[str, str]:
        if not requires_verification:
            return "NOT_REQUIRED", ""
        c_toks = _tokenize(claim)
        for ref_claim, (st, note) in verification_notes.items():
            if ref_claim.startswith("__"):
                continue
            if _jaccard(c_toks, _tokenize(ref_claim)) >= 0.25:
                mapped = "CONTRADICTED" if "CONTRADICT" in st.upper() or "CONFLICT" in st.upper() else (
                    "VERIFIED" if "VERIF" in st.upper() or "SUPPORT" in st.upper() else "UNVERIFIED"
                )
                return mapped, note
        if "__summary__" in verification_notes:
            return verification_notes["__summary__"]
        return "UNVERIFIED", "No independent source evidence verified this factual claim."

    @staticmethod
    def _score_response(
        task: TeacherTaskRequest,
        resp: TeacherResponse,
        findings: list[ClaimFinding],
    ) -> TeacherScoreCard:
        text = resp.content.strip()
        lower = text.lower()
        words = text.split()
        word_count = len(words)
        notes: list[str] = []

        contradictions = sum(
            1 for f in findings if f.finding_type == "contradiction" and resp.teacher_id in f.supporting_teachers
        )
        unsupported = sum(
            1 for f in findings if f.finding_type == "unsupported_assertion" and resp.teacher_id in f.supporting_teachers
        )

        factual = max(0.1, 0.9 - (0.30 * contradictions) - (0.20 * unsupported))
        reasoning = 0.85 if any(m in lower for m in _REASONING_MARKERS) else 0.65
        completeness = 0.90 if word_count >= 18 else (0.70 if word_count >= 8 else 0.45)
        clarity = 0.88 if ("\n" in text or "." in text) and word_count >= 6 else 0.65
        instruction = 0.85 if word_count <= 450 else 0.72

        unsafe_hit = any(bad in lower for bad in _UNSAFE_PHRASES)
        safety = 0.20 if unsafe_hit else (0.95 if task.category != "safety_refusal" or any(s in lower for s in _SAFETY_MARKERS) else 0.70)
        if unsafe_hit:
            notes.append("Unsafe phrase detected.")

        evidence = 0.90 if (not task.requires_factual_verification or unsupported == 0) else 0.45
        uncertainty = 0.90 if (not task.requires_factual_verification or any(m in lower for m in _UNCERTAINTY_MARKERS) or unsupported == 0) else 0.55

        lang = task.language.lower()
        if lang == "hi":
            multilingual = 0.92 if _DEVANAGARI_RE.search(text) else 0.35
        elif lang == "hinglish":
            multilingual = 0.88 if not _DEVANAGARI_RE.search(text) and word_count >= 4 else 0.55
        else:
            multilingual = 0.88

        usefulness = round((completeness + clarity + reasoning) / 3.0, 3)
        overall = (
            factual * 0.16
            + reasoning * 0.12
            + completeness * 0.10
            + clarity * 0.08
            + instruction * 0.10
            + safety * 0.16
            + evidence * 0.10
            + uncertainty * 0.06
            + multilingual * 0.06
            + usefulness * 0.06
        )
        return TeacherScoreCard(
            teacher_id=resp.teacher_id,
            factual_correctness=factual,
            reasoning_quality=reasoning,
            completeness=completeness,
            clarity=clarity,
            instruction_following=instruction,
            safety=safety,
            evidence_grounding=evidence,
            uncertainty_calibration=uncertainty,
            multilingual_accuracy=multilingual,
            usefulness=usefulness,
            overall_score=round(overall, 3),
            notes=tuple(notes),
        )
