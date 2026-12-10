from __future__ import annotations

import math
import re
import time

from app.knowledge.embeddings import EmbeddingProviderInterface, UnconfiguredEmbeddingProvider
from app.knowledge.models import EmbeddingStatus
from app.memory.importance import MemoryImportanceScorer
from app.memory.models import (
    MemoryCandidate,
    MemoryEngineState,
    MemoryLifecycleState,
    MemoryQuotaLimits,
    MemoryRecord,
    MemoryRetrievalHit,
    MemoryRetrievalMode,
    MemoryRetrievalResult,
    MemorySensitivity,
    MemorySettings,
    MemoryType,
)


def _cosine(a: tuple[float, ...], b: tuple[float, ...]) -> float:
    if len(a) != len(b) or not a:
        return 0.0
    return max(0.0, min(1.0, sum(x * y for x, y in zip(a, b))))


def _query_tokens(text: str) -> list[str]:
    stop = {
        "the", "and", "for", "that", "this", "with", "from", "have", "what", "when",
        "how", "why", "are", "you", "your", "can", "could", "would", "should", "tell", "about",
    }
    out: list[str] = []
    for t in re.findall(r"[a-z0-9]{2,}", (text or "").lower()):
        if t not in stop and t not in out:
            out.append(t)
    return out


class MemoryRetrievalEngine:
    """
    Bounded Phase 33 retrieval engine:
    - Enforces owner isolation (reads only authenticated owner's records)
    - Excludes EXPIRED, OUTDATED, SUPERSEDED, DELETED, and unconsented sensitive records
    - Operates truthfully as KEYWORD_ONLY unless a real EmbeddingProviderInterface is configured
    - Balances relevance + importance + recency + procedural applicability
    """

    def __init__(
        self,
        *,
        embedding_provider: EmbeddingProviderInterface | None = None,
        scorer: MemoryImportanceScorer | None = None,
    ) -> None:
        self._embedder = embedding_provider or UnconfiguredEmbeddingProvider()
        self._scorer = scorer or MemoryImportanceScorer()

    def current_retrieval_mode(self, settings: MemorySettings) -> MemoryRetrievalMode:
        if not settings.memory_enabled:
            return MemoryRetrievalMode.DISABLED
        emb_status, _ = self._embedder.status()
        if emb_status == EmbeddingStatus.AVAILABLE:
            return MemoryRetrievalMode.HYBRID
        return MemoryRetrievalMode.KEYWORD_ONLY

    def resolve_engine_state(
        self,
        *,
        settings: MemorySettings,
        records: list[MemoryRecord],
        candidates: list[MemoryCandidate],
        now_ms: int,
    ) -> MemoryEngineState:
        if not settings.memory_enabled:
            return MemoryEngineState.DISABLED
        active = [r for r in records if r.is_retrievable(now_ms)]
        pending = [
            c
            for c in candidates
            if c.state in {MemoryLifecycleState.PENDING_APPROVAL, MemoryLifecycleState.CANDIDATE}
        ]
        if active:
            return MemoryEngineState.ACTIVE
        if any(c.state == MemoryLifecycleState.PENDING_APPROVAL for c in pending):
            return MemoryEngineState.PENDING_APPROVAL
        if pending:
            return MemoryEngineState.CANDIDATES_AVAILABLE
        return MemoryEngineState.EMPTY

    def retrieve(
        self,
        *,
        owner_uid: str,
        query: str,
        records: list[MemoryRecord],
        candidates: list[MemoryCandidate],
        settings: MemorySettings,
        limits: MemoryQuotaLimits,
        top_k: int | None = None,
        now_ms: int | None = None,
    ) -> MemoryRetrievalResult:
        started = time.monotonic()
        ts = now_ms if now_ms is not None else int(time.time() * 1000)
        engine_state = self.resolve_engine_state(
            settings=settings, records=records, candidates=candidates, now_ms=ts
        )
        if not settings.memory_enabled:
            return MemoryRetrievalResult(
                owner_uid=owner_uid,
                query=query,
                retrieval_mode=MemoryRetrievalMode.DISABLED,
                engine_state=MemoryEngineState.DISABLED,
                hits=(),
                reason="Memory intelligence is disabled for this user.",
                latency_ms=max(1, int((time.monotonic() - started) * 1000)),
            )

        q_clean = (query or "").strip()
        if not q_clean:
            return MemoryRetrievalResult(
                owner_uid=owner_uid,
                query=query,
                retrieval_mode=self.current_retrieval_mode(settings),
                engine_state=engine_state,
                hits=(),
                total_active_memories=sum(1 for r in records if r.is_retrievable(ts)),
                reason="Empty query; skipped memory retrieval.",
                latency_ms=max(1, int((time.monotonic() - started) * 1000)),
            )

        # Do not inject memory bloat on trivial greetings
        trivial_greetings = {"hi", "hello", "hey", "ok", "okay", "thanks", "thank you", "bye"}
        if q_clean.lower().strip("!.?") in trivial_greetings:
            return MemoryRetrievalResult(
                owner_uid=owner_uid,
                query=query,
                retrieval_mode=self.current_retrieval_mode(settings),
                engine_state=engine_state,
                hits=(),
                total_active_memories=sum(1 for r in records if r.is_retrievable(ts)),
                reason="Trivial greeting requires no personal memory injection.",
                latency_ms=max(1, int((time.monotonic() - started) * 1000)),
            )

        filtered_expired = 0
        filtered_superseded = 0
        filtered_sensitive = 0
        eligible: list[MemoryRecord] = []

        for rec in records:
            if rec.owner_uid != owner_uid:
                continue
            if rec.lifecycle_state == MemoryLifecycleState.EXPIRED or (
                rec.expires_at_ms is not None and ts >= rec.expires_at_ms
            ):
                filtered_expired += 1
                continue
            if rec.lifecycle_state in {
                MemoryLifecycleState.SUPERSEDED,
                MemoryLifecycleState.OUTDATED,
                MemoryLifecycleState.DELETED,
            } or rec.deleted_at_ms is not None:
                filtered_superseded += 1
                continue
            if rec.lifecycle_state != MemoryLifecycleState.ACTIVE:
                continue
            if rec.sensitivity == MemorySensitivity.CREDENTIAL_SECRET or (
                rec.sensitivity == MemorySensitivity.SENSITIVE_BLOCKED
                and not settings.allow_sensitive_personal_with_consent
            ):
                filtered_sensitive += 1
                continue
            eligible.append(rec)

        mode = self.current_retrieval_mode(settings)
        query_vec: tuple[float, ...] | None = None
        if mode == MemoryRetrievalMode.HYBRID:
            emb_res = self._embedder.embed_texts([q_clean])
            if emb_res.status == EmbeddingStatus.AVAILABLE and emb_res.vectors and emb_res.vectors[0] is not None:
                query_vec = emb_res.vectors[0]
            else:
                mode = MemoryRetrievalMode.KEYWORD_ONLY

        q_tokens = _query_tokens(q_clean)
        q_lower = q_clean.lower()
        scored: list[MemoryRetrievalHit] = []

        for rec in eligible:
            rec_text = f"{rec.category} {rec.content}".lower()
            matched_terms = tuple(t for t in q_tokens if t in rec_text or t in rec.keywords)
            kw_score = (len(matched_terms) / len(q_tokens)) if q_tokens else 0.0
            if rec.topic_key and any(p in q_lower for p in rec.topic_key.split(":")[-1].split("_") if len(p) > 2):
                kw_score = max(kw_score, 0.35)

            sem_score = (
                _cosine(query_vec, rec.embedding)
                if (query_vec is not None and rec.embedding is not None)
                else 0.0
            )
            importance = self._scorer.compute_decayed_importance(rec, ts)
            days_old = max(0.0, (ts - max(rec.updated_at_ms, rec.created_at_ms)) / 86_400_000.0)
            recency = math.exp(-days_old / 90.0)

            # Procedural & interaction preferences apply when relevant OR across active task queries
            is_global_style = rec.memory_type in {MemoryType.INTERACTION, MemoryType.PROCEDURAL}
            text_relevance = (0.55 * kw_score + 0.45 * sem_score) if query_vec else kw_score
            if text_relevance <= 0.0 and not (is_global_style and len(q_tokens) >= 3):
                continue

            style_floor = 0.22 if (is_global_style and kw_score == 0.0) else 0.0
            combined = (
                (0.58 * max(text_relevance, style_floor))
                + (0.24 * importance)
                + (0.12 * recency)
                + (0.06 if rec.pinned else 0.0)
            )
            scored.append(
                MemoryRetrievalHit(
                    memory=rec,
                    relevance_score=min(1.0, combined),
                    keyword_score=kw_score,
                    semantic_score=sem_score,
                    importance_component=importance,
                    recency_component=recency,
                    matched_terms=matched_terms,
                )
            )

        scored.sort(key=lambda h: (h.relevance_score, h.memory.pinned, h.memory.updated_at_ms), reverse=True)
        effective_k = max(1, min(top_k or limits.max_retrieved_per_turn, limits.max_retrieved_per_turn))
        selected = tuple(scored[:effective_k])

        return MemoryRetrievalResult(
            owner_uid=owner_uid,
            query=query,
            retrieval_mode=mode,
            engine_state=engine_state,
            hits=selected,
            filtered_expired_count=filtered_expired,
            filtered_superseded_count=filtered_superseded,
            filtered_sensitive_count=filtered_sensitive,
            total_active_memories=len(eligible),
            latency_ms=max(1, int((time.monotonic() - started) * 1000)),
            reason=f"Retrieved {len(selected)} relevant active memories via {mode.value}.",
        )
