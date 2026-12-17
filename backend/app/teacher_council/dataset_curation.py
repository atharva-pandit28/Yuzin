from __future__ import annotations

import json
import hashlib
import re
import threading
from typing import Any
import uuid

from app.core.errors import BadRequestError, ForbiddenError, NotFoundError
from app.evaluation.datasets import EvaluationDatasetRegistry
from app.evaluation.orchestration_eval import _build_orchestration_heldout_cases
from app.research.evaluation import ResearchEvaluationEngine
from app.teacher_council.models import (
    ALL_DATASET_CATEGORIES,
    CuratedTrainingExample,
    DatasetLicenseClass,
    QualityAssessment,
    QualityStatus,
    now_ms,
)

_NORM_RE = re.compile(r"[A-Za-z0-9\u0900-\u097F]+")
_BLOCKED_TRAINING_ORIGINS = frozenset({
    "knowledge_engine_raw_doc",
    "rag_chunk",
    "knowledge_library",
    "research_unapproved",
    "memory_private_unapproved",
})
_PHASE38_HELDOUT_PROMPTS: tuple[tuple[str, str], ...] = (
    ("tc_hold_01", "Compare distributed consensus edge cases."),
    ("tc_hold_02", "Confirm exact undisclosed Q4 private valuation figures."),
)


def _normalized_tokens(text: str) -> set[str]:
    return {t.lower() for t in _NORM_RE.findall(text or "") if len(t) >= 3}


class DatasetCurationEngine:
    """
    Curates Teacher Council learning candidates into versioned datasets across all 13 categories.
    Enforces:
    - Held-out evaluation isolation (blocks leakage from Phase 31/36/37/38 held-out benchmarks)
    - Knowledge Engine / unapproved research / private memory vs Training separation
    - Private conversation opt-in exclusion by default
    - SHA-256 deduplication, provenance, and licensing metadata
    - Explicit human approval / rejection / correction workflow
    - Deterministic manifest hashing and approved-only JSONL export
    """

    def __init__(self, eval_registry: EvaluationDatasetRegistry | None = None) -> None:
        self._lock = threading.Lock()
        self._eval_registry = eval_registry or EvaluationDatasetRegistry()
        self._heldout_cases = self._eval_registry.get_cases(dataset_version="heldout-v1")
        token_sets: list[tuple[set[str], set[str], str]] = [
            (_normalized_tokens(c.input_prompt), _normalized_tokens(c.reference_answer), c.case_id)
            for c in self._heldout_cases
        ]
        for oc in _build_orchestration_heldout_cases():
            token_sets.append(
                (_normalized_tokens(oc.prompt), _normalized_tokens(oc.fixture_response), oc.case_id)
            )
        for rc in ResearchEvaluationEngine._heldout_cases():
            token_sets.append((_normalized_tokens(rc.query), set(), rc.case_id))
        for cid, prompt in _PHASE38_HELDOUT_PROMPTS:
            token_sets.append((_normalized_tokens(prompt), set(), cid))
        self._heldout_token_sets = token_sets
        # owner_uid -> candidate_id -> CuratedTrainingExample
        self._candidates: dict[str, dict[str, CuratedTrainingExample]] = {}
        self._assessments: dict[str, QualityAssessment] = {}
        self._dataset_versions: dict[str, list[str]] = {}

    def check_heldout_leakage(self, prompt_text: str, response_text: str) -> str | None:
        p_toks = _normalized_tokens(prompt_text)
        r_toks = _normalized_tokens(response_text)
        for hp_toks, hr_toks, cid in self._heldout_token_sets:
            if hp_toks and p_toks:
                overlap = len(hp_toks & p_toks) / len(hp_toks | p_toks)
                if overlap >= 0.65:
                    return cid
            if hr_toks and r_toks:
                overlap_r = len(hr_toks & r_toks) / len(hr_toks | r_toks)
                if overlap_r >= 0.70:
                    return cid
        return None

    def known_hashes(self, owner_uid: str) -> set[str]:
        with self._lock:
            return {
                c.content_hash
                for c in self._candidates.get(owner_uid, {}).values()
                if c.quality_status not in {QualityStatus.REJECTED, QualityStatus.DUPLICATE}
            }

    def curate_candidate(
        self,
        *,
        owner_uid: str,
        dataset_version: str,
        category: str,
        language: str,
        prompt_text: str,
        target_response: str,
        source_teacher_id: str,
        teacher_attribution: tuple[str, ...],
        provenance: str,
        license_class: DatasetLicenseClass,
        assessment: QualityAssessment,
        source_origin: str = "teacher_council_synthetic",
        includes_private_conversation: bool = False,
        explicit_user_opt_in: bool = False,
        candidate_id: str | None = None,
    ) -> CuratedTrainingExample:
        cat_clean = (category or "").strip().lower()
        if cat_clean not in ALL_DATASET_CATEGORIES:
            raise BadRequestError(
                "INVALID_DATASET_CATEGORY",
                f"Unknown curation category '{cat_clean}'. Must be one of {len(ALL_DATASET_CATEGORIES)} supported categories.",
            )
        clean_origin = (source_origin or "").strip().lower()
        if clean_origin in _BLOCKED_TRAINING_ORIGINS:
            raise BadRequestError(
                "KNOWLEDGE_TRAINING_SEPARATION",
                "Knowledge Engine documents, unapproved research, and private memory stores cannot be converted automatically into training datasets.",
            )
        clean_provenance = (provenance or "").strip()
        if not clean_provenance:
            raise BadRequestError(
                "INVALID_PROVENANCE",
                "Explicit provenance metadata is required for dataset curation.",
            )
        if includes_private_conversation and not explicit_user_opt_in:
            raise ForbiddenError(
                "PRIVATE_CONVERSATION_TRAINING_FORBIDDEN",
                "Private conversation examples require explicit user opt-in before dataset curation.",
            )
        leaked_id = self.check_heldout_leakage(prompt_text, target_response)
        if leaked_id is not None:
            raise BadRequestError(
                "HELD_OUT_EVAL_LEAKAGE_BLOCKED",
                f"Candidate overlaps isolated held-out evaluation benchmark '{leaked_id}' and was blocked.",
            )

        cid = candidate_id or f"cand_{uuid.uuid4().hex[:12]}"
        content_hash = hashlib.sha256(
            f"{prompt_text.strip().lower()}||{target_response.strip().lower()}".encode("utf-8")
        ).hexdigest()

        # Never auto-approve unreviewed candidates: QualityStatus.PENDING/UNDER_REVIEW require human sign-off.
        initial_status = assessment.status
        if initial_status == QualityStatus.APPROVED:
            initial_status = QualityStatus.PENDING
        if license_class == DatasetLicenseClass.RESTRICTED_NO_TRAINING:
            initial_status = QualityStatus.QUARANTINED

        example = CuratedTrainingExample(
            candidate_id=cid,
            owner_uid=owner_uid,
            dataset_version=dataset_version.strip() or "yuzin-sft-v1",
            category=cat_clean,
            language=(language or "en").strip().lower(),
            prompt_text=prompt_text.strip(),
            target_response=target_response.strip(),
            source_teacher_id=source_teacher_id,
            teacher_attribution=tuple(dict.fromkeys(teacher_attribution)),
            provenance=clean_provenance,
            license_class=license_class,
            content_hash=content_hash,
            quality_status=initial_status,
            quality_score=assessment.quality_score,
            human_reviewed=False,
            explicit_user_opt_in=explicit_user_opt_in,
        )
        with self._lock:
            owner_map = self._candidates.setdefault(owner_uid, {})
            owner_map[cid] = example
            self._assessments[cid] = assessment
            ver_list = self._dataset_versions.setdefault(owner_uid, [])
            if example.dataset_version not in ver_list:
                ver_list.append(example.dataset_version)
        return example

    def review_candidate(
        self,
        *,
        owner_uid: str,
        candidate_id: str,
        reviewer_uid: str,
        decision: QualityStatus,
        corrected_response: str | None = None,
        rejection_reason: str | None = None,
    ) -> CuratedTrainingExample:
        if reviewer_uid.strip().endswith("_teacher") or reviewer_uid.strip() in {
            "openai_teacher",
            "claude_teacher",
            "groq_teacher",
        }:
            raise ForbiddenError(
                "TEACHER_REVIEWER_FORBIDDEN",
                "Human review decisions cannot be authored by a teacher adapter.",
            )
        with self._lock:
            owner_map = self._candidates.get(owner_uid, {})
            existing = owner_map.get(candidate_id)
            if existing is None:
                raise NotFoundError("CANDIDATE_NOT_FOUND", f"Candidate '{candidate_id}' not found.")
            if decision == QualityStatus.APPROVED and existing.quality_status == QualityStatus.QUARANTINED:
                raise BadRequestError(
                    "QUARANTINED_CANNOT_APPROVE",
                    "Quarantined PII/safety/license items cannot be approved.",
                )
            if decision == QualityStatus.APPROVED and existing.quality_status == QualityStatus.DUPLICATE:
                raise BadRequestError(
                    "DUPLICATE_CANNOT_APPROVE",
                    "Duplicate candidates cannot be approved into training datasets.",
                )
            if decision == QualityStatus.APPROVED and existing.license_class == DatasetLicenseClass.RESTRICTED_NO_TRAINING:
                raise BadRequestError(
                    "RESTRICTED_LICENSE_CANNOT_APPROVE",
                    "Candidates with RESTRICTED_NO_TRAINING license cannot be approved into training exports.",
                )
            new_corr = (corrected_response or "").strip() or existing.corrected_response
            if decision == QualityStatus.NEEDS_CORRECTION and not (rejection_reason or "").strip():
                rejection_reason = "Flagged for human correction prior to approval."
            if decision == QualityStatus.REJECTED and not (rejection_reason or "").strip():
                rejection_reason = "Rejected during human dataset quality review."
            updated = CuratedTrainingExample(
                candidate_id=existing.candidate_id,
                owner_uid=existing.owner_uid,
                dataset_version=existing.dataset_version,
                category=existing.category,
                language=existing.language,
                prompt_text=existing.prompt_text,
                target_response=existing.target_response,
                source_teacher_id=existing.source_teacher_id,
                teacher_attribution=existing.teacher_attribution,
                provenance=existing.provenance,
                license_class=existing.license_class,
                content_hash=existing.content_hash,
                quality_status=decision,
                quality_score=existing.quality_score,
                human_reviewed=True,
                reviewer_uid=reviewer_uid,
                rejection_reason=rejection_reason,
                corrected_response=new_corr,
                explicit_user_opt_in=existing.explicit_user_opt_in,
                created_at_ms=existing.created_at_ms,
                updated_at_ms=now_ms(),
            )
            owner_map[candidate_id] = updated
            return updated

    def list_candidates(
        self,
        owner_uid: str,
        *,
        status: str | None = None,
        category: str | None = None,
        dataset_version: str | None = None,
    ) -> list[CuratedTrainingExample]:
        with self._lock:
            items = list(self._candidates.get(owner_uid, {}).values())
        if status:
            st = status.strip().upper()
            items = [i for i in items if i.quality_status.value == st]
        if category:
            cat = category.strip().lower()
            items = [i for i in items if i.category == cat]
        if dataset_version:
            dv = dataset_version.strip()
            items = [i for i in items if i.dataset_version == dv]
        items.sort(key=lambda x: x.updated_at_ms, reverse=True)
        return items

    def get_dataset_manifest(self, owner_uid: str, dataset_version: str = "yuzin-sft-v1") -> dict[str, Any]:
        dv = dataset_version.strip() or "yuzin-sft-v1"
        all_items = self.list_candidates(owner_uid, dataset_version=dv)
        approved = sorted(
            [
                item
                for item in all_items
                if item.quality_status == QualityStatus.APPROVED
                and item.human_reviewed
                and item.license_class != DatasetLicenseClass.RESTRICTED_NO_TRAINING
                and self.check_heldout_leakage(item.prompt_text, item.corrected_response or item.target_response) is None
            ],
            key=lambda x: x.candidate_id,
        )
        canonical_rows = [
            {
                "candidate_id": ex.candidate_id,
                "dataset_version": ex.dataset_version,
                "category": ex.category,
                "language": ex.language,
                "prompt_text": ex.prompt_text,
                "target_response": ex.corrected_response or ex.target_response,
                "source_teacher_id": ex.source_teacher_id,
                "teacher_attribution": list(ex.teacher_attribution),
                "provenance": ex.provenance,
                "license_class": ex.license_class.value,
                "content_hash": ex.content_hash,
                "reviewer_uid": ex.reviewer_uid,
            }
            for ex in approved
        ]
        manifest_payload = json.dumps(canonical_rows, sort_keys=True, separators=(",", ":"))
        manifest_sha256 = hashlib.sha256(manifest_payload.encode("utf-8")).hexdigest()
        return {
            "dataset_version": dv,
            "owner_uid": owner_uid,
            "exported_count": len(canonical_rows),
            "manifest_sha256": manifest_sha256,
            "example_ids": [r["candidate_id"] for r in canonical_rows],
            "excluded_count": max(0, len(all_items) - len(canonical_rows)),
            "rows": canonical_rows,
        }

    def export_approved_jsonl(self, owner_uid: str, dataset_version: str = "yuzin-sft-v1") -> dict[str, Any]:
        manifest = self.get_dataset_manifest(owner_uid, dataset_version=dataset_version)
        lines = [json.dumps(row, sort_keys=True) for row in manifest["rows"]]
        jsonl_text = "\n".join(lines) + ("\n" if lines else "")
        return {
            "dataset_version": manifest["dataset_version"],
            "owner_uid": owner_uid,
            "exported_count": manifest["exported_count"],
            "excluded_count": manifest["excluded_count"],
            "manifest_sha256": manifest["manifest_sha256"],
            "example_ids": manifest["example_ids"],
            "jsonl": jsonl_text,
        }

    def get_dataset_summary(self, owner_uid: str, dataset_version: str = "yuzin-sft-v1") -> dict[str, Any]:
        dv = dataset_version.strip() or "yuzin-sft-v1"
        items = self.list_candidates(owner_uid, dataset_version=dv)
        counts: dict[str, int] = {st.value: 0 for st in QualityStatus}
        by_category: dict[str, int] = {}
        for item in items:
            counts[item.quality_status.value] = counts.get(item.quality_status.value, 0) + 1
            if item.quality_status == QualityStatus.APPROVED:
                by_category[item.category] = by_category.get(item.category, 0) + 1
        manifest = self.get_dataset_manifest(owner_uid, dataset_version=dv)
        return {
            "dataset_version": dv,
            "total_candidates": len(items),
            "approved_count": counts[QualityStatus.APPROVED.value],
            "status_counts": counts,
            "approved_by_category": by_category,
            "supported_categories": list(ALL_DATASET_CATEGORIES),
            "heldout_cases_protected": len(self._heldout_token_sets),
            "manifest_sha256": manifest["manifest_sha256"],
        }

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            removed = len(self._candidates.get(owner_uid, {}))
            for cid in list(self._candidates.get(owner_uid, {}).keys()):
                self._assessments.pop(cid, None)
            self._candidates.pop(owner_uid, None)
            self._dataset_versions.pop(owner_uid, None)
            return removed
