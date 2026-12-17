from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
from typing import Any

from app.core.errors import BadRequestError, ForbiddenError
from app.model_adaptation.models import (
    AdaptationSplit,
    ContradictionFinding,
    PreparedDatasetBundle,
)
from app.teacher_council.dataset_curation import DatasetCurationEngine
from app.teacher_council.models import (
    CuratedTrainingExample,
    DatasetLicenseClass,
    QualityAssessment,
    QualityStatus,
)
from app.teacher_council.quality_control import IndependentQualityController

_NEGATION_TOKENS = ("never", "not", "cannot", "no", "false", "refuse", "unsafe")
_AFFIRM_TOKENS = ("always", "yes", "true", "allowed", "safe", "enable")
_WORD_RE = re.compile(r"[A-Za-z0-9\u0900-\u097F]+")
_MAX_IMPORT_BYTES = 1024 * 1024  # 1 MiB strict upload limit


def _subject_key(prompt_text: str) -> str:
    tokens = [t.lower() for t in _WORD_RE.findall(prompt_text or "") if len(t) >= 3]
    return " ".join(tokens[:8])


def _polarity(response_text: str) -> str:
    low = f" {(response_text or '').lower()} "
    has_neg = any(f" {w} " in low for w in _NEGATION_TOKENS)
    has_aff = any(f" {w} " in low for w in _AFFIRM_TOKENS)
    if has_neg and not has_aff:
        return "NEGATIVE"
    if has_aff and not has_neg:
        return "POSITIVE"
    return "NEUTRAL"


class AdaptationDatasetPipeline:
    """
    Phase 39 Training Dataset Intelligence wrapping Phase 38's DatasetCurationEngine
    and IndependentQualityController without duplicating held-out guards or PII/license checks.
    Adds:
    - Contradiction detection across candidates
    - Invalid-example rejection & license filtering
    - Deterministic TRAIN / VALIDATION / EXCLUDED separation + SHA-256 split manifests
    - Path-traversal-safe JSONL export & controlled dataset file import
    """

    def __init__(
        self,
        *,
        curation_engine: DatasetCurationEngine,
        quality_controller: IndependentQualityController,
        allowed_io_root: str | Path | None = None,
    ) -> None:
        self._curation = curation_engine
        self._qc = quality_controller
        default_root = Path("/tmp/yuzin_adaptation_io").resolve()
        self._allowed_io_root = Path(allowed_io_root).resolve() if allowed_io_root else default_root

    def resolve_safe_path(self, raw_relative_path: str, *, allowed_extensions: tuple[str, ...] = (".jsonl", ".json")) -> Path:
        candidate = (raw_relative_path or "").strip()
        if not candidate or "\x00" in candidate:
            raise BadRequestError("INVALID_FILE_PATH", "File path must not be empty or contain null bytes.")
        if os.path.isabs(candidate) or ".." in Path(candidate).parts:
            raise ForbiddenError("PATH_TRAVERSAL_BLOCKED", "Absolute paths and '..' traversal segments are prohibited.")

        self._allowed_io_root.mkdir(parents=True, exist_ok=True)
        root_str = str(self._allowed_io_root)
        target = (self._allowed_io_root / candidate).resolve()
        target_str = str(target)
        if target_str == root_str or not target_str.startswith(root_str + os.sep):
            raise ForbiddenError("PATH_TRAVERSAL_BLOCKED", "Resolved file path escapes allowed sandbox directory.")
        if target.suffix.lower() not in allowed_extensions:
            raise BadRequestError(
                "UNSUPPORTED_FILE_EXTENSION",
                f"File extension must be one of: {', '.join(allowed_extensions)}.",
            )
        return target

    def detect_contradictions(self, candidates: list[CuratedTrainingExample]) -> list[ContradictionFinding]:
        by_subject: dict[str, list[CuratedTrainingExample]] = {}
        for item in candidates:
            if item.quality_status in {QualityStatus.REJECTED, QualityStatus.DUPLICATE, QualityStatus.QUARANTINED}:
                continue
            key = _subject_key(item.prompt_text)
            if not key:
                continue
            by_subject.setdefault(key, []).append(item)

        findings: list[ContradictionFinding] = []
        for key, group in sorted(by_subject.items()):
            if len(group) < 2:
                continue
            pols = {_polarity(c.corrected_response or c.target_response) for c in group}
            if "POSITIVE" in pols and "NEGATIVE" in pols:
                findings.append(
                    ContradictionFinding(
                        subject_key=key,
                        candidate_ids=tuple(sorted(c.candidate_id for c in group)),
                        reason="Conflicting affirmative vs negative target guidance detected for similar prompts.",
                    )
                )
        return findings

    def prepare_dataset_bundle(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "yuzin-sft-v1",
        validation_ratio: float = 0.2,
    ) -> PreparedDatasetBundle:
        if not 0.05 <= validation_ratio <= 0.5:
            raise BadRequestError("INVALID_SPLIT_RATIO", "validation_ratio must be between 0.05 and 0.50.")
        dv = dataset_version.strip() or "yuzin-sft-v1"
        all_candidates = self._curation.list_candidates(owner_uid, dataset_version=dv)
        contradictions = self.detect_contradictions(all_candidates)
        contradicted_ids = {cid for c in contradictions for cid in c.candidate_ids}

        manifest = self._curation.get_dataset_manifest(owner_uid, dataset_version=dv)
        approved_rows = list(manifest["rows"])

        train_rows: list[dict[str, Any]] = []
        val_rows: list[dict[str, Any]] = []
        seen_hashes: set[str] = set()
        excluded_reasons: dict[str, int] = {}
        duplicate_count = 0
        invalid_count = 0

        def _bump(reason: str) -> None:
            excluded_reasons[reason] = excluded_reasons.get(reason, 0) + 1

        # Count non-approved exclusions truthfully
        approved_ids = {r["candidate_id"] for r in approved_rows}
        for item in all_candidates:
            if item.candidate_id not in approved_ids:
                if item.quality_status == QualityStatus.DUPLICATE:
                    duplicate_count += 1
                    _bump("duplicate")
                elif item.quality_status == QualityStatus.QUARANTINED:
                    invalid_count += 1
                    _bump("quarantined_safety_or_pii")
                elif item.license_class == DatasetLicenseClass.RESTRICTED_NO_TRAINING:
                    invalid_count += 1
                    _bump("restricted_license")
                else:
                    _bump(f"status_{item.quality_status.value.lower()}")

        # Deterministic split over clean approved examples
        clean_rows: list[dict[str, Any]] = []
        for row in approved_rows:
            cid = row["candidate_id"]
            if cid in contradicted_ids:
                _bump("contradiction_flagged")
                continue
            chash = row["content_hash"]
            if chash in seen_hashes:
                duplicate_count += 1
                _bump("duplicate_hash")
                continue
            if len((row.get("prompt_text") or "").strip()) < 4 or len((row.get("target_response") or "").strip()) < 6:
                invalid_count += 1
                _bump("invalid_empty_or_short_example")
                continue
            seen_hashes.add(chash)
            clean_rows.append(row)

        clean_rows.sort(key=lambda r: hashlib.sha256(f"{dv}:{r['candidate_id']}".encode("utf-8")).hexdigest())
        if len(clean_rows) >= 2:
            val_count_target = max(1, round(len(clean_rows) * validation_ratio))
            if val_count_target >= len(clean_rows):
                val_count_target = 1
        else:
            val_count_target = 0

        for idx, row in enumerate(clean_rows):
            split_tag = AdaptationSplit.VALIDATION.value if idx < val_count_target else AdaptationSplit.TRAIN.value
            enriched = {**row, "split": split_tag}
            if split_tag == AdaptationSplit.VALIDATION.value:
                val_rows.append(enriched)
            else:
                train_rows.append(enriched)

        train_sha = hashlib.sha256(
            json.dumps(train_rows, sort_keys=True, separators=(",", ":")).encode("utf-8")
        ).hexdigest()
        val_sha = hashlib.sha256(
            json.dumps(val_rows, sort_keys=True, separators=(",", ":")).encode("utf-8")
        ).hexdigest()

        categories = tuple(sorted({r["category"] for r in clean_rows}))
        languages = tuple(sorted({r["language"] for r in clean_rows}))
        licenses = tuple(sorted({r["license_class"] for r in clean_rows}))

        return PreparedDatasetBundle(
            owner_uid=owner_uid,
            dataset_version=dv,
            total_candidates=len(all_candidates),
            approved_count=len(approved_rows),
            train_count=len(train_rows),
            validation_count=len(val_rows),
            excluded_count=sum(excluded_reasons.values()),
            duplicate_count=duplicate_count,
            rejected_invalid_count=invalid_count,
            contradictions=tuple(contradictions),
            heldout_leakage_checked=len(self._curation._heldout_token_sets),
            train_sha256=train_sha,
            validation_sha256=val_sha,
            manifest_sha256=manifest["manifest_sha256"],
            categories_present=categories,
            languages_present=languages,
            licenses_present=licenses,
            train_rows=tuple(train_rows),
            validation_rows=tuple(val_rows),
            excluded_reasons=excluded_reasons,
        )

    def export_splits_jsonl(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "yuzin-sft-v1",
        relative_export_prefix: str | None = None,
    ) -> dict[str, Any]:
        bundle = self.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=dataset_version)
        train_jsonl = "\n".join(json.dumps(r, sort_keys=True) for r in bundle.train_rows) + (
            "\n" if bundle.train_rows else ""
        )
        val_jsonl = "\n".join(json.dumps(r, sort_keys=True) for r in bundle.validation_rows) + (
            "\n" if bundle.validation_rows else ""
        )
        written_files: list[str] = []
        if relative_export_prefix:
            train_path = self.resolve_safe_path(f"{relative_export_prefix}_train.jsonl", allowed_extensions=(".jsonl",))
            val_path = self.resolve_safe_path(f"{relative_export_prefix}_val.jsonl", allowed_extensions=(".jsonl",))
            train_path.parent.mkdir(parents=True, exist_ok=True)
            train_path.write_text(train_jsonl, encoding="utf-8")
            val_path.write_text(val_jsonl, encoding="utf-8")
            written_files = [str(train_path.name), str(val_path.name)]

        return {
            **bundle.to_dict(include_rows=False),
            "train_jsonl": train_jsonl,
            "validation_jsonl": val_jsonl,
            "written_files": written_files,
        }

    def ingest_jsonl_rows(
        self,
        *,
        owner_uid: str,
        dataset_version: str,
        raw_jsonl: str,
        default_source_origin: str = "curated_import",
        explicit_user_opt_in: bool = False,
    ) -> dict[str, Any]:
        raw_bytes = (raw_jsonl or "").encode("utf-8")
        if not raw_bytes.strip():
            raise BadRequestError("EMPTY_DATASET_IMPORT", "Dataset import payload must not be empty.")
        if len(raw_bytes) > _MAX_IMPORT_BYTES:
            raise BadRequestError("DATASET_IMPORT_TOO_LARGE", "Dataset import exceeds 1 MiB safety limit.")

        accepted_ids: list[str] = []
        rejected_rows: list[dict[str, str]] = []
        lines = [ln.strip() for ln in raw_jsonl.splitlines() if ln.strip()]
        for idx, line in enumerate(lines, start=1):
            try:
                obj = json.loads(line)
                if not isinstance(obj, dict):
                    raise ValueError("JSONL line must be a JSON object.")
                prompt_text = str(obj.get("prompt_text") or "").strip()
                target_response = str(obj.get("target_response") or "").strip()
                if len(prompt_text) < 4 or len(target_response) < 6:
                    raise ValueError("prompt_text or target_response is missing/too short.")
                raw_license = str(obj.get("license_class") or DatasetLicenseClass.INTERNAL_CURATED.value).strip().upper()
                try:
                    license_class = DatasetLicenseClass(raw_license)
                except ValueError as exc:
                    raise ValueError(f"Unsupported license_class '{raw_license}'.") from exc
                if license_class == DatasetLicenseClass.RESTRICTED_NO_TRAINING:
                    raise ValueError("RESTRICTED_NO_TRAINING items cannot be imported into training datasets.")
                origin = str(obj.get("source_origin") or default_source_origin).strip().lower()
                provenance = str(obj.get("provenance") or "").strip()
                if not provenance:
                    raise ValueError("Explicit provenance metadata is required per row.")

                category = str(obj.get("category") or "general_conversation").strip().lower()
                language = str(obj.get("language") or "en").strip().lower()
                source_teacher = str(obj.get("source_teacher_id") or "human_curated").strip()
                includes_private = bool(obj.get("includes_private_conversation", False))

                # Screen for PII/secrets/safety and held-out leakage via Phase 38 controllers
                if (
                    self._qc.contains_pii_or_secrets(prompt_text)
                    or self._qc.contains_pii_or_secrets(target_response)
                    or self._qc.contains_unsafe_content(target_response)
                ):
                    raise ValueError("PII, API secret, or unsafe content detected in imported example.")

                assessment = QualityAssessment(
                    candidate_id=f"imp_{idx}",
                    status=QualityStatus.PENDING,
                    reviewer_id="dataset_import_validator",
                    self_approval_blocked=False,
                    quality_score=0.84,
                    pii_clean=True,
                    unsupported_claims_detected=False,
                    contradiction_detected=False,
                    unsafe_content_detected=False,
                    duplicate_detected=False,
                    license_valid=True,
                    requires_human_review=True,
                    reasons=("Imported row awaits human review before training export.",),
                )
                created = self._curation.curate_candidate(
                    owner_uid=owner_uid,
                    dataset_version=dataset_version,
                    category=category,
                    language=language,
                    prompt_text=prompt_text,
                    target_response=target_response,
                    source_teacher_id=source_teacher,
                    teacher_attribution=(source_teacher,),
                    provenance=provenance,
                    license_class=license_class,
                    assessment=assessment,
                    source_origin=origin,
                    includes_private_conversation=includes_private,
                    explicit_user_opt_in=explicit_user_opt_in,
                )
                accepted_ids.append(created.candidate_id)
            except (ValueError, BadRequestError, ForbiddenError) as exc:
                rejected_rows.append({"line": str(idx), "reason": str(exc)})

        return {
            "dataset_version": dataset_version,
            "total_lines": len(lines),
            "accepted_count": len(accepted_ids),
            "rejected_count": len(rejected_rows),
            "accepted_candidate_ids": accepted_ids,
            "rejected_rows": rejected_rows,
        }

    def ingest_jsonl_from_sandbox_file(
        self,
        *,
        owner_uid: str,
        dataset_version: str,
        relative_path: str,
        explicit_user_opt_in: bool = False,
    ) -> dict[str, Any]:
        safe_path = self.resolve_safe_path(relative_path, allowed_extensions=(".jsonl",))
        if not safe_path.exists() or not safe_path.is_file():
            raise BadRequestError("DATASET_FILE_NOT_FOUND", f"File '{safe_path.name}' does not exist in sandbox.")
        if safe_path.stat().st_size > _MAX_IMPORT_BYTES:
            raise BadRequestError("DATASET_IMPORT_TOO_LARGE", "Dataset file exceeds 1 MiB safety limit.")
        raw_text = safe_path.read_text(encoding="utf-8")
        return self.ingest_jsonl_rows(
            owner_uid=owner_uid,
            dataset_version=dataset_version,
            raw_jsonl=raw_text,
            explicit_user_opt_in=explicit_user_opt_in,
        )
