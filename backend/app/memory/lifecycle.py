from __future__ import annotations

from dataclasses import replace

from app.memory.importance import MemoryImportanceScorer
from app.memory.models import (
    MemoryLifecycleState,
    MemoryRecord,
    MemoryRetentionPolicy,
    MemoryVersionEntry,
)


class MemoryLifecycleManager:
    """Enforces valid lifecycle transitions, expiration sweeps, version history, and deletion."""

    def __init__(self, scorer: MemoryImportanceScorer | None = None) -> None:
        self._scorer = scorer or MemoryImportanceScorer()

    def sweep_expirations(self, records: list[MemoryRecord], now_ms: int) -> list[MemoryRecord]:
        expired_updates: list[MemoryRecord] = []
        for rec in records:
            if (
                rec.lifecycle_state == MemoryLifecycleState.ACTIVE
                and rec.expires_at_ms is not None
                and now_ms >= rec.expires_at_ms
            ):
                hist = rec.version_history + (
                    MemoryVersionEntry(
                        version=rec.version + 1,
                        content=rec.content,
                        lifecycle_state=MemoryLifecycleState.EXPIRED.value,
                        updated_at_ms=now_ms,
                        reason="Retention TTL expired.",
                    ),
                )
                expired_updates.append(
                    replace(
                        rec,
                        lifecycle_state=MemoryLifecycleState.EXPIRED,
                        version=rec.version + 1,
                        version_history=hist,
                        updated_at_ms=now_ms,
                    )
                )
        return expired_updates

    def supersede(
        self,
        old_record: MemoryRecord,
        *,
        new_memory_id: str,
        now_ms: int,
        reason: str = "Superseded by newer user correction.",
    ) -> MemoryRecord:
        hist = old_record.version_history + (
            MemoryVersionEntry(
                version=old_record.version + 1,
                content=old_record.content,
                lifecycle_state=MemoryLifecycleState.SUPERSEDED.value,
                updated_at_ms=now_ms,
                reason=reason,
            ),
        )
        return replace(
            old_record,
            lifecycle_state=MemoryLifecycleState.SUPERSEDED,
            superseded_by_id=new_memory_id,
            version=old_record.version + 1,
            version_history=hist,
            updated_at_ms=now_ms,
        )

    def mark_outdated(self, record: MemoryRecord, *, now_ms: int, reason: str = "Marked outdated.") -> MemoryRecord:
        hist = record.version_history + (
            MemoryVersionEntry(
                version=record.version + 1,
                content=record.content,
                lifecycle_state=MemoryLifecycleState.OUTDATED.value,
                updated_at_ms=now_ms,
                reason=reason,
            ),
        )
        return replace(
            record,
            lifecycle_state=MemoryLifecycleState.OUTDATED,
            version=record.version + 1,
            version_history=hist,
            updated_at_ms=now_ms,
        )

    def mark_deleted(self, record: MemoryRecord, *, now_ms: int) -> MemoryRecord:
        hist = record.version_history + (
            MemoryVersionEntry(
                version=record.version + 1,
                content=record.content,
                lifecycle_state=MemoryLifecycleState.DELETED.value,
                updated_at_ms=now_ms,
                reason="Deleted by user.",
            ),
        )
        return replace(
            record,
            lifecycle_state=MemoryLifecycleState.DELETED,
            deleted_at_ms=now_ms,
            updated_at_ms=now_ms,
            version=record.version + 1,
            version_history=hist,
        )

    def apply_retention_update(
        self,
        record: MemoryRecord,
        *,
        policy: MemoryRetentionPolicy,
        now_ms: int,
    ) -> MemoryRecord:
        ttl = policy.ttl_ms()
        expires_at = (now_ms + ttl) if ttl else None
        return replace(
            record,
            retention_policy=policy,
            expires_at_ms=expires_at,
            updated_at_ms=now_ms,
        )

    def refresh_access(self, record: MemoryRecord, now_ms: int) -> MemoryRecord:
        updated = replace(
            record,
            access_count=record.access_count + 1,
            last_accessed_at_ms=now_ms,
        )
        new_importance = self._scorer.compute_decayed_importance(updated, now_ms)
        return replace(updated, importance_score=new_importance)
