# YUZIN PHASE 32 — DOCUMENT INGESTION & EXTRACTION REPORT

**Date:** 2026-12-10  
**Components Audited & Extended:**  
- Backend: `backend/app/knowledge/parsers.py`, `backend/app/knowledge/models.py`, `backend/app/knowledge/engine.py`  
- Android: `app/src/main/java/com/example/domain/knowledge/studio/DocumentIngestionExtractor.kt`, `app/src/main/java/com/example/domain/training/TrainingLabModels.kt`, `app/src/main/java/com/example/domain/training/TrainingCloudContracts.kt`, `app/src/main/java/com/example/ui/screens/studio/KnowledgeStudioScreen.kt`

---

## 1. Supported Document Formats & Resolution

Both backend and Android resolve formats deterministically via extension, MIME type, or explicit format hint, rejecting unsupported binary or unknown files with typed errors (`UNSUPPORTED_DOCUMENT_FORMAT` on backend; `Result.failure` on Android).

| Format | Extensions / Aliases | Canonical MIME Type | Backend Parser (`parsers.py`) | Android Extractor (`DocumentIngestionExtractor.kt`) |
|---|---|---|---|---|
| **PDF** | `.pdf` | `application/pdf` | Native stream / `zlib.decompress` text operator extractor (`Tj`, `TJ`) + page splitting & corrupt PDF validation (`%PDF-` magic check) | `PdfRenderer` / stream text fallback with `--- Page N ---` markers |
| **DOCX** | `.docx` | `application/vnd.openxmlformats-officedocument.wordprocessingml.document` | Zip archive + `word/document.xml` parser extracting headings, paragraphs, and `<w:tbl>` pipe-delimited rows; encrypted/corrupt archive guards | `ZipInputStream` + XML parser extracting paragraphs and `<w:tbl>` table cells |
| **TXT** | `.txt`, `.text` | `text/plain` | UTF-8 / Latin-1 decoder with structural section splitting | SAF `ContentResolver` stream reader |
| **Markdown** | `.md`, `.markdown` | `text/markdown` | `#`..`######` heading hierarchy parser preserving `level` & code/list blocks | Heading & block structure extractor |
| **HTML** | `.html`, `.htm` | `text/html`, `application/xhtml+xml` | `_SafeHtmlExtractor` (`HTMLParser`): strips `<script>`, `<style>`, `<noscript>`, `<iframe>`, `<svg>`, `<template>`; extracts `<title>`, `<h1>`–`<h6>`, `<li>`, `<table>`/`<tr>`/`<td>`/`<th>` | New Phase 32 `DatasetFormat.HTML`: safe regex/entity sanitizer removing `<script>`/`<style>`/`<noscript>` blocks while converting headings, list items, and table cells cleanly |
| **CSV** | `.csv` | `text/csv` | `csv.reader` structured header-value row formatting | Line/column CSV sanitizer |
| **JSON** | `.json` | `application/json` | Pretty-formatted structural JSON flattening with strict syntax validation | Structured JSON extractor & validation |
| **JSONL / NDJSON** | `.jsonl`, `.ndjson` | `application/x-ndjson` | Line-by-line JSON record parser flagging malformed lines | Line-delimited JSON record parser |

---

## 2. Safeguards & Validation Rules

1. **Zero Broad Storage Permissions (Play Policy Compliant):** Android imports strictly through Android Storage Access Framework (`ActivityResultContracts.OpenDocument`) with MIME types including `text/html` (`KnowledgeStudioScreen.kt`). No `READ_EXTERNAL_STORAGE` or `READ_MEDIA_*` permissions are requested.
2. **Binary & Size Limits:**
   - **Backend (`KnowledgeQuotaConfig`):** Single document cap `15 MiB` (`15 * 1024 * 1024` bytes); HTTP `/v1/knowledge/documents/ingest` enforces bounded base64/JSON body caps (`max_ingest_bytes >= 2 MiB`).
   - **Android (`DocumentIngestionExtractor`):** Single file cap `50 MB`, max extracted char truncation safety guard.
3. **Corrupt / Empty File Rejection:**
   - Empty byte streams, whitespace-only extractions, truncated ZIPs (`BadZipFile`), non-PDF payloads, invalid UTF-8 JSON, and encrypted ZIPs return structured failures (`CORRUPT_DOCUMENT`, `EMPTY_EXTRACTED_TEXT`, `INVALID_JSON`) without storing partial orphan chunks.
4. **Control Character & HTML Script Stripping:** Both Android (`HtmlExtraction` branch verified in `YuzinPhase32KnowledgeEngineTest`) and backend (`_SafeHtmlExtractor` verified in `test_knowledge_ingestion.py`) guarantee executable tags (`<script>`, `<style>`, inline event/iframe payloads) are removed before chunking or indexing.
5. **Metadata Capture:** Ingestion records `title`, `source_name`, `mime_type`, `format`, `byte_size`, `content_sha256`, `word_count`, `page_count`, `language`, `author`, `published_at`, and `version`.

---

## 3. Verification Evidence

- **Backend (`backend/tests/test_knowledge_ingestion.py`):** **5/5 tests pass**, covering TXT/MD/CSV/JSON/JSONL extraction, HTML script/style sanitization with headings/tables, real generated DOCX & zlib-compressed PDF extraction, empty/corrupt/unsupported error handling, and per-user size/document quota enforcement.
- **Android (`YuzinPhase32KnowledgeEngineTest.kt`):** HTML extraction & `<script>`/`<style>` removal verified end-to-end against `DocumentIngestionExtractor` + `DatasetIngestionPreparer`.
