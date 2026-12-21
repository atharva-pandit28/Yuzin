# YUZIN Phase 43 — Document Ingestion Verification & Improvements

## Verified Existing Capabilities Reused
- `DocumentIngestionExtractor.kt` (Android) and `backend/app/knowledge/parsers.py` (Python):
  - Supported formats: PDF, DOCX, HTML, TXT, Markdown, CSV, JSON, JSONL.
  - Security controls: bounded read sizes, SHA-256 content deduplication hashes, path traversal guards, null-byte checks, BOM/encoding validation, and script stripping on HTML.
- Verified in `YuzinPhase43KnowledgeIntelTest.documentExtractionSupportsRealFormatsAndFailsSafely`:
  - Markdown extraction preserves formulas/content and generates SHA-256 hash.
  - HTML extraction removes `<script>` payloads (`alert(1)` stripped).
  - CSV extraction converts structured rows into searchable text.
  - Empty files fail gracefully with structured error message instead of crashing or indexing garbage.

## Ingestion Safety & Diagnostics
- Failed ingestion jobs (`PipelineJobStatus.FAILED`) are counted honestly in `KnowledgeCorpusQualityReport.failedIngestionCount` and surfaced in `KnowledgeIntelligencePhase43Card`.
- Pending documents remain isolated from published retrieval until explicitly approved (`KnowledgeApprovalStatus.APPROVED`).
