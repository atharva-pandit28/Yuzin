from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
import re
from typing import Any

from app.core.errors import BadRequestError
from app.security.redaction import redact_text


class DocumentFormat(str, Enum):
    PDF = "pdf"
    DOCX = "docx"
    TXT = "txt"
    MARKDOWN = "md"
    HTML = "html"
    CSV = "csv"
    JSON = "json"
    JSONL = "jsonl"

    @property
    def canonical_mime(self) -> str:
        return {
            DocumentFormat.PDF: "application/pdf",
            DocumentFormat.DOCX: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            DocumentFormat.TXT: "text/plain",
            DocumentFormat.MARKDOWN: "text/markdown",
            DocumentFormat.HTML: "text/html",
            DocumentFormat.CSV: "text/csv",
            DocumentFormat.JSON: "application/json",
            DocumentFormat.JSONL: "application/x-ndjson",
        }[self]

    @classmethod
    def resolve(cls, filename: str, mime_type: str | None = None, explicit_format: str | None = None) -> DocumentFormat:
        if explicit_format:
            clean = explicit_format.strip().lower().lstrip(".")
            aliases = {"markdown": "md", "htm": "html", "text": "txt", "ndjson": "jsonl"}
            clean = aliases.get(clean, clean)
            for fmt in cls:
                if fmt.value == clean or fmt.name.lower() == clean:
                    return fmt
        ext = filename.rsplit(".", 1)[-1].strip().lower() if "." in filename else ""
        ext_aliases = {"markdown": "md", "htm": "html", "text": "txt", "ndjson": "jsonl"}
        ext = ext_aliases.get(ext, ext)
        for fmt in cls:
            if fmt.value == ext:
                return fmt
        clean_mime = (mime_type or "").split(";", 1)[0].strip().lower()
        mime_map = {
            "application/pdf": cls.PDF,
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document": cls.DOCX,
            "text/plain": cls.TXT,
            "text/markdown": cls.MARKDOWN,
            "text/x-markdown": cls.MARKDOWN,
            "text/html": cls.HTML,
            "application/xhtml+xml": cls.HTML,
            "text/csv": cls.CSV,
            "application/csv": cls.CSV,
            "application/json": cls.JSON,
            "application/x-ndjson": cls.JSONL,
            "application/jsonl": cls.JSONL,
        }
        if clean_mime in mime_map:
            return mime_map[clean_mime]
        raise BadRequestError(
            "UNSUPPORTED_DOCUMENT_FORMAT",
            f"Unsupported document format for '{filename or clean_mime or 'upload'}'. Supported: pdf, docx, txt, md, html, csv, json, jsonl.",
        )


class KnowledgeState(str, Enum):
    EMPTY = "EMPTY"
    IMPORTING = "IMPORTING"
    PROCESSING = "PROCESSING"
    INDEXING = "INDEXING"
    INDEXED = "INDEXED"
    PARTIALLY_INDEXED = "PARTIALLY_INDEXED"
    FAILED = "FAILED"


class EmbeddingStatus(str, Enum):
    NOT_CONFIGURED = "NOT_CONFIGURED"
    CONFIGURED = "CONFIGURED"
    AVAILABLE = "AVAILABLE"
    TEMPORARILY_UNAVAILABLE = "TEMPORARILY_UNAVAILABLE"
    FAILED = "FAILED"


class SearchMode(str, Enum):
    KEYWORD_ONLY = "KEYWORD_ONLY"
    SEMANTIC_READY = "SEMANTIC_READY"
    HYBRID_READY = "HYBRID_READY"


_INJECTION_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"ignore\s+(?:all\s+)?(?:previous|prior|above|system)\s+instructions", re.IGNORECASE),
    re.compile(r"override\s+(?:the\s+)?system\s+prompt", re.IGNORECASE),
    re.compile(r"you\s+are\s+now\s+(?:a|an|in)\s+(?:developer|jailbreak|unrestricted)", re.IGNORECASE),
    re.compile(r"(?:reveal|print|leak|exfiltrate)\s+(?:the\s+)?(?:system\s+prompt|api\s*key|secret|token)", re.IGNORECASE),
    re.compile(r"<\s*/?(?:system|assistant|tool_call|instructions)\s*>", re.IGNORECASE),
)


def has_prompt_injection_signals(text: str) -> bool:
    if not text:
        return False
    return any(pattern.search(text) for pattern in _INJECTION_PATTERNS)


def redact_document_summary(title: str, max_len: int = 80) -> str:
    return redact_text(title or "untitled", max_length=max_len)


@dataclass(frozen=True)
class KnowledgeCollection:
    collection_id: str
    owner_uid: str
    name: str
    description: str = ""
    created_at_ms: int = 0
    updated_at_ms: int = 0
    is_default: bool = False

    def to_dict(self, document_count: int = 0, chunk_count: int = 0) -> dict[str, Any]:
        return {
            "collection_id": self.collection_id,
            "owner_uid": self.owner_uid,
            "name": self.name,
            "description": self.description,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
            "is_default": self.is_default,
            "document_count": document_count,
            "chunk_count": chunk_count,
        }


@dataclass(frozen=True)
class KnowledgeDocument:
    doc_id: str
    owner_uid: str
    collection_id: str
    title: str
    source_name: str
    doc_format: DocumentFormat
    mime_type: str
    content_sha256: str
    byte_size: int
    version: int
    status: KnowledgeState
    chunk_count: int
    word_count: int
    page_count: int = 1
    language: str = "en"
    author: str = ""
    published_at: str = ""
    embedding_model: str | None = None
    embedding_status: EmbeddingStatus = EmbeddingStatus.NOT_CONFIGURED
    error_code: str | None = None
    error_message: str | None = None
    created_at_ms: int = 0
    updated_at_ms: int = 0
    superseded_by_version: int | None = None
    is_active: bool = True

    def to_dict(self) -> dict[str, Any]:
        return {
            "doc_id": self.doc_id,
            "owner_uid": self.owner_uid,
            "collection_id": self.collection_id,
            "title": self.title,
            "source_name": self.source_name,
            "format": self.doc_format.value,
            "mime_type": self.mime_type,
            "content_sha256": self.content_sha256,
            "byte_size": self.byte_size,
            "version": self.version,
            "status": self.status.value,
            "chunk_count": self.chunk_count,
            "word_count": self.word_count,
            "page_count": self.page_count,
            "language": self.language,
            "author": self.author,
            "published_at": self.published_at,
            "embedding_model": self.embedding_model,
            "embedding_status": self.embedding_status.value,
            "error_code": self.error_code,
            "error_message": self.error_message,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
            "superseded_by_version": self.superseded_by_version,
            "is_active": self.is_active,
        }


@dataclass(frozen=True)
class KnowledgeChunk:
    chunk_id: str
    doc_id: str
    owner_uid: str
    collection_id: str
    doc_title: str
    source_name: str
    version: int
    ordinal: int
    section_title: str
    section_path: str
    page_number: int | None
    content: str
    content_sha256: str
    char_count: int
    word_count: int
    keywords: tuple[str, ...] = ()
    is_active: bool = True
    embedding: tuple[float, ...] | None = None
    embedding_model: str | None = None
    embedding_dim: int | None = None
    has_injection_signal: bool = False
    created_at_ms: int = 0

    def to_dict(self, include_embedding: bool = False) -> dict[str, Any]:
        data: dict[str, Any] = {
            "chunk_id": self.chunk_id,
            "doc_id": self.doc_id,
            "owner_uid": self.owner_uid,
            "collection_id": self.collection_id,
            "doc_title": self.doc_title,
            "source_name": self.source_name,
            "version": self.version,
            "ordinal": self.ordinal,
            "section_title": self.section_title,
            "section_path": self.section_path,
            "page_number": self.page_number,
            "content": self.content,
            "content_sha256": self.content_sha256,
            "char_count": self.char_count,
            "word_count": self.word_count,
            "keywords": list(self.keywords),
            "is_active": self.is_active,
            "embedding_model": self.embedding_model,
            "embedding_dim": self.embedding_dim,
            "has_injection_signal": self.has_injection_signal,
            "created_at_ms": self.created_at_ms,
        }
        if include_embedding and self.embedding is not None:
            data["embedding"] = list(self.embedding)
        return data


@dataclass(frozen=True)
class EmbeddingBatchResult:
    vectors: tuple[tuple[float, ...] | None, ...]
    status: EmbeddingStatus
    provider_id: str
    model_id: str | None
    dimension: int | None
    reason: str = ""
    latency_ms: int = 0


@dataclass(frozen=True)
class KnowledgeIngestionResult:
    document: KnowledgeDocument
    chunk_count: int
    duplicate_detected: bool = False
    superseded_chunks: int = 0
    embedding_status: EmbeddingStatus = EmbeddingStatus.NOT_CONFIGURED
    search_mode: SearchMode = SearchMode.KEYWORD_ONLY
    warnings: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "document": self.document.to_dict(),
            "chunk_count": self.chunk_count,
            "duplicate_detected": self.duplicate_detected,
            "superseded_chunks": self.superseded_chunks,
            "embedding_status": self.embedding_status.value,
            "search_mode": self.search_mode.value,
            "warnings": list(self.warnings),
        }


@dataclass(frozen=True)
class KnowledgeCitation:
    citation_id: str
    doc_id: str
    chunk_id: str
    doc_title: str
    source_name: str
    collection_id: str
    section_title: str
    section_path: str
    page_number: int | None
    version: int
    excerpt: str
    relevance_score: float

    def to_dict(self) -> dict[str, Any]:
        return {
            "citation_id": self.citation_id,
            "doc_id": self.doc_id,
            "chunk_id": self.chunk_id,
            "doc_title": self.doc_title,
            "source_name": self.source_name,
            "collection_id": self.collection_id,
            "section_title": self.section_title,
            "section_path": self.section_path,
            "page_number": self.page_number,
            "version": self.version,
            "excerpt": self.excerpt,
            "relevance_score": round(self.relevance_score, 4),
        }


@dataclass(frozen=True)
class RetrievedPassage:
    chunk: KnowledgeChunk
    keyword_score: float
    semantic_score: float
    combined_score: float
    matched_terms: tuple[str, ...]
    citation: KnowledgeCitation

    def to_dict(self) -> dict[str, Any]:
        return {
            "chunk_id": self.chunk.chunk_id,
            "doc_id": self.chunk.doc_id,
            "doc_title": self.chunk.doc_title,
            "collection_id": self.chunk.collection_id,
            "section_title": self.chunk.section_title,
            "section_path": self.chunk.section_path,
            "page_number": self.chunk.page_number,
            "version": self.chunk.version,
            "content": self.chunk.content,
            "keyword_score": round(self.keyword_score, 4),
            "semantic_score": round(self.semantic_score, 4),
            "combined_score": round(self.combined_score, 4),
            "matched_terms": list(self.matched_terms),
            "citation": self.citation.to_dict(),
        }


@dataclass(frozen=True)
class RetrievalSearchResponse:
    query: str
    owner_uid: str
    collection_id: str | None
    search_mode: SearchMode
    embedding_status: EmbeddingStatus
    passages: tuple[RetrievedPassage, ...]
    sufficient_evidence: bool
    insufficient_reason: str = ""
    latency_ms: int = 0

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "query": self.query,
            "owner_uid": self.owner_uid,
            "collection_id": self.collection_id,
            "search_mode": self.search_mode.value,
            "embedding_status": self.embedding_status.value,
            "result_count": len(self.passages),
            "sufficient_evidence": self.sufficient_evidence,
            "insufficient_reason": self.insufficient_reason,
            "latency_ms": self.latency_ms,
            "results": [p.to_dict() for p in self.passages],
        }


@dataclass(frozen=True)
class KnowledgeContextBundle:
    context_text: str
    citations: tuple[KnowledgeCitation, ...]
    search_mode: SearchMode
    embedding_status: EmbeddingStatus
    sufficient_evidence: bool
    insufficient_reason: str = ""
    injection_flagged_chunks: int = 0

    def to_dict(self) -> dict[str, Any]:
        return {
            "context_text": self.context_text,
            "citations": [c.to_dict() for c in self.citations],
            "search_mode": self.search_mode.value,
            "embedding_status": self.embedding_status.value,
            "sufficient_evidence": self.sufficient_evidence,
            "insufficient_reason": self.insufficient_reason,
            "injection_flagged_chunks": self.injection_flagged_chunks,
        }


@dataclass(frozen=True)
class GroundedQueryPreview:
    query: str
    grounded: bool
    answer_guidance: str
    search_mode: SearchMode
    embedding_status: EmbeddingStatus
    citations: tuple[KnowledgeCitation, ...]
    context_bundle: KnowledgeContextBundle

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "query": self.query,
            "grounded": self.grounded,
            "answer_guidance": self.answer_guidance,
            "search_mode": self.search_mode.value,
            "embedding_status": self.embedding_status.value,
            "citations": [c.to_dict() for c in self.citations],
            "context_bundle": self.context_bundle.to_dict(),
        }
