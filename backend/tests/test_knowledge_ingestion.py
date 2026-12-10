from __future__ import annotations

import io
import unittest
import zipfile
import zlib

from app.core.errors import BadRequestError
from app.knowledge.chunker import DocumentChunker
from app.knowledge.engine import KnowledgeEngine, KnowledgeQuotaConfig
from app.knowledge.models import DocumentFormat, EmbeddingStatus, KnowledgeState, SearchMode
from app.knowledge.parsers import DocumentParserRegistry
from app.storage.knowledge_stores import InMemoryKnowledgeStore


def _build_minimal_docx(title: str, heading: str, body: str, row_cells: tuple[str, str]) -> bytes:
    doc_xml = f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>{heading}</w:t></w:r></w:p>
    <w:p><w:r><w:t>{body}</w:t></w:r></w:p>
    <w:tbl><w:tr>
      <w:tc><w:p><w:r><w:t>{row_cells[0]}</w:t></w:r></w:p></w:tc>
      <w:tc><w:p><w:r><w:t>{row_cells[1]}</w:t></w:r></w:p></w:tc>
    </w:tr></w:tbl>
  </w:body>
</w:document>"""
    core_xml = f"""<?xml version="1.0" encoding="UTF-8"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
  xmlns:dc="http://purl.org/dc/elements/1.1/">
  <dc:title>{title}</dc:title>
  <dc:creator>Yuzin Docs</dc:creator>
</cp:coreProperties>"""
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as zf:
        zf.writestr("word/document.xml", doc_xml)
        zf.writestr("docProps/core.xml", core_xml)
    return buf.getvalue()


def _build_minimal_pdf(pages: list[str], *, encrypted: bool = False) -> bytes:
    parts = [b"%PDF-1.4\n"]
    if encrypted:
        parts.append(b"1 0 obj << /Encrypt 2 0 R >> endobj\n")
    for idx, text in enumerate(pages, start=1):
        stream = zlib.compress(f"BT ({text}) Tj ET".encode("latin-1"))
        parts.append(f"{idx+2} 0 obj << /Length {len(stream)} >> stream\n".encode("latin-1"))
        parts.append(stream)
        parts.append(b"\nendstream endobj\n")
    parts.append(b"%%EOF")
    return b"".join(parts)


class KnowledgeIngestionTests(unittest.TestCase):
    def setUp(self) -> None:
        self.store = InMemoryKnowledgeStore()
        self.engine = KnowledgeEngine(store=self.store)

    def test_ingest_markdown_frontmatter_and_chunk_metadata(self) -> None:
        md = (
            "---\n"
            "title: Architecture Blueprint\n"
            "author: Platform Team\n"
            "date: 2026-10-01\n"
            "---\n"
            "# Storage Layer\n"
            "SQLite WAL ensures restart durability.\n\n"
            "## Retrieval Pipeline\n"
            "BM25 and optional semantic vectors fuse cleanly."
        ).encode("utf-8")
        res = self.engine.ingest_document(owner_uid="u1", filename="arch.md", raw_bytes=md)
        self.assertEqual(res.document.doc_format, DocumentFormat.MARKDOWN)
        self.assertEqual(res.document.title, "Architecture Blueprint")
        self.assertEqual(res.document.author, "Platform Team")
        self.assertEqual(res.document.published_at, "2026-10-01")
        self.assertEqual(res.document.status, KnowledgeState.INDEXED)
        self.assertEqual(res.embedding_status, EmbeddingStatus.NOT_CONFIGURED)
        self.assertEqual(res.search_mode, SearchMode.KEYWORD_ONLY)
        chunks = self.store.list_chunks("u1", doc_id=res.document.doc_id)
        self.assertGreaterEqual(len(chunks), 2)
        self.assertIn("Storage Layer", chunks[0].section_path)

    def test_ingest_html_strips_scripts_styles_and_extracts_tables(self) -> None:
        html = (
            "<html><head><title>Security Runbook</title>"
            "<script>alert('xss');stealToken();</script>"
            "<style>.secret{display:none;}</style></head>"
            "<body><h1>Auth Gate</h1><p>Firebase ID tokens expire after 1 hour.</p>"
            "<table><tr><th>Control</th><th>Status</th></tr>"
            "<tr><td>App Check</td><td>Enforced</td></tr></table></body></html>"
        ).encode("utf-8")
        res = self.engine.ingest_document(owner_uid="u1", filename="runbook.html", raw_bytes=html)
        self.assertEqual(res.document.doc_format, DocumentFormat.HTML)
        self.assertEqual(res.document.title, "Security Runbook")
        chunks = self.store.list_chunks("u1", doc_id=res.document.doc_id)
        joined = "\n".join(c.content for c in chunks)
        self.assertNotIn("stealToken", joined)
        self.assertNotIn("display:none", joined)
        self.assertIn("Firebase ID tokens expire after 1 hour", joined)
        self.assertIn("| App Check | Enforced |", joined)

    def test_ingest_docx_and_multipage_pdf(self) -> None:
        docx_bytes = _build_minimal_docx(
            "Quarterly Review",
            "Latency Metrics",
            "Median backend response stays under 45ms.",
            ("Metric", "Target"),
        )
        docx_res = self.engine.ingest_document(owner_uid="u1", filename="q4.docx", raw_bytes=docx_bytes)
        self.assertEqual(docx_res.document.doc_format, DocumentFormat.DOCX)
        self.assertEqual(docx_res.document.title, "Quarterly Review")
        docx_chunks = self.store.list_chunks("u1", doc_id=docx_res.document.doc_id)
        self.assertIn("Median backend response", docx_chunks[0].content)
        self.assertIn("| Metric | Target |", docx_chunks[0].content)

        pdf_bytes = _build_minimal_pdf(["Page one solar panel voltage", "Page two lithium iron cell"], encrypted=False)
        pdf_res = self.engine.ingest_document(owner_uid="u1", filename="specs.pdf", raw_bytes=pdf_bytes)
        self.assertEqual(pdf_res.document.doc_format, DocumentFormat.PDF)
        self.assertEqual(pdf_res.document.page_count, 2)
        pdf_chunks = self.store.list_chunks("u1", doc_id=pdf_res.document.doc_id)
        self.assertEqual(pdf_chunks[0].page_number, 1)
        self.assertEqual(pdf_chunks[1].page_number, 2)

    def test_rejects_empty_oversized_corrupted_encrypted_and_binary_masquerade(self) -> None:
        parser = DocumentParserRegistry(max_bytes=256)
        with self.assertRaises(BadRequestError) as e1:
            parser.validate_and_extract(raw_bytes=b"", filename="empty.txt")
        self.assertEqual(e1.exception.code, "EMPTY_DOCUMENT")

        with self.assertRaises(BadRequestError) as e2:
            parser.validate_and_extract(raw_bytes=b"a" * 300, filename="huge.txt")
        self.assertEqual(e2.exception.code, "DOCUMENT_TOO_LARGE")

        with self.assertRaises(BadRequestError) as e3:
            parser.validate_and_extract(raw_bytes=b"not-a-zip", filename="bad.docx")
        self.assertEqual(e3.exception.code, "CORRUPTED_DOCUMENT")

        with self.assertRaises(BadRequestError) as e4:
            parser.validate_and_extract(raw_bytes=b"\x00\x01\x02binary", filename="fake.txt")
        self.assertEqual(e4.exception.code, "CORRUPTED_DOCUMENT")

        enc_pdf = _build_minimal_pdf(["secret"], encrypted=True)
        with self.assertRaises(BadRequestError) as e5:
            parser.validate_and_extract(raw_bytes=enc_pdf, filename="locked.pdf")
        self.assertEqual(e5.exception.code, "PDF_ENCRYPTED")

    def test_duplicate_sha256_detection_and_chunk_overlap(self) -> None:
        long_text = "\n\n".join(f"Paragraph {i}: telemetry validation ensures safe chunking across windows." for i in range(12))
        chunker = DocumentChunker(max_chunk_chars=260, overlap_chars=60)
        eng = KnowledgeEngine(store=self.store, chunker=chunker)
        r1 = eng.ingest_document(owner_uid="u1", filename="telemetry.txt", raw_bytes=long_text.encode("utf-8"))
        self.assertGreaterEqual(r1.chunk_count, 3)
        r2 = eng.ingest_document(owner_uid="u1", filename="telemetry_copy.txt", raw_bytes=long_text.encode("utf-8"))
        self.assertTrue(r2.duplicate_detected)
        self.assertEqual(r2.document.doc_id, r1.document.doc_id)
