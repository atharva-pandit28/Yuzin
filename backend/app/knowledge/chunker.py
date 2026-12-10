from __future__ import annotations

import hashlib
import re

from app.knowledge.models import KnowledgeChunk, has_prompt_injection_signals
from app.knowledge.parsers import ExtractedDocument, ExtractedSection


_STOP_WORDS = frozenset({
    "the", "and", "for", "that", "this", "with", "from", "into", "your", "have", "are", "was",
    "were", "will", "would", "should", "could", "about", "there", "their", "which", "when",
    "where", "what", "how", "why", "who", "then", "than", "also", "been", "being", "such",
    "only", "more", "most", "some", "many", "each", "other", "over", "under", "after", "before",
})


class DocumentNormalizer:
    """Normalizes extracted text cleanly while preserving paragraphs, lists, and table lines."""

    @staticmethod
    def normalize_text(text: str) -> str:
        if not text:
            return ""
        clean = text.replace("\r\n", "\n").replace("\r", "\n")
        clean = re.sub(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", "", clean)
        clean = re.sub(r"[ \t]+\n", "\n", clean)
        clean = re.sub(r"\n{3,}", "\n\n", clean)
        return clean.strip()

    @staticmethod
    def sha256_text(text: str) -> str:
        return hashlib.sha256(text.encode("utf-8")).hexdigest()

    @staticmethod
    def extract_keywords(text: str, *, limit: int = 8) -> tuple[str, ...]:
        tokens = re.findall(r"[a-zA-Z0-9][a-zA-Z0-9_-]{2,}", text.lower())
        counts: dict[str, int] = {}
        for tok in tokens:
            if tok in _STOP_WORDS or tok.isdigit():
                continue
            counts[tok] = counts.get(tok, 0) + 1
        ranked = sorted(counts.items(), key=lambda item: (-item[1], item[0]))
        return tuple(k for k, _ in ranked[:limit])


class DocumentChunker:
    """
    Content-aware chunker preserving section headings, page numbers, lists, and tables
    with deterministic sliding-window overlap and SHA-256 content hashes.
    """

    def __init__(self, *, max_chunk_chars: int = 750, overlap_chars: int = 120) -> None:
        self.max_chunk_chars = max(180, int(max_chunk_chars))
        self.overlap_chars = max(0, min(int(overlap_chars), self.max_chunk_chars // 2))

    def chunk_document(
        self,
        *,
        doc_id: str,
        owner_uid: str,
        collection_id: str,
        extracted: ExtractedDocument,
        version: int,
        created_at_ms: int,
    ) -> list[KnowledgeChunk]:
        sections = extracted.sections or (ExtractedSection(heading=extracted.title, body=extracted.text, page_number=1),)
        chunks: list[KnowledgeChunk] = []
        seen_hashes: set[str] = set()
        heading_stack: list[str] = []
        ordinal = 0

        for sec in sections:
            clean_body = DocumentNormalizer.normalize_text(sec.body)
            if not clean_body:
                continue
            level = max(1, sec.level)
            heading_stack = heading_stack[: level - 1] + [sec.heading]
            section_path = " > ".join(h for h in heading_stack if h)
            windows = self._split_preserving_blocks(clean_body)

            for win in windows:
                content_hash = DocumentNormalizer.sha256_text(f"{section_path}\n{win}".lower())
                if content_hash in seen_hashes:
                    continue
                seen_hashes.add(content_hash)
                words = re.findall(r"\S+", win)
                keywords = DocumentNormalizer.extract_keywords(f"{sec.heading} {win}", limit=8)
                chunk_id = f"{doc_id}_v{version}_c{ordinal}"
                chunks.append(
                    KnowledgeChunk(
                        chunk_id=chunk_id,
                        doc_id=doc_id,
                        owner_uid=owner_uid,
                        collection_id=collection_id,
                        doc_title=extracted.title,
                        source_name=extracted.title,
                        version=version,
                        ordinal=ordinal,
                        section_title=sec.heading,
                        section_path=section_path,
                        page_number=sec.page_number,
                        content=win,
                        content_sha256=content_hash,
                        char_count=len(win),
                        word_count=len(words),
                        keywords=keywords,
                        is_active=True,
                        has_injection_signal=has_prompt_injection_signals(win),
                        created_at_ms=created_at_ms,
                    )
                )
                ordinal += 1
        return chunks

    def _split_preserving_blocks(self, text: str) -> list[str]:
        if len(text) <= self.max_chunk_chars:
            return [text]

        paragraphs = [p.strip() for p in re.split(r"\n\n+", text) if p.strip()]
        windows: list[str] = []
        current = ""

        for para in paragraphs:
            if len(para) > self.max_chunk_chars:
                if current:
                    windows.append(current)
                    current = ""
                windows.extend(self._split_long_paragraph(para))
                continue
            candidate = f"{current}\n\n{para}".strip() if current else para
            if len(candidate) <= self.max_chunk_chars:
                current = candidate
            else:
                if current:
                    windows.append(current)
                overlap = self._tail_overlap(current)
                current = f"{overlap}\n\n{para}".strip() if overlap and len(overlap) + len(para) + 2 <= self.max_chunk_chars else para

        if current:
            windows.append(current)
        return windows

    def _split_long_paragraph(self, para: str) -> list[str]:
        sentences = [s.strip() for s in re.split(r"(?<=[.!?])\s+", para) if s.strip()]
        if len(sentences) <= 1:
            step = max(120, self.max_chunk_chars - self.overlap_chars)
            return [para[i : i + self.max_chunk_chars].strip() for i in range(0, len(para), step) if para[i : i + self.max_chunk_chars].strip()]
        out: list[str] = []
        buf = ""
        for sent in sentences:
            candidate = f"{buf} {sent}".strip() if buf else sent
            if len(candidate) <= self.max_chunk_chars:
                buf = candidate
            else:
                if buf:
                    out.append(buf)
                if len(sent) > self.max_chunk_chars:
                    step = max(120, self.max_chunk_chars - self.overlap_chars)
                    out.extend(sent[i : i + self.max_chunk_chars].strip() for i in range(0, len(sent), step) if sent[i : i + self.max_chunk_chars].strip())
                    buf = ""
                else:
                    overlap = self._tail_overlap(buf)
                    buf = f"{overlap} {sent}".strip() if overlap and len(overlap) + len(sent) + 1 <= self.max_chunk_chars else sent
        if buf:
            out.append(buf)
        return out

    def _tail_overlap(self, text: str) -> str:
        if self.overlap_chars <= 0 or not text:
            return ""
        tail = text[-self.overlap_chars :].strip()
        space_idx = tail.find(" ")
        return tail[space_idx + 1 :].strip() if space_idx > 0 else tail
