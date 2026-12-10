from __future__ import annotations

from dataclasses import dataclass
import hashlib
import time
from typing import Any, Protocol
import uuid

from app.core.errors import BadRequestError, ForbiddenError, NotFoundError, QuotaExceededError
from app.knowledge.chunker import DocumentChunker, DocumentNormalizer
from app.knowledge.embeddings import EmbeddingProviderInterface, UnconfiguredEmbeddingProvider
from app.knowledge.models import (
    DocumentFormat,
    EmbeddingStatus,
    GroundedQueryPreview,
    KnowledgeChunk,
    KnowledgeCollection,
    KnowledgeDocument,
    KnowledgeIngestionResult,
    KnowledgeState,
    RetrievalSearchResponse,
    SearchMode,
    redact_document_summary,
)
from app.knowledge.parsers import DocumentParserRegistry
from app.knowledge.retrieval import HybridRetrievalEngine, KnowledgeContextBuilder


@dataclass(frozen=True)
class KnowledgeQuotaConfig:
    max_documents_per_user: int = 100
    max_chunks_per_document: int = 400
    max_total_bytes_per_user: int = 50 * 1024 * 1024
    max_single_document_bytes: int = 15 * 1024 * 1024
    max_collections_per_user: int = 32


class KnowledgeStoreProtocol(Protocol):
    def list_collections(self, owner_uid: str) -> list[KnowledgeCollection]:
        ...

    def save_collection(self, collection: KnowledgeCollection) -> None:
        ...

    def get_collection(self, owner_uid: str, collection_id: str) -> KnowledgeCollection | None:
        ...

    def delete_collection(self, owner_uid: str, collection_id: str) -> bool:
        ...

    def list_documents(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        include_inactive: bool = False,
    ) -> list[KnowledgeDocument]:
        ...

    def get_document(self, owner_uid: str, doc_id: str) -> KnowledgeDocument | None:
        ...

    def find_document_any_owner(self, doc_id: str) -> KnowledgeDocument | None:
        ...

    def save_document_and_chunks(
        self,
        document: KnowledgeDocument,
        chunks: list[KnowledgeChunk],
        *,
        deactivate_previous_versions_of_doc: str | None = None,
    ) -> int:
        ...

    def move_documents_to_collection(
        self,
        owner_uid: str,
        *,
        from_collection_id: str,
        to_collection_id: str,
    ) -> int:
        ...

    def list_chunks(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        doc_id: str | None = None,
        active_only: bool = True,
    ) -> list[KnowledgeChunk]:
        ...

    def delete_document_cascade(self, owner_uid: str, doc_id: str) -> tuple[bool, int]:
        ...

    def delete_user_knowledge(self, owner_uid: str) -> dict[str, int]:
        ...


class KnowledgeEngine:
    """
    Unified Phase 32 Knowledge Engine coordinating collections CRUD, document validation &
    extraction, content-aware chunking, optional embeddings, hybrid retrieval, versioning,
    index consistency audits, quota enforcement, and cascade deletion.
    """

    DEFAULT_COLLECTION_ID = "default"
    DEFAULT_COLLECTION_NAME = "General Library"

    def __init__(
        self,
        *,
        store: KnowledgeStoreProtocol,
        embedding_provider: EmbeddingProviderInterface | None = None,
        quota_config: KnowledgeQuotaConfig | None = None,
        parser_registry: DocumentParserRegistry | None = None,
        chunker: DocumentChunker | None = None,
    ) -> None:
        self.store = store
        self.embedding_provider: EmbeddingProviderInterface = embedding_provider or UnconfiguredEmbeddingProvider()
        self.quota = quota_config or KnowledgeQuotaConfig()
        self.parser = parser_registry or DocumentParserRegistry(max_bytes=self.quota.max_single_document_bytes)
        self.chunker = chunker or DocumentChunker()
        self.retriever = HybridRetrievalEngine(embedding_provider=self.embedding_provider)
        self.context_builder = KnowledgeContextBuilder()

    def ensure_default_collection(self, owner_uid: str) -> KnowledgeCollection:
        existing = self.store.get_collection(owner_uid, self.DEFAULT_COLLECTION_ID)
        if existing is not None:
            return existing
        now_ms = int(time.time() * 1000)
        col = KnowledgeCollection(
            collection_id=self.DEFAULT_COLLECTION_ID,
            owner_uid=owner_uid,
            name=self.DEFAULT_COLLECTION_NAME,
            description="Default personal knowledge collection.",
            created_at_ms=now_ms,
            updated_at_ms=now_ms,
            is_default=True,
        )
        self.store.save_collection(col)
        return col

    def get_status(self, owner_uid: str) -> dict[str, Any]:
        docs = self.store.list_documents(owner_uid, include_inactive=False)
        chunks = self.store.list_chunks(owner_uid, active_only=True)
        collections = self.list_collections(owner_uid)
        emb_status, emb_reason = self.embedding_provider.status()
        has_vectors = any(c.embedding is not None for c in chunks)
        search_mode = SearchMode.HYBRID_READY if (emb_status == EmbeddingStatus.AVAILABLE and has_vectors) else SearchMode.KEYWORD_ONLY
        if not docs:
            state = KnowledgeState.EMPTY
        elif any(d.status == KnowledgeState.PARTIALLY_INDEXED for d in docs):
            state = KnowledgeState.PARTIALLY_INDEXED
        elif any(d.status == KnowledgeState.FAILED for d in docs):
            state = KnowledgeState.PARTIALLY_INDEXED if any(d.status == KnowledgeState.INDEXED for d in docs) else KnowledgeState.FAILED
        else:
            state = KnowledgeState.INDEXED

        total_bytes = sum(d.byte_size for d in docs)
        return {
            "contract_version": "v1",
            "owner_uid": owner_uid,
            "knowledge_state": state.value,
            "search_mode": search_mode.value,
            "embedding_status": emb_status.value,
            "embedding_provider": self.embedding_provider.provider_id,
            "embedding_model": self.embedding_provider.model_id,
            "embedding_reason": emb_reason,
            "collection_count": len(collections),
            "document_count": len(docs),
            "active_chunk_count": len(chunks),
            "total_bytes_used": total_bytes,
            "quota_limits": {
                "max_documents": self.quota.max_documents_per_user,
                "max_total_bytes": self.quota.max_total_bytes_per_user,
                "max_single_document_bytes": self.quota.max_single_document_bytes,
                "max_collections": self.quota.max_collections_per_user,
            },
        }

    def list_collections(self, owner_uid: str) -> list[dict[str, Any]]:
        self.ensure_default_collection(owner_uid)
        collections = self.store.list_collections(owner_uid)
        docs = self.store.list_documents(owner_uid, include_inactive=False)
        chunks = self.store.list_chunks(owner_uid, active_only=True)
        out: list[dict[str, Any]] = []
        for col in collections:
            d_cnt = sum(1 for d in docs if d.collection_id == col.collection_id)
            c_cnt = sum(1 for c in chunks if c.collection_id == col.collection_id)
            out.append(col.to_dict(document_count=d_cnt, chunk_count=c_cnt))
        return out

    def create_collection(
        self,
        *,
        owner_uid: str,
        name: str,
        description: str = "",
        collection_id: str | None = None,
    ) -> KnowledgeCollection:
        clean_name = (name or "").strip()
        if len(clean_name) < 2 or len(clean_name) > 80:
            raise BadRequestError("INVALID_COLLECTION_NAME", "Collection name must be between 2 and 80 characters.")
        existing = self.store.list_collections(owner_uid)
        if len(existing) >= self.quota.max_collections_per_user:
            raise QuotaExceededError("Collection limit reached for this account.")
        if any(c.name.lower() == clean_name.lower() for c in existing):
            raise BadRequestError("DUPLICATE_COLLECTION_NAME", f"Collection '{clean_name}' already exists.")
        now_ms = int(time.time() * 1000)
        cid = (collection_id or "").strip() or f"col_{uuid.uuid4().hex[:10]}"
        if cid == self.DEFAULT_COLLECTION_ID:
            raise BadRequestError("RESERVED_COLLECTION_ID", "Cannot overwrite default collection ID.")
        col = KnowledgeCollection(
            collection_id=cid,
            owner_uid=owner_uid,
            name=clean_name,
            description=(description or "").strip()[:300],
            created_at_ms=now_ms,
            updated_at_ms=now_ms,
            is_default=False,
        )
        self.store.save_collection(col)
        return col

    def rename_collection(self, *, owner_uid: str, collection_id: str, new_name: str, description: str | None = None) -> KnowledgeCollection:
        col = self.store.get_collection(owner_uid, collection_id)
        if col is None:
            raise NotFoundError("COLLECTION_NOT_FOUND", "Knowledge collection was not found for this account.")
        clean_name = (new_name or "").strip()
        if len(clean_name) < 2 or len(clean_name) > 80:
            raise BadRequestError("INVALID_COLLECTION_NAME", "Collection name must be between 2 and 80 characters.")
        updated = KnowledgeCollection(
            collection_id=col.collection_id,
            owner_uid=col.owner_uid,
            name=clean_name,
            description=(description.strip()[:300] if description is not None else col.description),
            created_at_ms=col.created_at_ms,
            updated_at_ms=int(time.time() * 1000),
            is_default=col.is_default,
        )
        self.store.save_collection(updated)
        return updated

    def delete_collection(self, *, owner_uid: str, collection_id: str, delete_documents: bool = False) -> dict[str, Any]:
        if collection_id == self.DEFAULT_COLLECTION_ID:
            raise BadRequestError("CANNOT_DELETE_DEFAULT_COLLECTION", "The default General Library collection cannot be deleted.")
        col = self.store.get_collection(owner_uid, collection_id)
        if col is None:
            raise NotFoundError("COLLECTION_NOT_FOUND", "Knowledge collection was not found for this account.")
        self.ensure_default_collection(owner_uid)
        docs = self.store.list_documents(owner_uid, collection_id=collection_id, include_inactive=False)
        deleted_docs = 0
        deleted_chunks = 0
        moved_docs = 0
        if delete_documents:
            for d in docs:
                ok, c_cnt = self.store.delete_document_cascade(owner_uid, d.doc_id)
                if ok:
                    deleted_docs += 1
                    deleted_chunks += c_cnt
        else:
            moved_docs = self.store.move_documents_to_collection(
                owner_uid,
                from_collection_id=collection_id,
                to_collection_id=self.DEFAULT_COLLECTION_ID,
            )
        self.store.delete_collection(owner_uid, collection_id)
        return {
            "contract_version": "v1",
            "collection_id": collection_id,
            "deleted": True,
            "deleted_documents": deleted_docs,
            "deleted_chunks": deleted_chunks,
            "moved_documents_to_default": moved_docs,
        }

    def ingest_document(
        self,
        *,
        owner_uid: str,
        filename: str,
        raw_bytes: bytes,
        mime_type: str | None = None,
        explicit_format: str | None = None,
        collection_id: str | None = None,
        title_override: str | None = None,
        doc_id_to_update: str | None = None,
    ) -> KnowledgeIngestionResult:
        self.ensure_default_collection(owner_uid)
        target_collection_id = (collection_id or self.DEFAULT_COLLECTION_ID).strip() or self.DEFAULT_COLLECTION_ID
        if self.store.get_collection(owner_uid, target_collection_id) is None:
            raise NotFoundError("COLLECTION_NOT_FOUND", f"Target collection '{target_collection_id}' not found.")

        existing_docs = self.store.list_documents(owner_uid, include_inactive=False)
        if not doc_id_to_update and len(existing_docs) >= self.quota.max_documents_per_user:
            raise QuotaExceededError("Document quota limit reached for this account.")
        total_bytes = sum(d.byte_size for d in existing_docs)
        if total_bytes + len(raw_bytes) > self.quota.max_total_bytes_per_user:
            raise QuotaExceededError("Knowledge storage byte quota reached for this account.")

        if doc_id_to_update:
            other_owner_doc = self.store.find_document_any_owner(doc_id_to_update)
            if other_owner_doc is not None and other_owner_doc.owner_uid != owner_uid:
                raise ForbiddenError("DOCUMENT_OWNERSHIP_VIOLATION", "Access denied: document is unavailable for this account.")
            prev_doc = self.store.get_document(owner_uid, doc_id_to_update)
            if prev_doc is None:
                raise NotFoundError("DOCUMENT_NOT_FOUND", "Document to update was not found.")
            version = prev_doc.version + 1
            doc_id = prev_doc.doc_id
        else:
            version = 1
            doc_id = f"doc_{uuid.uuid4().hex[:12]}"

        extracted = self.parser.validate_and_extract(
            raw_bytes=raw_bytes,
            filename=filename,
            mime_type=mime_type,
            explicit_format=explicit_format,
            title_override=title_override,
        )
        normalized_full = DocumentNormalizer.normalize_text(extracted.text)
        content_sha = DocumentNormalizer.sha256_text(normalized_full)

        # Duplicate SHA-256 detection within owner's active documents (unless updating the same doc)
        if not doc_id_to_update:
            dup = next((d for d in existing_docs if d.content_sha256 == content_sha and d.collection_id == target_collection_id), None)
            if dup is not None:
                emb_status, _ = self.embedding_provider.status()
                return KnowledgeIngestionResult(
                    document=dup,
                    chunk_count=dup.chunk_count,
                    duplicate_detected=True,
                    superseded_chunks=0,
                    embedding_status=emb_status,
                    search_mode=SearchMode.HYBRID_READY if emb_status == EmbeddingStatus.AVAILABLE else SearchMode.KEYWORD_ONLY,
                    warnings=("Duplicate content SHA-256 detected; existing indexed document reused.",),
                )

        now_ms = int(time.time() * 1000)
        chunks = self.chunker.chunk_document(
            doc_id=doc_id,
            owner_uid=owner_uid,
            collection_id=target_collection_id,
            extracted=extracted,
            version=version,
            created_at_ms=now_ms,
        )
        if not chunks:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", "No usable chunks were produced from this document.")
        if len(chunks) > self.quota.max_chunks_per_document:
            chunks = chunks[: self.quota.max_chunks_per_document]

        warnings = list(extracted.warnings)
        emb_status, emb_reason = self.embedding_provider.status()
        doc_status = KnowledgeState.INDEXED
        emb_model: str | None = None

        if emb_status in {EmbeddingStatus.AVAILABLE, EmbeddingStatus.CONFIGURED}:
            emb_res = self.embedding_provider.embed_texts([c.content for c in chunks])
            emb_status = emb_res.status
            if emb_res.status == EmbeddingStatus.AVAILABLE:
                emb_model = emb_res.model_id
                chunks = [
                    KnowledgeChunk(
                        **{**c.__dict__, "embedding": vec, "embedding_model": emb_res.model_id, "embedding_dim": emb_res.dimension}
                    )
                    for c, vec in zip(chunks, emb_res.vectors)
                ]
            else:
                doc_status = KnowledgeState.PARTIALLY_INDEXED
                warnings.append(f"Embedding fallback to KEYWORD_ONLY: {emb_res.reason}")
        else:
            warnings.append(emb_reason)

        word_count = sum(c.word_count for c in chunks)
        doc = KnowledgeDocument(
            doc_id=doc_id,
            owner_uid=owner_uid,
            collection_id=target_collection_id,
            title=redact_document_summary(extracted.title, max_len=120),
            source_name=redact_document_summary(filename.rsplit("/", 1)[-1], max_len=120),
            doc_format=extracted.doc_format,
            mime_type=extracted.mime_type,
            content_sha256=content_sha,
            byte_size=len(raw_bytes),
            version=version,
            status=doc_status,
            chunk_count=len(chunks),
            word_count=word_count,
            page_count=extracted.page_count,
            language=extracted.language,
            author=extracted.author,
            published_at=extracted.published_at,
            embedding_model=emb_model,
            embedding_status=emb_status,
            created_at_ms=now_ms,
            updated_at_ms=now_ms,
            is_active=True,
        )
        superseded = self.store.save_document_and_chunks(
            doc,
            chunks,
            deactivate_previous_versions_of_doc=doc_id if doc_id_to_update else None,
        )
        has_vectors = any(c.embedding is not None for c in chunks)
        return KnowledgeIngestionResult(
            document=doc,
            chunk_count=len(chunks),
            duplicate_detected=False,
            superseded_chunks=superseded,
            embedding_status=emb_status,
            search_mode=SearchMode.HYBRID_READY if has_vectors else SearchMode.KEYWORD_ONLY,
            warnings=tuple(warnings),
        )

    def reindex_document(self, *, owner_uid: str, doc_id: str) -> KnowledgeIngestionResult:
        other = self.store.find_document_any_owner(doc_id)
        if other is not None and other.owner_uid != owner_uid:
            raise ForbiddenError("DOCUMENT_OWNERSHIP_VIOLATION", "Access denied: document is unavailable for this account.")
        doc = self.store.get_document(owner_uid, doc_id)
        if doc is None:
            raise NotFoundError("DOCUMENT_NOT_FOUND", "Document was not found.")
        active_chunks = self.store.list_chunks(owner_uid, doc_id=doc_id, active_only=True)
        if not active_chunks:
            raise BadRequestError("NO_CHUNKS_TO_REINDEX", "Document has no chunks available to re-index.")
        raw_text = "\n\n".join(c.content for c in sorted(active_chunks, key=lambda x: x.ordinal))
        return self.ingest_document(
            owner_uid=owner_uid,
            filename=doc.source_name,
            raw_bytes=raw_text.encode("utf-8"),
            mime_type="text/plain",
            explicit_format=DocumentFormat.TXT.value,
            collection_id=doc.collection_id,
            title_override=doc.title,
            doc_id_to_update=doc.doc_id,
        )

    def get_document_detail(self, *, owner_uid: str, doc_id: str) -> dict[str, Any]:
        other = self.store.find_document_any_owner(doc_id)
        if other is not None and other.owner_uid != owner_uid:
            raise ForbiddenError("DOCUMENT_OWNERSHIP_VIOLATION", "Access denied: document is unavailable for this account.")
        doc = self.store.get_document(owner_uid, doc_id)
        if doc is None:
            raise NotFoundError("DOCUMENT_NOT_FOUND", "Document was not found.")
        chunks = self.store.list_chunks(owner_uid, doc_id=doc_id, active_only=True)
        return {
            "contract_version": "v1",
            "document": doc.to_dict(),
            "chunks": [c.to_dict() for c in sorted(chunks, key=lambda x: x.ordinal)],
        }

    def delete_document(self, *, owner_uid: str, doc_id: str) -> dict[str, Any]:
        other = self.store.find_document_any_owner(doc_id)
        if other is not None and other.owner_uid != owner_uid:
            raise ForbiddenError("DOCUMENT_OWNERSHIP_VIOLATION", "Access denied: document is unavailable for this account.")
        deleted, removed_chunks = self.store.delete_document_cascade(owner_uid, doc_id)
        if not deleted:
            raise NotFoundError("DOCUMENT_NOT_FOUND", "Document was not found.")
        return {
            "contract_version": "v1",
            "doc_id": doc_id,
            "deleted": True,
            "deleted_chunks": removed_chunks,
        }

    def search(
        self,
        *,
        owner_uid: str,
        query: str,
        collection_id: str | None = None,
        top_k: int = 5,
    ) -> RetrievalSearchResponse:
        chunks = self.store.list_chunks(owner_uid, collection_id=collection_id, active_only=True)
        return self.retriever.search(
            query=query,
            owner_uid=owner_uid,
            chunks=chunks,
            collection_id=collection_id,
            top_k=top_k,
        )

    def grounded_query(
        self,
        *,
        owner_uid: str,
        query: str,
        collection_id: str | None = None,
        top_k: int = 5,
    ) -> GroundedQueryPreview:
        search_res = self.search(owner_uid=owner_uid, query=query, collection_id=collection_id, top_k=top_k)
        bundle = self.context_builder.build_context(query=query, search_response=search_res)
        if not bundle.sufficient_evidence:
            guidance = (
                "Insufficient evidence in the active Knowledge Library for this question. "
                "Import relevant documents or refine your query; do not fabricate sources."
            )
        else:
            top = search_res.passages[0]
            guidance = (
                f"Found {len(bundle.citations)} grounded passage(s) across indexed sources "
                f"(top source: '{top.citation.doc_title}' > '{top.citation.section_title}')."
            )
        return GroundedQueryPreview(
            query=search_res.query,
            grounded=bundle.sufficient_evidence,
            answer_guidance=guidance,
            search_mode=bundle.search_mode,
            embedding_status=bundle.embedding_status,
            citations=bundle.citations,
            context_bundle=bundle,
        )

    def audit_index_consistency(self, owner_uid: str) -> dict[str, Any]:
        docs = self.store.list_documents(owner_uid, include_inactive=False)
        doc_ids = {d.doc_id for d in docs}
        active_chunks = self.store.list_chunks(owner_uid, active_only=True)
        orphan_chunks = [c.chunk_id for c in active_chunks if c.doc_id not in doc_ids]
        stale_version_chunks = [
            c.chunk_id
            for c in active_chunks
            for d in docs
            if c.doc_id == d.doc_id and c.version != d.version
        ]
        return {
            "owner_uid": owner_uid,
            "active_documents": len(docs),
            "active_chunks": len(active_chunks),
            "orphan_chunk_count": len(orphan_chunks),
            "stale_version_chunk_count": len(stale_version_chunks),
            "consistent": len(orphan_chunks) == 0 and len(stale_version_chunks) == 0,
        }

    def delete_user_knowledge(self, owner_uid: str) -> dict[str, int]:
        return self.store.delete_user_knowledge(owner_uid)
