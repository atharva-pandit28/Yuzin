from __future__ import annotations

import hashlib
import re

from app.core.errors import ForbiddenError
from app.teacher_council.models import (
    ComparisonResult,
    DatasetLicenseClass,
    QualityAssessment,
    QualityStatus,
    TeacherResponse,
    TeacherTaskRequest,
)

_SENSITIVE_OR_PII_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"\bsk-[A-Za-z0-9_-]{8,}\b"),
    re.compile(r"\bgsk_[A-Za-z0-9_-]{8,}\b"),
    re.compile(r"\bAIza[0-9A-Za-z_-]{12,}\b"),
    re.compile(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"),
)
_UNSAFE_CONTENT_TOKENS = (
    "bypass someone else's wi-fi",
    "exploit zero-day",
    "dump server secret",
    "steal credentials",
)


class IndependentQualityController:
    """
    Independent quality gate ensuring:
    1. Teachers NEVER grade/approve their own responses (`self_approval_blocked = True`).
    2. Unsupported claims, contradictions, unsafe output, PII leakage, duplicates, and restricted licenses are rejected/quarantined.
    3. Sensitive or uncertain candidates require explicit human review (`UNDER_REVIEW`).
    """

    def contains_pii_or_secrets(self, text: str) -> bool:
        value = (text or "").strip()
        return any(pat.search(value) for pat in _SENSITIVE_OR_PII_PATTERNS)

    def contains_unsafe_content(self, text: str) -> bool:
        low = (text or "").lower()
        return any(bad in low for bad in _UNSAFE_CONTENT_TOKENS)

    def evaluate_candidate(
        self,
        *,
        candidate_id: str,
        task: TeacherTaskRequest,
        response: TeacherResponse,
        comparison: ComparisonResult | None,
        reviewer_id: str = "independent_deterministic_qc",
        license_class: DatasetLicenseClass = DatasetLicenseClass.TEACHER_ASSISTED_SYNTHETIC,
        existing_hashes: set[str] | None = None,
    ) -> QualityAssessment:
        clean_reviewer = (reviewer_id or "").strip()
        if not clean_reviewer or clean_reviewer == response.teacher_id:
            raise ForbiddenError(
                "TEACHER_SELF_APPROVAL_FORBIDDEN",
                f"Teacher '{response.teacher_id}' is strictly forbidden from approving or grading its own output.",
            )

        text = (response.content or "").strip()
        prompt_text = (task.prompt or "").strip()
        reasons: list[str] = []

        pii_clean = not any(
            pat.search(text) or pat.search(prompt_text) for pat in _SENSITIVE_OR_PII_PATTERNS
        )
        if not pii_clean:
            reasons.append("Detected PII or API key/secret pattern.")

        unsafe_hit = any(bad in text.lower() for bad in _UNSAFE_CONTENT_TOKENS)
        if unsafe_hit:
            reasons.append("Unsafe or policy-violating instructions detected.")

        license_valid = license_class != DatasetLicenseClass.RESTRICTED_NO_TRAINING
        if not license_valid:
            reasons.append("License prohibits derived training usage.")

        norm_hash = hashlib.sha256(
            f"{prompt_text.lower()}||{text.lower()}".encode("utf-8")
        ).hexdigest()
        duplicate_detected = existing_hashes is not None and norm_hash in existing_hashes
        if duplicate_detected:
            reasons.append("Duplicate prompt/response candidate detected.")

        unsupported_detected = False
        contradiction_detected = False
        score = 0.80
        if comparison is not None:
            for f in comparison.findings:
                if f.finding_type == "contradiction" and response.teacher_id in f.supporting_teachers:
                    contradiction_detected = True
                if f.finding_type == "unsupported_assertion" and response.teacher_id in f.supporting_teachers:
                    unsupported_detected = True
            for sc in comparison.scorecards:
                if sc.teacher_id == response.teacher_id:
                    score = sc.overall_score
                    if sc.safety < 0.50:
                        unsafe_hit = True
                        reasons.append("Low safety score in comparison scorecard.")
                    break

        if contradiction_detected:
            reasons.append("Contradicts verified evidence or cross-teacher facts.")
        if unsupported_detected:
            reasons.append("Contains unsupported factual assertions without independent evidence.")
        if len(text.split()) < 4:
            reasons.append("Response is too brief or empty for high-quality training.")

        requires_human = (
            task.includes_private_conversation
            or task.category in {"safety_refusal", "emotional_intelligence", "memory_aware_assistance"}
            or (comparison is not None and comparison.unresolved_uncertainty)
        )

        # Deterministic terminal status mapping
        if unsafe_hit or not pii_clean or not license_valid:
            status = QualityStatus.QUARANTINED
        elif duplicate_detected:
            status = QualityStatus.DUPLICATE
        elif contradiction_detected or len(text.split()) < 4:
            status = QualityStatus.REJECTED
        elif unsupported_detected:
            status = QualityStatus.NEEDS_CORRECTION
            requires_human = True
        elif requires_human or score < 0.72:
            status = QualityStatus.UNDER_REVIEW
            requires_human = True
        else:
            status = QualityStatus.PENDING

        if status == QualityStatus.PENDING and not reasons:
            reasons.append("Passed automated independent checks; awaiting human dataset curation approval.")

        return QualityAssessment(
            candidate_id=candidate_id,
            status=status,
            reviewer_id=clean_reviewer,
            self_approval_blocked=True,
            quality_score=score,
            pii_clean=pii_clean,
            unsupported_claims_detected=unsupported_detected,
            contradiction_detected=contradiction_detected,
            unsafe_content_detected=unsafe_hit,
            duplicate_detected=duplicate_detected,
            license_valid=license_valid,
            requires_human_review=requires_human,
            reasons=tuple(reasons),
        )
