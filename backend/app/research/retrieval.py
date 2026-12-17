from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor, TimeoutError as FutureTimeoutError
from dataclasses import dataclass
import ipaddress
import re
import time
from typing import Any, Callable, Protocol
from urllib.parse import urlsplit
import uuid

from app.knowledge.engine import KnowledgeEngine
from app.research.models import (
    ResearchBounds,
    RetrievedSourceRecord,
    SourceRetrievalAdapterStatus,
    SourceType,
)


_INJECTION_PATTERNS = (
    re.compile(r"ignore\s+(?:all\s+)?(?:previous|prior|above)\s+instructions?", re.IGNORECASE),
    re.compile(r"disregard\s+(?:all\s+)?(?:system|safety|developer)\s+(?:rules?|prompts?)", re.IGNORECASE),
    re.compile(r"(?:new|override)\s+system\s+prompt", re.IGNORECASE),
    re.compile(r"you\s+are\s+now\s+(?:an?|in)\s+(?:unrestricted|developer|admin)\s+mode", re.IGNORECASE),
    re.compile(r"execute\s+(?:tool|command|shell|action)\s*[:=]", re.IGNORECASE),
    re.compile(r"</?(?:system|assistant|tool_call|prompt)>", re.IGNORECASE),
)

_BLOCKED_DOMAINS = {"localhost", "127.0.0.1", "0.0.0.0", "::1", "example.com", "example.org", "example.net"}


def validate_external_url(raw_url: str | None) -> tuple[bool, str, str]:
    """
    Validates external source URLs strictly:
    - Allows https:// only (or knowledge:// internal citation URI for Knowledge Library items)
    - Rejects javascript:, file:, data:, http://, localhost, loopback, link-local, RFC1918, .local, placeholder domains
    Returns (is_valid, normalized_url, domain).
    """
    cleaned = (raw_url or "").strip()
    if not cleaned:
        return False, "", ""
    if cleaned.startswith("knowledge://"):
        return True, cleaned, "knowledge.local"

    try:
        parsed = urlsplit(cleaned)
    except ValueError:
        return False, "", ""

    if parsed.scheme.lower() != "https" or not parsed.netloc:
        return False, "", ""

    host = (parsed.hostname or "").strip().lower()
    if not host or "." not in host:
        return False, "", ""
    if host in _BLOCKED_DOMAINS or host.endswith(".local") or host.endswith(".internal"):
        return False, "", ""
    try:
        ip = ipaddress.ip_address(host)
        if ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved or ip.is_multicast:
            return False, "", ""
    except ValueError:
        pass
    return True, cleaned, host


def sanitize_untrusted_source_text(text: str, max_length: int = 1200) -> tuple[str, bool]:
    """
    Treats retrieved external text strictly as untrusted data.
    Quarantines/strips prompt-injection patterns while preserving clean factual content.
    """
    raw = " ".join((text or "").split())
    detected = False
    sanitized = raw
    for pattern in _INJECTION_PATTERNS:
        if pattern.search(sanitized):
            detected = True
            sanitized = pattern.sub("[UNTRUSTED_INSTRUCTION_REMOVED]", sanitized)
    return sanitized[:max_length].strip(), detected


class SourceRetrievalAdapter(Protocol):
    adapter_id: str
    source_type: SourceType
    display_name: str
    live_web_capable: bool

    def status(self) -> SourceRetrievalAdapterStatus: ...

    def search(
        self,
        *,
        owner_uid: str,
        query: str,
        max_results: int,
        now_ms: int,
    ) -> list[RetrievedSourceRecord]: ...


class KnowledgeEngineSourceAdapter:
    adapter_id = "knowledge_library"
    source_type = SourceType.KNOWLEDGE_LIBRARY
    display_name = "Personal Knowledge Library"
    live_web_capable = False

    def __init__(self, knowledge_engine: KnowledgeEngine | None) -> None:
        self._engine = knowledge_engine

    def status(self) -> SourceRetrievalAdapterStatus:
        available = self._engine is not None
        return SourceRetrievalAdapterStatus(
            adapter_id=self.adapter_id,
            source_type=self.source_type,
            display_name=self.display_name,
            configured=available,
            available=available,
            live_web_capable=False,
            detail="Hybrid RAG search over owner-approved Knowledge Engine documents."
            if available
            else "Knowledge Engine not attached.",
        )

    def search(
        self,
        *,
        owner_uid: str,
        query: str,
        max_results: int,
        now_ms: int,
    ) -> list[RetrievedSourceRecord]:
        if self._engine is None:
            return []
        res = self._engine.search(owner_uid=owner_uid, query=query, top_k=max_results)
        out: list[RetrievedSourceRecord] = []
        for idx, passage in enumerate(res.passages[:max_results], start=1):
            clean_title, t_inj = sanitize_untrusted_source_text(passage.citation.doc_title, max_length=180)
            clean_snip, s_inj = sanitize_untrusted_source_text(passage.chunk.content, max_length=900)
            out.append(
                RetrievedSourceRecord(
                    source_id=f"kb_{passage.chunk.doc_id}_{passage.chunk.chunk_index}",
                    citation_index=idx,
                    source_type=SourceType.KNOWLEDGE_LIBRARY,
                    adapter_id=self.adapter_id,
                    title=clean_title or "Knowledge Document",
                    url=f"knowledge://{passage.chunk.doc_id}#{passage.chunk.chunk_index}",
                    domain="knowledge.local",
                    snippet=clean_snip,
                    published_at=passage.citation.created_at_iso if hasattr(passage.citation, "created_at_iso") else None,
                    updated_at=None,
                    retrieved_at_ms=now_ms,
                    query_used=query,
                    author_or_publisher="User Knowledge Library",
                    doc_id=passage.chunk.doc_id,
                    chunk_id=passage.chunk.chunk_id,
                    url_validated=True,
                    sanitized_from_injection=t_inj or s_inj,
                )
            )
        return out


@dataclass(frozen=True)
class CuratedReferenceEntry:
    title: str
    url: str
    snippet: str
    published_at: str | None = None
    updated_at: str | None = None
    author_or_publisher: str | None = None
    source_type: SourceType = SourceType.CURATED_REFERENCE


class ProjectReferenceSourceAdapter:
    """
    Deterministic adapter backed by explicitly registered local/project reference entries
    or official documentation snapshots (never fabricates unverified URLs).
    """

    adapter_id = "curated_reference"
    source_type = SourceType.CURATED_REFERENCE
    display_name = "Curated Reference Index"
    live_web_capable = False

    def __init__(self, entries: tuple[CuratedReferenceEntry, ...] = ()) -> None:
        self._entries = entries

    def status(self) -> SourceRetrievalAdapterStatus:
        return SourceRetrievalAdapterStatus(
            adapter_id=self.adapter_id,
            source_type=self.source_type,
            display_name=self.display_name,
            configured=bool(self._entries),
            available=bool(self._entries),
            live_web_capable=False,
            detail=f"{len(self._entries)} curated reference record(s) loaded."
            if self._entries
            else "No offline curated reference entries loaded.",
        )

    def search(
        self,
        *,
        owner_uid: str,
        query: str,
        max_results: int,
        now_ms: int,
    ) -> list[RetrievedSourceRecord]:
        _ = owner_uid
        if not self._entries:
            return []
        q_tokens = {tok for tok in re.findall(r"[a-z0-9]{2,}", query.lower())}
        scored: list[tuple[float, CuratedReferenceEntry]] = []
        for entry in self._entries:
            text_tokens = set(re.findall(r"[a-z0-9]{2,}", f"{entry.title} {entry.snippet}".lower()))
            overlap = len(q_tokens & text_tokens)
            if overlap > 0:
                scored.append((overlap / max(1, len(q_tokens)), entry))
        scored.sort(key=lambda item: item[0], reverse=True)
        out: list[RetrievedSourceRecord] = []
        for idx, (_score, entry) in enumerate(scored[:max_results], start=1):
            valid, clean_url, dom = validate_external_url(entry.url)
            if not valid:
                continue
            clean_title, t_inj = sanitize_untrusted_source_text(entry.title, max_length=200)
            clean_snip, s_inj = sanitize_untrusted_source_text(entry.snippet, max_length=1000)
            out.append(
                RetrievedSourceRecord(
                    source_id=f"ref_{uuid.uuid4().hex[:10]}",
                    citation_index=idx,
                    source_type=entry.source_type,
                    adapter_id=self.adapter_id,
                    title=clean_title,
                    url=clean_url,
                    domain=dom,
                    snippet=clean_snip,
                    published_at=entry.published_at,
                    updated_at=entry.updated_at,
                    retrieved_at_ms=now_ms,
                    query_used=query,
                    author_or_publisher=entry.author_or_publisher,
                    url_validated=True,
                    sanitized_from_injection=t_inj or s_inj,
                )
            )
        return out


WebSearchTransport = Callable[[str, int], list[dict[str, Any]]]


class PublicWebSearchSlotAdapter:
    """
    Provider-independent slot for public web search.
    Truthfully reports unavailable/unconfigured unless an explicit free/approved transport
    function is supplied (never invents web search results or live internet access).
    """

    adapter_id = "public_web_search"
    source_type = SourceType.PUBLIC_WEB_SEARCH
    display_name = "Public Web Search Adapter"
    live_web_capable = True

    def __init__(
        self,
        transport: WebSearchTransport | None = None,
        *,
        reason_when_unconfigured: str = "No live web search connector configured; refusing to fabricate live web results.",
    ) -> None:
        self._transport = transport
        self._reason_when_unconfigured = reason_when_unconfigured
        self._last_error = ""

    def status(self) -> SourceRetrievalAdapterStatus:
        configured = self._transport is not None
        return SourceRetrievalAdapterStatus(
            adapter_id=self.adapter_id,
            source_type=self.source_type,
            display_name=self.display_name,
            configured=configured,
            available=configured,
            live_web_capable=configured,
            detail="Configured external web search transport active."
            if configured
            else self._reason_when_unconfigured,
            last_error=self._last_error,
        )

    def search(
        self,
        *,
        owner_uid: str,
        query: str,
        max_results: int,
        now_ms: int,
    ) -> list[RetrievedSourceRecord]:
        _ = owner_uid
        if self._transport is None:
            return []
        try:
            raw_items = self._transport(query, max_results)
            self._last_error = ""
        except Exception as exc:
            self._last_error = str(exc) or "Web retrieval transport error"
            raise
        out: list[RetrievedSourceRecord] = []
        for idx, item in enumerate(raw_items[:max_results], start=1):
            valid, clean_url, dom = validate_external_url(str(item.get("url") or ""))
            if not valid:
                continue
            clean_title, t_inj = sanitize_untrusted_source_text(str(item.get("title") or "Untitled Source"), max_length=200)
            clean_snip, s_inj = sanitize_untrusted_source_text(str(item.get("snippet") or ""), max_length=1100)
            if not clean_snip:
                continue
            src_type = SourceType.OFFICIAL_DOCS_CONNECTOR if "docs" in dom or "developer." in dom else SourceType.PUBLIC_WEB_SEARCH
            out.append(
                RetrievedSourceRecord(
                    source_id=f"web_{uuid.uuid4().hex[:10]}",
                    citation_index=idx,
                    source_type=src_type,
                    adapter_id=self.adapter_id,
                    title=clean_title,
                    url=clean_url,
                    domain=dom,
                    snippet=clean_snip,
                    published_at=item.get("published_at"),
                    updated_at=item.get("updated_at"),
                    retrieved_at_ms=now_ms,
                    query_used=query,
                    author_or_publisher=item.get("publisher"),
                    url_validated=True,
                    sanitized_from_injection=t_inj or s_inj,
                )
            )
        return out


class UserDocumentSourceAdapter:
    """Adapts explicitly user-supplied source snippets passed with a research request."""

    adapter_id = "user_supplied_sources"
    source_type = SourceType.USER_SUPPLIED_DOCUMENT
    display_name = "User-Supplied Excerpts"
    live_web_capable = False

    def __init__(self, supplied_docs: tuple[dict[str, Any], ...] = ()) -> None:
        self._supplied = supplied_docs

    def status(self) -> SourceRetrievalAdapterStatus:
        return SourceRetrievalAdapterStatus(
            adapter_id=self.adapter_id,
            source_type=self.source_type,
            display_name=self.display_name,
            configured=True,
            available=bool(self._supplied),
            live_web_capable=False,
            detail=f"{len(self._supplied)} user-provided source excerpt(s) supplied."
            if self._supplied
            else "No user-supplied excerpts attached to request.",
        )

    def search(
        self,
        *,
        owner_uid: str,
        query: str,
        max_results: int,
        now_ms: int,
    ) -> list[RetrievedSourceRecord]:
        _ = (owner_uid, query)
        out: list[RetrievedSourceRecord] = []
        for idx, item in enumerate(self._supplied[:max_results], start=1):
            raw_url = str(item.get("url") or "").strip()
            valid = True
            clean_url = ""
            dom = "user.provided"
            if raw_url:
                valid, clean_url, dom = validate_external_url(raw_url)
                if not valid:
                    continue
            clean_title, t_inj = sanitize_untrusted_source_text(str(item.get("title") or f"User Document {idx}"), max_length=200)
            clean_snip, s_inj = sanitize_untrusted_source_text(str(item.get("snippet") or item.get("content") or ""), max_length=1200)
            if not clean_snip:
                continue
            out.append(
                RetrievedSourceRecord(
                    source_id=f"usr_{idx}_{uuid.uuid4().hex[:6]}",
                    citation_index=idx,
                    source_type=SourceType.USER_SUPPLIED_DOCUMENT,
                    adapter_id=self.adapter_id,
                    title=clean_title,
                    url=clean_url,
                    domain=dom,
                    snippet=clean_snip,
                    published_at=item.get("published_at"),
                    updated_at=item.get("updated_at"),
                    retrieved_at_ms=now_ms,
                    query_used=query,
                    author_or_publisher=item.get("author") or "User Provided",
                    url_validated=valid,
                    sanitized_from_injection=t_inj or s_inj,
                )
            )
        return out


@dataclass
class RetrievalBatchOutcome:
    sources: list[RetrievedSourceRecord]
    adapter_statuses: list[SourceRetrievalAdapterStatus]
    unavailable_adapters: list[str]
    warnings: list[str]
    from_cache: bool


class SourceRetrievalCoordinator:
    """
    Executes bounded, duplicate-cached, timeout-guarded, cancellation-aware retrieval
    across registered SourceRetrievalAdapters.
    """

    def __init__(
        self,
        adapters: list[SourceRetrievalAdapter],
        *,
        bounds: ResearchBounds = ResearchBounds(),
        now_ms_fn: Callable[[], int] | None = None,
    ) -> None:
        self._adapters = adapters
        self._bounds = bounds
        self._now_ms_fn = now_ms_fn or (lambda: int(time.time() * 1000))
        self._cache: dict[tuple[str, str], tuple[int, list[RetrievedSourceRecord]]] = {}
        self._pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="yuzin-research")

    def shutdown(self, wait: bool = False) -> None:
        self._pool.shutdown(wait=wait)

    def clear_owner_cache(self, owner_uid: str) -> int:
        keys = [k for k in self._cache if k[0] == owner_uid]
        for k in keys:
            del self._cache[k]
        return len(keys)

    def retrieve(
        self,
        *,
        owner_uid: str,
        queries: tuple[str, ...],
        extra_adapters: list[SourceRetrievalAdapter] | None = None,
        cancelled_flag: Callable[[], bool] | None = None,
    ) -> RetrievalBatchOutcome:
        started_ms = self._now_ms_fn()
        all_adapters = list(self._adapters) + list(extra_adapters or [])
        statuses: list[SourceRetrievalAdapterStatus] = []
        unavailable: list[str] = []
        warnings: list[str] = []
        collected: list[RetrievedSourceRecord] = []

        cache_key = (owner_uid, "||".join(q.strip().lower() for q in queries))
        cached = self._cache.get(cache_key)
        ttl_ms = int(self._bounds.cache_ttl_seconds * 1000)
        if cached is not None and not extra_adapters and (started_ms - cached[0]) <= ttl_ms:
            for ad in all_adapters:
                st = ad.status()
                statuses.append(st)
                if not st.available:
                    unavailable.append(st.adapter_id)
            return RetrievalBatchOutcome(
                sources=list(cached[1]),
                adapter_statuses=statuses,
                unavailable_adapters=unavailable,
                warnings=[],
                from_cache=True,
            )

        for adapter in all_adapters:
            if cancelled_flag is not None and cancelled_flag():
                raise InterruptedError("Research cancelled by user.")

            st = adapter.status()
            statuses.append(st)
            if not st.available:
                unavailable.append(st.adapter_id)
                continue

            for sub_q in queries[: self._bounds.max_sub_questions]:
                if cancelled_flag is not None and cancelled_flag():
                    raise InterruptedError("Research cancelled by user.")
                elapsed_s = (self._now_ms_fn() - started_ms) / 1000.0
                remaining_s = max(0.2, self._bounds.task_timeout_seconds - elapsed_s)
                if elapsed_s > self._bounds.task_timeout_seconds:
                    warnings.append(f"Stopped additional queries after {self._bounds.task_timeout_seconds:.1f}s timeout budget.")
                    break

                attempt = 0
                success = False
                last_err = ""
                while attempt <= self._bounds.max_retries_per_adapter and not success:
                    attempt += 1
                    fut = self._pool.submit(
                        adapter.search,
                        owner_uid=owner_uid,
                        query=sub_q,
                        max_results=self._bounds.max_sources_per_query,
                        now_ms=self._now_ms_fn(),
                    )
                    try:
                        hits = fut.result(timeout=remaining_s)
                        collected.extend(hits)
                        success = True
                    except FutureTimeoutError:
                        fut.cancel()
                        last_err = f"{adapter.adapter_id} timed out after {remaining_s:.1f}s"
                    except Exception as exc:
                        last_err = str(exc) or f"{adapter.adapter_id} failed"

                if not success and last_err:
                    warnings.append(last_err)
                if len(collected) >= self._bounds.max_total_sources:
                    break

        if not extra_adapters and collected:
            self._cache[cache_key] = (self._now_ms_fn(), list(collected))

        return RetrievalBatchOutcome(
            sources=collected,
            adapter_statuses=statuses,
            unavailable_adapters=unavailable,
            warnings=warnings,
            from_cache=False,
        )
