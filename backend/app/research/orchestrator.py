from __future__ import annotations

from dataclasses import replace
import re
import threading
import time
from typing import Any, Callable
import uuid

from app.conversation_intel.engine import ConversationIntelligenceEngine
from app.knowledge.engine import KnowledgeEngine
from app.research.evidence import EvidenceAndClaimEngine
from app.research.intent import ResearchIntentAnalyzer
from app.research.models import (
    EvidenceStatus,
    KnowledgeIngestionProposal,
    ProposalApprovalState,
    ResearchBounds,
    ResearchDomain,
    ResearchLifecycleState,
    ResearchTaskResult,
)
from app.research.quality import SourceQualityAssessor
from app.research.retrieval import (
    CuratedReferenceEntry,
    KnowledgeEngineSourceAdapter,
    ProjectReferenceSourceAdapter,
    PublicWebSearchSlotAdapter,
    SourceRetrievalAdapter,
    SourceRetrievalCoordinator,
    UserDocumentSourceAdapter,
    WebSearchTransport,
)
from app.research.synthesis import GroundedAnswerSynthesizer
from app.schemas.contracts import ContextTurn


_PRIVATE_PII_REDACTION = re.compile(
    r"(?:my (?:name|email|phone|password|token|secret|address|salary|medical|doctor|wife|husband) is [^.;\n]+|"
    r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}|"
    r"\b(?:AIza|sk-|gsk_)[A-Za-z0-9_-]{8,}\b)",
    re.IGNORECASE,
)


class ResearchIntelligenceEngine:
    """
    Bounded, provider-independent, owner-isolated Research Intelligence Engine.
    Coordinates intent classification, decomposition, privacy-safe follow-up rewriting,
    adapter retrieval, source quality scoring, evidence/claim analysis, grounded synthesis,
    cancellation, partial results, and explicit Knowledge Library ingestion approval.
    """

    def __init__(
        self,
        *,
        knowledge_engine: KnowledgeEngine | None = None,
        conversation_intel_engine: ConversationIntelligenceEngine | None = None,
        curated_entries: tuple[CuratedReferenceEntry, ...] = (),
        web_search_transport: WebSearchTransport | None = None,
        bounds: ResearchBounds = ResearchBounds(),
        now_ms_fn: Callable[[], int] | None = None,
    ) -> None:
        self._knowledge_engine = knowledge_engine
        self._conversation_intel_engine = conversation_intel_engine
        self._bounds = bounds
        self._now_ms_fn = now_ms_fn or (lambda: int(time.time() * 1000))
        self.intent_analyzer = ResearchIntentAnalyzer()
        self.quality_assessor = SourceQualityAssessor()
        self.evidence_engine = EvidenceAndClaimEngine()
        self.synthesizer = GroundedAnswerSynthesizer()

        adapters: list[SourceRetrievalAdapter] = [
            KnowledgeEngineSourceAdapter(knowledge_engine),
            ProjectReferenceSourceAdapter(curated_entries),
            PublicWebSearchSlotAdapter(web_search_transport),
        ]
        self._retrieval = SourceRetrievalCoordinator(
            adapters=adapters,
            bounds=bounds,
            now_ms_fn=self._now_ms_fn,
        )
        self._lock = threading.RLock()
        self._tasks: dict[str, ResearchTaskResult] = {}
        self._cancelled_task_ids: set[str] = set()
        self._proposals: dict[str, KnowledgeIngestionProposal] = {}

    def shutdown(self, wait: bool = False) -> None:
        self._retrieval.shutdown(wait=wait)

    def sanitize_external_query(
        self,
        raw_query: str,
        *,
        history: tuple[ContextTurn, ...] = (),
        active_topic_hint: str | None = None,
    ) -> str:
        """
        Resolves follow-up pronouns conservatively using ONLY non-private recent topic text,
        never injecting personal/PII/memory items into external search queries.
        """
        cleaned = _PRIVATE_PII_REDACTION.sub("[redacted]", (raw_query or "").strip())
        if active_topic_hint and len(cleaned.split()) <= 10:
            if any(tok in cleaned.lower().split() for tok in ("it", "its", "they", "their", "those", "them", "both")):
                safe_topic = _PRIVATE_PII_REDACTION.sub("", active_topic_hint).strip()[:90]
                if safe_topic:
                    cleaned = f"{safe_topic} — {cleaned}"
        elif history and any(tok in cleaned.lower().split() for tok in ("it", "its", "they", "their", "those", "them")):
            last_user = next((t.content for t in reversed(history) if t.role == "user"), "")
            safe_prev = _PRIVATE_PII_REDACTION.sub("", last_user).strip()[:90]
            if safe_prev and safe_prev.lower() != cleaned.lower():
                cleaned = f"{safe_prev} ({cleaned})"
        return " ".join(cleaned.split())[:260]

    def investigate(
        self,
        *,
        owner_uid: str,
        query: str,
        task_id: str | None = None,
        history: tuple[ContextTurn, ...] = (),
        active_topic_hint: str | None = None,
        user_supplied_sources: tuple[dict[str, Any], ...] = (),
        force_research: bool = True,
        pre_cancelled: bool = False,
    ) -> ResearchTaskResult:
        started_ms = self._now_ms_fn()
        tid = task_id or f"rsh_{uuid.uuid4().hex[:12]}"
        if pre_cancelled:
            with self._lock:
                self._cancelled_task_ids.add(tid)

        stage_history: list[str] = [ResearchLifecycleState.RESEARCHING.value]

        intel_hint: dict[str, str] | None = None
        derived_topic = active_topic_hint
        if self._conversation_intel_engine is not None and query.strip():
            analysis = self._conversation_intel_engine.analyze_only(
                owner_uid=owner_uid,
                conversation_id="research_intent",
                user_message=query,
                history=history,
            )
            if analysis.style_plan.recommended_tone.value in {"direct_concise", "structured_analytical", "analytical"}:
                intel_hint = {"intent_bias": "analytical"}
            if not derived_topic and (analysis.resolved_referent or analysis.active_topic):
                derived_topic = analysis.resolved_referent or analysis.active_topic

        safe_query = self.sanitize_external_query(
            query,
            history=history,
            active_topic_hint=derived_topic,
        )
        intent = self.intent_analyzer.analyze(
            safe_query,
            history=history,
            bounds=self._bounds,
            force_research=force_research,
            conversation_intel_hint=intel_hint,
        )

        extra_adapters: list[SourceRetrievalAdapter] = []
        if user_supplied_sources:
            extra_adapters.append(UserDocumentSourceAdapter(user_supplied_sources))

        if not intent.should_research:
            now_ms = self._now_ms_fn()
            skipped = ResearchTaskResult(
                task_id=tid,
                owner_uid=owner_uid,
                query=query,
                sanitized_external_query=safe_query,
                lifecycle_state=ResearchLifecycleState.COMPLETED,
                stage_history=tuple(stage_history + [ResearchLifecycleState.COMPLETED.value]),
                intent=intent,
                sub_questions=(),
                sources=(),
                claims=(),
                answer_markdown="Standard conversational request; multi-source web research skipped.",
                overall_evidence_status=EvidenceStatus.INSUFFICIENT_EVIDENCE,
                adapter_statuses=tuple(a.status() for a in self._retrieval._adapters),
                unavailable_adapters=(),
                partial_warnings=(),
                citation_coverage_ratio=0.0,
                from_cache=False,
                latency_ms=max(0, now_ms - started_ms),
                created_at_ms=started_ms,
                updated_at_ms=now_ms,
            )
            with self._lock:
                self._tasks[tid] = skipped
            return skipped

        queries = intent.recommended_sub_questions or (safe_query,)
        try:
            batch = self._retrieval.retrieve(
                owner_uid=owner_uid,
                queries=queries,
                extra_adapters=extra_adapters,
                cancelled_flag=lambda: tid in self._cancelled_task_ids,
            )
        except InterruptedError:
            now_ms = self._now_ms_fn()
            cancelled = ResearchTaskResult(
                task_id=tid,
                owner_uid=owner_uid,
                query=query,
                sanitized_external_query=safe_query,
                lifecycle_state=ResearchLifecycleState.CANCELLED,
                stage_history=tuple(stage_history + [ResearchLifecycleState.CANCELLED.value]),
                intent=intent,
                sub_questions=queries,
                sources=(),
                claims=(),
                answer_markdown="Research was cancelled before synthesis completed.",
                overall_evidence_status=EvidenceStatus.INSUFFICIENT_EVIDENCE,
                adapter_statuses=tuple(a.status() for a in self._retrieval._adapters),
                unavailable_adapters=(),
                partial_warnings=("Cancelled by user request.",),
                citation_coverage_ratio=0.0,
                from_cache=False,
                latency_ms=max(0, now_ms - started_ms),
                created_at_ms=started_ms,
                updated_at_ms=now_ms,
            )
            with self._lock:
                self._tasks[tid] = cancelled
            return cancelled

        stage_history.append(ResearchLifecycleState.REVIEWING_SOURCES.value)
        now_review = self._now_ms_fn()
        assessed = [
            self.quality_assessor.assess(
                src,
                query=safe_query,
                domain=intent.domain,
                is_time_sensitive=intent.is_time_sensitive,
                now_ms=now_review,
            )
            for src in batch.sources
        ]
        ranked_sources = self.quality_assessor.deduplicate_and_rank(
            assessed,
            limit=self._bounds.max_total_sources,
        )

        stage_history.append(ResearchLifecycleState.COMPARING_EVIDENCE.value)
        claims, overall_status = self.evidence_engine.extract_claims(
            query=safe_query,
            sub_questions=queries,
            sources=ranked_sources,
            is_time_sensitive=intent.is_time_sensitive,
        )

        stage_history.append(ResearchLifecycleState.PREPARING_FINDINGS.value)
        answer_md, coverage = self.synthesizer.synthesize(
            query=safe_query,
            sources=ranked_sources,
            claims=claims,
            overall_status=overall_status,
            unavailable_adapters=batch.unavailable_adapters,
            partial_warnings=batch.warnings,
        )

        if batch.warnings and ranked_sources:
            final_state = ResearchLifecycleState.PARTIALLY_COMPLETED
        elif not ranked_sources and batch.warnings:
            final_state = ResearchLifecycleState.FAILED
        elif batch.unavailable_adapters and not ranked_sources:
            final_state = ResearchLifecycleState.PARTIALLY_COMPLETED
        else:
            final_state = ResearchLifecycleState.COMPLETED
        stage_history.append(final_state.value)

        now_end = self._now_ms_fn()
        result = ResearchTaskResult(
            task_id=tid,
            owner_uid=owner_uid,
            query=query,
            sanitized_external_query=safe_query,
            lifecycle_state=final_state,
            stage_history=tuple(stage_history),
            intent=intent,
            sub_questions=queries,
            sources=tuple(ranked_sources),
            claims=tuple(claims),
            answer_markdown=answer_md,
            overall_evidence_status=overall_status,
            adapter_statuses=tuple(batch.adapter_statuses),
            unavailable_adapters=tuple(batch.unavailable_adapters),
            partial_warnings=tuple(batch.warnings),
            citation_coverage_ratio=coverage,
            from_cache=batch.from_cache,
            latency_ms=max(0, now_end - started_ms),
            created_at_ms=started_ms,
            updated_at_ms=now_end,
            error_message="; ".join(batch.warnings) if final_state == ResearchLifecycleState.FAILED else "",
        )
        with self._lock:
            self._tasks[tid] = result
        return result

    def cancel_task(self, owner_uid: str, task_id: str) -> dict[str, Any]:
        with self._lock:
            self._cancelled_task_ids.add(task_id)
            existing = self._tasks.get(task_id)
            if existing is None:
                return {"task_id": task_id, "cancelled": True, "detail": "Cancellation requested."}
            if existing.owner_uid != owner_uid:
                raise PermissionError("Cannot cancel another owner's research task.")
            updated = replace(
                existing,
                lifecycle_state=ResearchLifecycleState.CANCELLED,
                stage_history=existing.stage_history + (ResearchLifecycleState.CANCELLED.value,),
                updated_at_ms=self._now_ms_fn(),
            )
            self._tasks[task_id] = updated
            return {"task_id": task_id, "cancelled": True, "task": updated.to_dict()}

    def propose_knowledge_ingestion(self, owner_uid: str, task_id: str) -> KnowledgeIngestionProposal:
        with self._lock:
            task = self._tasks.get(task_id)
            if task is None:
                raise KeyError(f"Research task '{task_id}' not found.")
            if task.owner_uid != owner_uid:
                raise PermissionError("Cannot propose knowledge from another owner's research task.")
            if not task.sources:
                raise ValueError("Cannot propose Knowledge Library entry when zero verified sources were retrieved.")

            pub_dates = [s.published_at for s in task.sources if s.published_at]
            urls = tuple(s.url for s in task.sources if s.url)
            pid = f"prop_{uuid.uuid4().hex[:10]}"
            proposal = KnowledgeIngestionProposal(
                proposal_id=pid,
                owner_uid=owner_uid,
                task_id=task_id,
                title=f"Research Note: {task.sanitized_external_query[:100]}",
                summary_markdown=task.answer_markdown,
                source_urls=urls,
                citation_count=len(task.sources),
                retrieved_at_ms=task.updated_at_ms,
                published_at=pub_dates[0] if pub_dates else None,
            )
            self._proposals[pid] = proposal
            return proposal

    def approve_knowledge_ingestion(
        self,
        *,
        owner_uid: str,
        proposal_id: str,
        approved: bool,
        collection_id: str | None = None,
    ) -> KnowledgeIngestionProposal:
        with self._lock:
            proposal = self._proposals.get(proposal_id)
            if proposal is None:
                raise KeyError(f"Proposal '{proposal_id}' not found.")
            if proposal.owner_uid != owner_uid:
                raise PermissionError("Cannot approve another owner's knowledge proposal.")
            if not approved:
                rejected = replace(proposal, approval_state=ProposalApprovalState.REJECTED)
                self._proposals[proposal_id] = rejected
                return rejected
            if self._knowledge_engine is None:
                raise RuntimeError("KnowledgeEngine is not configured for ingestion.")

            # Check existing document by matching title for clean versioned update/deduplication
            existing_docs = self._knowledge_engine.store.list_documents(owner_uid, include_inactive=False)
            matching = next((d for d in existing_docs if d.title == proposal.title), None)
            content = (
                f"# {proposal.title}\n\n"
                f"Origin: EXTERNAL_RESEARCH\n"
                f"Retrieved Timestamp (ms): {proposal.retrieved_at_ms}\n"
                f"Publication Date: {proposal.published_at or 'Not reported'}\n"
                f"Source URLs: {', '.join(proposal.source_urls) if proposal.source_urls else 'User supplied'}\n\n"
                f"{proposal.summary_markdown}"
            )
            ingest_result = self._knowledge_engine.ingest_document(
                owner_uid=owner_uid,
                filename=f"research_{proposal.task_id}.md",
                raw_bytes=content.encode("utf-8"),
                collection_id=collection_id,
                title_override=proposal.title,
                doc_id_to_update=matching.doc_id if matching else None,
            )
            dedup_label = (
                "duplicate_skipped"
                if ingest_result.duplicate_detected
                else ("version_updated" if matching else "created")
            )
            approved_prop = replace(
                proposal,
                approval_state=ProposalApprovalState.APPROVED,
                ingested_doc_id=ingest_result.document.doc_id,
                ingested_version=ingest_result.document.version,
                dedup_action=dedup_label,
            )
            self._proposals[proposal_id] = approved_prop
            return approved_prop

    def list_proposals(self, owner_uid: str) -> list[KnowledgeIngestionProposal]:
        with self._lock:
            return [p for p in self._proposals.values() if p.owner_uid == owner_uid]

    def get_diagnostics(self, owner_uid: str) -> dict[str, Any]:
        with self._lock:
            owned = [t for t in self._tasks.values() if t.owner_uid == owner_uid]
            owned.sort(key=lambda t: t.updated_at_ms, reverse=True)
            total_sources = sum(len(t.sources) for t in owned)
            failed_count = sum(1 for t in owned if t.lifecycle_state == ResearchLifecycleState.FAILED)
            partial_count = sum(1 for t in owned if t.lifecycle_state == ResearchLifecycleState.PARTIALLY_COMPLETED)
            avg_latency = int(sum(t.latency_ms for t in owned) / len(owned)) if owned else 0
            avg_cov = round(sum(t.citation_coverage_ratio for t in owned) / len(owned), 3) if owned else 0.0
            return {
                "contract_version": "v1",
                "status": "active",
                "provider_independent": True,
                "adapters": [a.status().to_dict() for a in self._retrieval._adapters],
                "total_research_tasks": len(owned),
                "total_sources_retrieved": total_sources,
                "failed_tasks_count": failed_count,
                "partial_tasks_count": partial_count,
                "average_latency_ms": avg_latency,
                "average_citation_coverage": avg_cov,
                "pending_proposals_count": len([p for p in self._proposals.values() if p.owner_uid == owner_uid and p.approval_state == ProposalApprovalState.PENDING_REVIEW]),
                "recent_tasks": [t.to_dict() for t in owned[:6]],
            }

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            task_ids = [tid for tid, t in self._tasks.items() if t.owner_uid == owner_uid]
            for tid in task_ids:
                del self._tasks[tid]
                self._cancelled_task_ids.discard(tid)
            prop_ids = [pid for pid, p in self._proposals.items() if p.owner_uid == owner_uid]
            for pid in prop_ids:
                del self._proposals[pid]
            cache_cleared = self._retrieval.clear_owner_cache(owner_uid)
            return len(task_ids) + len(prop_ids) + cache_cleared
