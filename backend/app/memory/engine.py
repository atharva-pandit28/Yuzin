from __future__ import annotations

from dataclasses import replace
import hashlib
import time
from typing import Any

from app.core.errors import BadRequestError, ConflictError, NotFoundError
from app.knowledge.embeddings import EmbeddingProviderInterface, UnconfiguredEmbeddingProvider
from app.memory.classification import MemoryClassificationService
from app.memory.context_builder import MemoryContextBuilder
from app.memory.dedup_conflict import MemoryConflictResolver, MemoryDeduplicationService
from app.memory.extractor import MemoryCandidateExtractor, extract_keywords, normalize_memory_text
from app.memory.importance import MemoryImportanceScorer
from app.memory.lifecycle import MemoryLifecycleManager
from app.memory.models import (
    MemoryAuditEvent,
    MemoryCandidate,
    MemoryCertainty,
    MemoryConflict,
    MemoryContextBundle,
    MemoryEngineState,
    MemoryExtractionOutcome,
    MemoryLifecycleState,
    MemoryQuotaLimits,
    MemoryRecord,
    MemoryRetentionPolicy,
    MemoryRetrievalResult,
    MemorySensitivity,
    MemorySettings,
    MemoryType,
    MemoryVersionEntry,
)
from app.memory.privacy import MemoryPrivacyManager
from app.memory.retrieval import MemoryRetrievalEngine
from app.memory.validation import MemoryValidationService
from app.services.extensions import ExtensionContext, MemoryRetrieverHook


class MemoryDeletionManager:
    """Safely deletes individual, expired, or all memories for an authenticated owner."""

    def __init__(self, store: Any, lifecycle: MemoryLifecycleManager) -> None:
        self._store = store
        self._lifecycle = lifecycle

    def delete_memory(self, owner_uid: str, memory_id: str, *, hard_delete: bool = True, now_ms: int | None = None) -> dict[str, Any]:
        ts = now_ms if now_ms is not None else int(time.time() * 1000)
        rec = self._store.get_memory(owner_uid, memory_id)
        if rec is None:
            raise NotFoundError("MEMORY_NOT_FOUND", "Memory item not found for this account.")
        if hard_delete:
            deleted = self._store.delete_memory(owner_uid, memory_id)
        else:
            updated = self._lifecycle.mark_deleted(rec, now_ms=ts)
            self._store.save_memory(updated)
            deleted = True
        self._store.append_audit(
            MemoryAuditEvent(
                event_id=f"evt_{hashlib.sha256(f'{owner_uid}:del:{memory_id}:{ts}'.encode()).hexdigest()[:12]}",
                owner_uid=owner_uid,
                action="MEMORY_DELETED",
                memory_id=memory_id,
                detail="Hard deleted" if hard_delete else "Soft deleted",
                created_at_ms=ts,
            )
        )
        return {"deleted": deleted, "memory_id": memory_id, "hard_delete": hard_delete}

    def clear_all_user_memories(self, owner_uid: str) -> dict[str, int]:
        counts = self._store.delete_user_memories(owner_uid)
        ts = int(time.time() * 1000)
        self._store.append_audit(
            MemoryAuditEvent(
                event_id=f"evt_{hashlib.sha256(f'{owner_uid}:clear_all:{ts}'.encode()).hexdigest()[:12]}",
                owner_uid=owner_uid,
                action="ALL_MEMORIES_CLEARED",
                detail=f"Cleared {counts.get('memories_deleted', 0)} memories and {counts.get('candidates_deleted', 0)} candidates.",
                created_at_ms=ts,
            )
        )
        return counts


class MemoryEngine:
    """
    Phase 33 Central Conversational Memory Intelligence Engine.
    Strictly separate from Phase 32 KnowledgeEngine and conversation message history.
    """

    def __init__(
        self,
        *,
        store: Any,
        embedding_provider: EmbeddingProviderInterface | None = None,
        limits: MemoryQuotaLimits | None = None,
    ) -> None:
        self.store = store
        self.limits = limits or MemoryQuotaLimits()
        self.privacy = MemoryPrivacyManager()
        self.validator = MemoryValidationService(self.privacy)
        self.classifier = MemoryClassificationService()
        self.scorer = MemoryImportanceScorer()
        self.extractor = MemoryCandidateExtractor(self.validator, self.classifier, self.scorer)
        self.dedup = MemoryDeduplicationService()
        self.conflicts = MemoryConflictResolver()
        self.lifecycle = MemoryLifecycleManager(self.scorer)
        self.retrieval = MemoryRetrievalEngine(
            embedding_provider=embedding_provider or UnconfiguredEmbeddingProvider(),
            scorer=self.scorer,
        )
        self.context_builder = MemoryContextBuilder()
        self.deletion = MemoryDeletionManager(store, self.lifecycle)

    def _now_ms(self) -> int:
        return int(time.time() * 1000)

    def get_settings(self, owner_uid: str) -> MemorySettings:
        existing = self.store.get_settings(owner_uid)
        if existing is not None:
            return existing
        return MemorySettings(owner_uid=owner_uid, updated_at_ms=0)

    def update_settings(
        self,
        owner_uid: str,
        *,
        memory_enabled: bool | None = None,
        auto_suggest_enabled: bool | None = None,
        auto_save_explicit: bool | None = None,
        default_retention_policy: str | None = None,
        allow_procedural_memories: bool | None = None,
        allow_sensitive_personal_with_consent: bool | None = None,
    ) -> MemorySettings:
        cur = self.get_settings(owner_uid)
        retention = cur.default_retention_policy
        if default_retention_policy:
            try:
                retention = MemoryRetentionPolicy(default_retention_policy.strip().upper())
            except ValueError as exc:
                raise BadRequestError("INVALID_RETENTION_POLICY", f"Unsupported retention policy: {default_retention_policy}") from exc
        updated = MemorySettings(
            owner_uid=owner_uid,
            memory_enabled=cur.memory_enabled if memory_enabled is None else bool(memory_enabled),
            auto_suggest_enabled=cur.auto_suggest_enabled if auto_suggest_enabled is None else bool(auto_suggest_enabled),
            auto_save_explicit=cur.auto_save_explicit if auto_save_explicit is None else bool(auto_save_explicit),
            default_retention_policy=retention,
            allow_procedural_memories=(
                cur.allow_procedural_memories
                if allow_procedural_memories is None
                else bool(allow_procedural_memories)
            ),
            allow_sensitive_personal_with_consent=(
                cur.allow_sensitive_personal_with_consent
                if allow_sensitive_personal_with_consent is None
                else bool(allow_sensitive_personal_with_consent)
            ),
            updated_at_ms=self._now_ms(),
        )
        self.store.save_settings(updated)
        return updated

    def _run_expiration_sweep(self, owner_uid: str, now_ms: int) -> list[MemoryRecord]:
        records = self.store.list_memories(owner_uid, include_inactive=True)
        expired_updates = self.lifecycle.sweep_expirations(records, now_ms)
        for upd in expired_updates:
            self.store.save_memory(upd)
        if expired_updates:
            return self.store.list_memories(owner_uid, include_inactive=True)
        return records

    def get_status(self, owner_uid: str) -> dict[str, Any]:
        now_ms = self._now_ms()
        settings = self.get_settings(owner_uid)
        records = self._run_expiration_sweep(owner_uid, now_ms)
        candidates = self.store.list_candidates(owner_uid)
        conflicts = [c for c in self.store.list_conflicts(owner_uid) if c.status == "OPEN"]
        state = self.retrieval.resolve_engine_state(
            settings=settings, records=records, candidates=candidates, now_ms=now_ms
        )
        mode = self.retrieval.current_retrieval_mode(settings)
        active = [r for r in records if r.is_retrievable(now_ms)]
        expired_count = sum(1 for r in records if r.lifecycle_state == MemoryLifecycleState.EXPIRED)
        superseded_count = sum(1 for r in records if r.lifecycle_state == MemoryLifecycleState.SUPERSEDED)
        pending_count = sum(
            1 for c in candidates if c.state in {MemoryLifecycleState.PENDING_APPROVAL, MemoryLifecycleState.CANDIDATE}
        )
        return {
            "contract_version": "v1",
            "owner_uid": owner_uid,
            "engine_state": state.value,
            "retrieval_mode": mode.value,
            "active_count": len(active),
            "pending_approval_count": pending_count,
            "open_conflict_count": len(conflicts),
            "expired_count": expired_count,
            "superseded_count": superseded_count,
            "settings": settings.to_dict(),
            "limits": self.limits.to_dict(),
        }

    def create_explicit_memory(
        self,
        *,
        owner_uid: str,
        content: str,
        category: str | None = None,
        memory_type: str | None = None,
        retention_policy: str | None = None,
        pinned: bool = False,
        source_conversation_id: str = "",
        idempotency_key: str | None = None,
    ) -> MemoryExtractionOutcome:
        settings = self.get_settings(owner_uid)
        if not settings.memory_enabled:
            return MemoryExtractionOutcome(
                status="DISABLED",
                reason="Memory intelligence is disabled by user setting.",
            )
        if idempotency_key:
            existing_idem = self.store.get_idempotency(owner_uid, idempotency_key)
            if existing_idem is not None:
                return MemoryExtractionOutcome(
                    status="DUPLICATE",
                    reason="Idempotent replay prevented duplicate memory creation.",
                    created_records=(existing_idem,),
                )

        ok, cleaned, sensitivity, rej = self.validator.validate_text(
            content, settings, self.limits, user_explicitly_requested=True
        )
        if not ok:
            return MemoryExtractionOutcome(
                status="REJECTED_SENSITIVE" if sensitivity != MemorySensitivity.SAFE else "IGNORED",
                reason=rej or "Rejected by memory privacy/validation policy.",
            )

        now_ms = self._now_ms()
        m_type, resolved_cat = self.classifier.classify_type(cleaned, category)
        if memory_type:
            m_type = MemoryType.parse(memory_type)
        retention = settings.default_retention_policy
        if retention_policy:
            try:
                retention = MemoryRetentionPolicy(retention_policy.strip().upper())
            except ValueError as exc:
                raise BadRequestError("INVALID_RETENTION_POLICY", f"Invalid retention policy: {retention_policy}") from exc
        ttl = retention.ttl_ms()

        existing_records = self._run_expiration_sweep(owner_uid, now_ms)
        if len([r for r in existing_records if r.is_retrievable(now_ms)]) >= self.limits.max_active_memories:
            raise ConflictError("MEMORY_QUOTA_EXCEEDED", "Maximum active memory capacity reached.")

        cand = MemoryCandidate(
            candidate_id=f"manual_{hashlib.sha256(f'{owner_uid}:{cleaned}:{now_ms}'.encode()).hexdigest()[:12]}",
            owner_uid=owner_uid,
            content=cleaned,
            normalized_key=normalize_memory_text(cleaned),
            category=resolved_cat,
            memory_type=m_type,
            certainty=MemoryCertainty.USER_APPROVED,
            sensitivity=sensitivity,
            retention_policy=retention,
            importance_score=self.scorer.score_initial(
                memory_type=m_type, certainty=MemoryCertainty.USER_APPROVED, pinned=pinned, user_approved=True
            ),
            confidence_score=1.0,
            source_conversation_id=source_conversation_id,
            source_excerpt=cleaned[:180],
            topic_key=self.classifier.derive_topic_key(cleaned, m_type),
            is_explicit_correction=bool(self.extractor._CORRECTION_CUES.search(cleaned)),
            requires_approval=False,
            state=MemoryLifecycleState.ACTIVE,
            expires_at_ms=(now_ms + ttl) if ttl else None,
            created_at_ms=now_ms,
            rationale="Created directly by user.",
        )
        outcome = self._commit_candidate_as_active(
            cand, existing_records=existing_records, pinned=pinned, now_ms=now_ms
        )
        if idempotency_key and outcome.created_records:
            self.store.save_idempotency(owner_uid, idempotency_key, outcome.created_records[0])
        return outcome

    def extract_from_conversation(
        self,
        *,
        owner_uid: str,
        user_message: str,
        conversation_id: str = "",
        inferred_hint: tuple[str, str] | None = None,
        idempotency_key: str | None = None,
    ) -> MemoryExtractionOutcome:
        settings = self.get_settings(owner_uid)
        if not settings.memory_enabled:
            return MemoryExtractionOutcome(
                status="DISABLED",
                reason="Memory intelligence is disabled; no memories extracted.",
            )
        now_ms = self._now_ms()
        candidates, rejections = self.extractor.extract_from_message(
            owner_uid=owner_uid,
            user_message=user_message,
            conversation_id=conversation_id,
            settings=settings,
            limits=self.limits,
            now_ms=now_ms,
            inferred_hint=inferred_hint,
        )
        if rejections and not candidates:
            reason_code, reason_detail = rejections[0]
            low_reason = f"{reason_code} {reason_detail}".lower()
            is_sensitive_rej = any(
                tok in low_reason for tok in ("credential", "sensitive", "secret", "policy")
            )
            return MemoryExtractionOutcome(
                status="REJECTED_SENSITIVE" if is_sensitive_rej else "IGNORED",
                reason=f"{reason_code}: {reason_detail}",
            )
        if not candidates:
            return MemoryExtractionOutcome(status="IGNORED", reason="No lasting personal memory detected.")

        existing_records = self._run_expiration_sweep(owner_uid, now_ms)
        cand = candidates[0]

        dup = self.dedup.find_duplicate(
            normalized_key=cand.normalized_key,
            content=cand.content,
            memory_type=cand.memory_type,
            existing_records=existing_records,
        )
        if dup is not None:
            bumped = replace(
                dup.matched_record,
                observation_count=dup.matched_record.observation_count + 1,
                updated_at_ms=now_ms,
            )
            self.store.save_memory(bumped)
            return MemoryExtractionOutcome(
                status="DUPLICATE",
                reason="Reinforced existing equivalent memory instead of creating duplicate.",
                updated_records=(bumped,),
            )

        conflict_decision = self.conflicts.detect_conflict(
            candidate=cand, existing_records=existing_records
        )
        if conflict_decision.kind == "AMBIGUOUS_CONFLICT" and conflict_decision.existing_record is not None:
            saved_cand = replace(cand, state=MemoryLifecycleState.PENDING_APPROVAL, requires_approval=True)
            self.store.save_candidate(saved_cand)
            conflict = self.conflicts.build_conflict_record(
                owner_uid=owner_uid,
                existing_record=conflict_decision.existing_record,
                new_content=cand.content,
                candidate_id=saved_cand.candidate_id,
                now_ms=now_ms,
            )
            self.store.save_conflict(conflict)
            return MemoryExtractionOutcome(
                status="CONFLICT",
                reason=conflict_decision.reason,
                created_candidates=(saved_cand,),
                conflicts=(conflict,),
            )

        if cand.requires_approval:
            pending_list = self.store.list_candidates(owner_uid)
            if len(pending_list) >= self.limits.max_pending_candidates:
                # Prune oldest pending candidate to keep queue bounded cleanly
                oldest = sorted(pending_list, key=lambda c: c.created_at_ms)[0]
                self.store.delete_candidate(owner_uid, oldest.candidate_id)
            self.store.save_candidate(cand)
            return MemoryExtractionOutcome(
                status="PENDING_APPROVAL",
                reason="Candidate memory staged for user approval.",
                created_candidates=(cand,),
            )

        outcome = self._commit_candidate_as_active(
            cand, existing_records=existing_records, pinned=False, now_ms=now_ms
        )
        if idempotency_key and outcome.created_records:
            self.store.save_idempotency(owner_uid, idempotency_key, outcome.created_records[0])
        return outcome

    def _commit_candidate_as_active(
        self,
        cand: MemoryCandidate,
        *,
        existing_records: list[MemoryRecord],
        pinned: bool,
        now_ms: int,
    ) -> MemoryExtractionOutcome:
        dup = self.dedup.find_duplicate(
            normalized_key=cand.normalized_key,
            content=cand.content,
            memory_type=cand.memory_type,
            existing_records=existing_records,
        )
        if dup is not None:
            bumped = replace(
                dup.matched_record,
                observation_count=dup.matched_record.observation_count + 1,
                updated_at_ms=now_ms,
            )
            self.store.save_memory(bumped)
            return MemoryExtractionOutcome(
                status="DUPLICATE",
                reason="Merged with existing equivalent active memory.",
                updated_records=(bumped,),
            )

        decision = self.conflicts.detect_conflict(candidate=cand, existing_records=existing_records)
        mem_id = f"mem_{hashlib.sha256(f'{cand.owner_uid}:{cand.content}:{now_ms}'.encode()).hexdigest()[:14]}"
        superseded: list[MemoryRecord] = []
        supersedes_id: str | None = None

        if decision.kind == "SUPERSEDE" and decision.existing_record is not None:
            old_rec = decision.existing_record
            updated_old = self.lifecycle.supersede(old_rec, new_memory_id=mem_id, now_ms=now_ms)
            self.store.save_memory(updated_old)
            superseded.append(updated_old)
            supersedes_id = old_rec.memory_id

        rec = MemoryRecord(
            memory_id=mem_id,
            owner_uid=cand.owner_uid,
            content=cand.content,
            normalized_key=cand.normalized_key,
            category=cand.category,
            memory_type=cand.memory_type,
            certainty=cand.certainty,
            lifecycle_state=MemoryLifecycleState.ACTIVE,
            sensitivity=cand.sensitivity,
            retention_policy=cand.retention_policy,
            importance_score=cand.importance_score,
            confidence_score=cand.confidence_score,
            keywords=extract_keywords(cand.content),
            topic_key=cand.topic_key,
            source_conversation_id=cand.source_conversation_id,
            source_excerpt=cand.source_excerpt,
            pinned=pinned,
            user_approved=cand.certainty in {MemoryCertainty.USER_APPROVED, MemoryCertainty.EXPLICIT_STATED},
            version=1,
            supersedes_id=supersedes_id,
            version_history=(
                MemoryVersionEntry(
                    version=1,
                    content=cand.content,
                    lifecycle_state=MemoryLifecycleState.ACTIVE.value,
                    updated_at_ms=now_ms,
                    reason=cand.rationale or "Activated memory",
                ),
            ),
            created_at_ms=now_ms,
            updated_at_ms=now_ms,
            last_accessed_at_ms=now_ms,
            expires_at_ms=cand.expires_at_ms,
            has_injection_signal=self.privacy.has_prompt_injection_signal(cand.content),
        )
        self.store.save_memory(rec)
        self.store.append_audit(
            MemoryAuditEvent(
                event_id=f"evt_{hashlib.sha256(f'{cand.owner_uid}:save:{mem_id}:{now_ms}'.encode()).hexdigest()[:12]}",
                owner_uid=cand.owner_uid,
                action="MEMORY_ACTIVATED",
                memory_id=mem_id,
                candidate_id=cand.candidate_id,
                detail=f"{rec.memory_type.value}:{rec.certainty.value}",
                created_at_ms=now_ms,
            )
        )
        return MemoryExtractionOutcome(
            status="UPDATED" if superseded else "SAVED",
            reason="Memory updated and previous version superseded." if superseded else "Memory saved as active.",
            created_records=(rec,),
            superseded_records=tuple(superseded),
        )

    def approve_candidate(
        self,
        owner_uid: str,
        candidate_id: str,
        *,
        edited_content: str | None = None,
        retention_policy: str | None = None,
        pinned: bool = False,
    ) -> MemoryExtractionOutcome:
        cand = self.store.get_candidate(owner_uid, candidate_id)
        if cand is None:
            raise NotFoundError("CANDIDATE_NOT_FOUND", "Memory candidate not found for this account.")
        settings = self.get_settings(owner_uid)
        now_ms = self._now_ms()
        final_content = (edited_content or cand.content).strip()
        ok, cleaned, sensitivity, rej = self.validator.validate_text(
            final_content, settings, self.limits, user_explicitly_requested=True
        )
        if not ok:
            raise BadRequestError("INVALID_MEMORY_CONTENT", rej or "Candidate content rejected by policy.")
        ret = cand.retention_policy
        if retention_policy:
            ret = MemoryRetentionPolicy(retention_policy.strip().upper())
        ttl = ret.ttl_ms()
        promoted = replace(
            cand,
            content=cleaned,
            normalized_key=normalize_memory_text(cleaned),
            certainty=MemoryCertainty.USER_APPROVED,
            sensitivity=sensitivity,
            retention_policy=ret,
            expires_at_ms=(now_ms + ttl) if ttl else None,
            is_explicit_correction=True,
            requires_approval=False,
            importance_score=self.scorer.score_initial(
                memory_type=cand.memory_type,
                certainty=MemoryCertainty.USER_APPROVED,
                pinned=pinned,
                user_approved=True,
            ),
            rationale="Approved by user.",
        )
        existing_records = self._run_expiration_sweep(owner_uid, now_ms)
        outcome = self._commit_candidate_as_active(
            promoted, existing_records=existing_records, pinned=pinned, now_ms=now_ms
        )
        self.store.delete_candidate(owner_uid, candidate_id)
        for conf in self.store.list_conflicts(owner_uid):
            if conf.conflicting_candidate_id == candidate_id and conf.status == "OPEN":
                self.store.save_conflict(
                    replace(conf, status="RESOLVED_USE_NEW", resolved_at_ms=now_ms)
                )
        return outcome

    def reject_candidate(self, owner_uid: str, candidate_id: str) -> dict[str, Any]:
        now_ms = self._now_ms()
        deleted = self.store.delete_candidate(owner_uid, candidate_id)
        if not deleted:
            raise NotFoundError("CANDIDATE_NOT_FOUND", "Memory candidate not found.")
        for conf in self.store.list_conflicts(owner_uid):
            if conf.conflicting_candidate_id == candidate_id and conf.status == "OPEN":
                self.store.save_conflict(
                    replace(conf, status="RESOLVED_KEEP_EXISTING", resolved_at_ms=now_ms)
                )
        return {"rejected": True, "candidate_id": candidate_id}

    def update_memory(
        self,
        owner_uid: str,
        memory_id: str,
        *,
        content: str | None = None,
        category: str | None = None,
        memory_type: str | None = None,
        retention_policy: str | None = None,
        pinned: bool | None = None,
        lifecycle_state: str | None = None,
    ) -> MemoryRecord:
        rec = self.store.get_memory(owner_uid, memory_id)
        if rec is None:
            raise NotFoundError("MEMORY_NOT_FOUND", "Memory record not found.")
        now_ms = self._now_ms()
        settings = self.get_settings(owner_uid)
        updated = rec
        if content is not None:
            ok, cleaned, sensitivity, rej = self.validator.validate_text(
                content, settings, self.limits, user_explicitly_requested=True
            )
            if not ok:
                raise BadRequestError("INVALID_MEMORY_CONTENT", rej or "Content rejected.")
            updated = replace(
                updated,
                content=cleaned,
                normalized_key=normalize_memory_text(cleaned),
                keywords=extract_keywords(cleaned),
                sensitivity=sensitivity,
                certainty=MemoryCertainty.USER_APPROVED,
                user_approved=True,
                has_injection_signal=self.privacy.has_prompt_injection_signal(cleaned),
            )
        if category is not None and category.strip():
            updated = replace(updated, category=category.strip())
        if memory_type is not None:
            updated = replace(updated, memory_type=MemoryType.parse(memory_type))
        if retention_policy is not None:
            pol = MemoryRetentionPolicy(retention_policy.strip().upper())
            updated = self.lifecycle.apply_retention_update(updated, policy=pol, now_ms=now_ms)
        if pinned is not None:
            updated = replace(updated, pinned=bool(pinned))
        if lifecycle_state is not None:
            st = MemoryLifecycleState(lifecycle_state.strip().upper())
            updated = replace(updated, lifecycle_state=st)

        hist = updated.version_history + (
            MemoryVersionEntry(
                version=updated.version + 1,
                content=updated.content,
                lifecycle_state=updated.lifecycle_state.value,
                updated_at_ms=now_ms,
                reason="Updated by user.",
            ),
        )
        final_rec = replace(updated, version=updated.version + 1, version_history=hist, updated_at_ms=now_ms)
        self.store.save_memory(final_rec)
        return final_rec

    def resolve_conflict(
        self,
        owner_uid: str,
        conflict_id: str,
        *,
        resolution: str,
    ) -> dict[str, Any]:
        conflicts = self.store.list_conflicts(owner_uid)
        target = next((c for c in conflicts if c.conflict_id == conflict_id), None)
        if target is None:
            raise NotFoundError("CONFLICT_NOT_FOUND", "Memory conflict not found.")
        now_ms = self._now_ms()
        res_norm = resolution.strip().upper()
        if res_norm == "USE_NEW" and target.conflicting_candidate_id:
            outcome = self.approve_candidate(owner_uid, target.conflicting_candidate_id)
            return {"resolved": True, "resolution": res_norm, "outcome": outcome.to_dict()}
        if res_norm in {"KEEP_EXISTING", "DISMISS"}:
            if target.conflicting_candidate_id:
                self.store.delete_candidate(owner_uid, target.conflicting_candidate_id)
            self.store.save_conflict(
                replace(target, status="RESOLVED_KEEP_EXISTING", resolved_at_ms=now_ms)
            )
            return {"resolved": True, "resolution": res_norm}
        raise BadRequestError("INVALID_RESOLUTION", "Resolution must be KEEP_EXISTING, USE_NEW, or DISMISS.")

    def retrieve_memories(
        self,
        *,
        owner_uid: str,
        query: str,
        top_k: int = 6,
    ) -> tuple[MemoryRetrievalResult, MemoryContextBundle]:
        now_ms = self._now_ms()
        settings = self.get_settings(owner_uid)
        records = self._run_expiration_sweep(owner_uid, now_ms)
        candidates = self.store.list_candidates(owner_uid)
        result = self.retrieval.retrieve(
            owner_uid=owner_uid,
            query=query,
            records=records,
            candidates=candidates,
            settings=settings,
            limits=self.limits,
            top_k=top_k,
            now_ms=now_ms,
        )
        for hit in result.hits:
            self.store.save_memory(self.lifecycle.refresh_access(hit.memory, now_ms))
        bundle = self.context_builder.build_context(result, self.limits)
        return result, bundle

    def list_memories(
        self,
        owner_uid: str,
        *,
        memory_type: str | None = None,
        lifecycle_state: str | None = None,
        include_inactive: bool = False,
    ) -> list[MemoryRecord]:
        now_ms = self._now_ms()
        records = self._run_expiration_sweep(owner_uid, now_ms)
        out = records
        if memory_type:
            target_type = MemoryType.parse(memory_type)
            out = [r for r in out if r.memory_type == target_type]
        if lifecycle_state:
            st = MemoryLifecycleState(lifecycle_state.strip().upper())
            out = [r for r in out if r.lifecycle_state == st]
        elif not include_inactive:
            out = [r for r in out if r.is_retrievable(now_ms)]
        out.sort(key=lambda r: (not r.pinned, -r.importance_score, -r.updated_at_ms))
        return out

    def list_candidates(self, owner_uid: str) -> list[MemoryCandidate]:
        items = self.store.list_candidates(owner_uid)
        items.sort(key=lambda c: c.created_at_ms, reverse=True)
        return items

    def list_conflicts(self, owner_uid: str) -> list[MemoryConflict]:
        items = [c for c in self.store.list_conflicts(owner_uid) if c.status == "OPEN"]
        items.sort(key=lambda c: c.created_at_ms, reverse=True)
        return items

    def delete_memory(self, owner_uid: str, memory_id: str, *, hard_delete: bool = True) -> dict[str, Any]:
        return self.deletion.delete_memory(owner_uid, memory_id, hard_delete=hard_delete, now_ms=self._now_ms())

    def delete_user_memories(self, owner_uid: str) -> dict[str, int]:
        return self.deletion.clear_all_user_memories(owner_uid)


class EngineBackedMemoryRetrieverHook(MemoryRetrieverHook):
    """ReservedExtensionHooks adapter linking MemoryEngine safely into ConversationOrchestrator."""

    def __init__(self, engine: MemoryEngine) -> None:
        self._engine = engine

    def retrieve_memories(self, ctx: ExtensionContext) -> list[dict[str, Any]]:
        result, bundle = self._engine.retrieve_memories(
            owner_uid=ctx.owner_uid,
            query=ctx.user_message,
        )
        return [
            {
                "context_text": bundle.context_text,
                "included_count": bundle.included_count,
                "retrieval_mode": bundle.retrieval_mode.value,
                "hits": [h.to_dict() for h in result.hits],
            }
        ]
