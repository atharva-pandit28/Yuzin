from __future__ import annotations

import csv
from dataclasses import dataclass, field
from html.parser import HTMLParser
import io
import json
import re
from typing import Any
import xml.etree.ElementTree as ET
import zipfile
import zlib

from app.core.errors import BadRequestError
from app.knowledge.models import DocumentFormat


@dataclass(frozen=True)
class ExtractedSection:
    heading: str
    body: str
    page_number: int | None = None
    level: int = 1


@dataclass(frozen=True)
class ExtractedDocument:
    title: str
    text: str
    doc_format: DocumentFormat
    mime_type: str
    sections: tuple[ExtractedSection, ...]
    page_count: int = 1
    author: str = ""
    published_at: str = ""
    language: str = "en"
    warnings: tuple[str, ...] = ()


class _SafeHtmlExtractor(HTMLParser):
    _SKIP_TAGS = {"script", "style", "noscript", "iframe", "svg", "template"}
    _BLOCK_BREAK_TAGS = {"p", "div", "section", "article", "header", "footer", "blockquote", "pre", "br", "hr"}
    _HEADING_TAGS = {"h1": 1, "h2": 2, "h3": 3, "h4": 4, "h5": 5, "h6": 6}

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self._skip_depth = 0
        self._in_title = False
        self._heading_level: int | None = None
        self._title_buf: list[str] = []
        self._heading_buf: list[str] = []
        self._body_buf: list[str] = []
        self._in_tr = False
        self._in_cell = False
        self._row_cells: list[str] = []
        self._cell_buf: list[str] = []
        self.sections: list[ExtractedSection] = []
        self._current_heading = "Overview"

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        _ = attrs
        t = tag.lower()
        if t in self._SKIP_TAGS:
            self._skip_depth += 1
            return
        if self._skip_depth > 0:
            return
        if t == "title":
            self._in_title = True
        elif t in self._HEADING_TAGS:
            self._flush_section()
            self._heading_level = self._HEADING_TAGS[t]
            self._heading_buf.clear()
        elif t == "li":
            self._body_buf.append("\n- ")
        elif t == "tr":
            self._in_tr = True
            self._row_cells = []
        elif t in {"td", "th"} and self._in_tr:
            self._in_cell = True
            self._cell_buf = []
        elif t in self._BLOCK_BREAK_TAGS:
            self._body_buf.append("\n")

    def handle_endtag(self, tag: str) -> None:
        t = tag.lower()
        if t in self._SKIP_TAGS:
            if self._skip_depth > 0:
                self._skip_depth -= 1
            return
        if self._skip_depth > 0:
            return
        if t == "title":
            self._in_title = False
        elif t in self._HEADING_TAGS and self._heading_level is not None:
            heading = re.sub(r"\s+", " ", "".join(self._heading_buf)).strip()
            if heading:
                self._current_heading = heading
            self._heading_level = None
            self._heading_buf.clear()
        elif t in {"td", "th"} and self._in_cell:
            cell = re.sub(r"\s+", " ", "".join(self._cell_buf)).strip()
            self._row_cells.append(cell)
            self._in_cell = False
            self._cell_buf = []
        elif t == "tr" and self._in_tr:
            if any(self._row_cells):
                self._body_buf.append("\n| " + " | ".join(self._row_cells) + " |\n")
            self._in_tr = False
            self._row_cells = []
        elif t in self._BLOCK_BREAK_TAGS:
            self._body_buf.append("\n")

    def handle_data(self, data: str) -> None:
        if self._skip_depth > 0 or not data:
            return
        if self._in_title:
            self._title_buf.append(data)
        elif self._heading_level is not None:
            self._heading_buf.append(data)
        elif self._in_cell:
            self._cell_buf.append(data)
        else:
            self._body_buf.append(data)

    def _flush_section(self) -> None:
        raw = "".join(self._body_buf).strip()
        self._body_buf.clear()
        if raw:
            self.sections.append(ExtractedSection(heading=self._current_heading, body=raw, page_number=1))

    def finish(self) -> tuple[str, list[ExtractedSection]]:
        self._flush_section()
        title = re.sub(r"\s+", " ", "".join(self._title_buf)).strip()
        return title, self.sections


class DocumentParserRegistry:
    """
    Pure-stdlib document validator and text/structure extractor supporting:
    PDF, DOCX, TXT, Markdown, HTML, CSV, JSON, and JSONL.
    Enforces size limits, magic-byte consistency, corruption checks, and encrypted-file rejection.
    """

    def __init__(self, max_bytes: int = 20 * 1024 * 1024) -> None:
        self.max_bytes = max(1, int(max_bytes))

    def validate_and_extract(
        self,
        *,
        raw_bytes: bytes,
        filename: str,
        mime_type: str | None = None,
        explicit_format: str | None = None,
        title_override: str | None = None,
    ) -> ExtractedDocument:
        if not raw_bytes:
            raise BadRequestError("EMPTY_DOCUMENT", "Uploaded document is empty.")
        if len(raw_bytes) > self.max_bytes:
            raise BadRequestError(
                "DOCUMENT_TOO_LARGE",
                f"Document size ({len(raw_bytes)} bytes) exceeds max limit ({self.max_bytes} bytes).",
            )
        doc_format = DocumentFormat.resolve(filename, mime_type=mime_type, explicit_format=explicit_format)
        fallback_title = (title_override or "").strip() or self._stem_title(filename)

        if doc_format == DocumentFormat.PDF:
            return self._extract_pdf(raw_bytes, fallback_title)
        if doc_format == DocumentFormat.DOCX:
            return self._extract_docx(raw_bytes, fallback_title)
        if doc_format == DocumentFormat.HTML:
            return self._extract_html(raw_bytes, fallback_title)
        if doc_format == DocumentFormat.MARKDOWN:
            return self._extract_markdown(raw_bytes, fallback_title)
        if doc_format == DocumentFormat.CSV:
            return self._extract_csv(raw_bytes, fallback_title)
        if doc_format in {DocumentFormat.JSON, DocumentFormat.JSONL}:
            return self._extract_json_or_jsonl(raw_bytes, doc_format, fallback_title)
        return self._extract_txt(raw_bytes, fallback_title)

    @staticmethod
    def _stem_title(filename: str) -> str:
        clean = (filename or "Untitled Document").rsplit("/", 1)[-1].rsplit("\\", 1)[-1]
        if "." in clean:
            clean = clean.rsplit(".", 1)[0]
        return clean.replace("_", " ").strip() or "Untitled Document"

    @staticmethod
    def _decode_text(raw_bytes: bytes, doc_format: DocumentFormat) -> str:
        if b"\x00" in raw_bytes[:2048] and not raw_bytes.startswith((b"\xff\xfe", b"\xfe\xff")):
            raise BadRequestError(
                "CORRUPTED_DOCUMENT",
                f"Binary null bytes found inside declared {doc_format.value.upper()} document.",
            )
        for enc in ("utf-8-sig", "utf-8", "utf-16", "latin-1"):
            try:
                text = raw_bytes.decode(enc)
                if text.strip():
                    return text
            except UnicodeDecodeError:
                continue
        raise BadRequestError("EMPTY_EXTRACTED_TEXT", "Document contains no readable text content.")

    def _extract_txt(self, raw_bytes: bytes, fallback_title: str) -> ExtractedDocument:
        text = self._decode_text(raw_bytes, DocumentFormat.TXT).strip()
        if not text:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", "Text document contains no readable text.")
        return ExtractedDocument(
            title=fallback_title,
            text=text,
            doc_format=DocumentFormat.TXT,
            mime_type=DocumentFormat.TXT.canonical_mime,
            sections=(ExtractedSection(heading="Document Body", body=text, page_number=1),),
            page_count=1,
        )

    def _extract_markdown(self, raw_bytes: bytes, fallback_title: str) -> ExtractedDocument:
        raw_text = self._decode_text(raw_bytes, DocumentFormat.MARKDOWN)
        title = fallback_title
        author = ""
        published_at = ""
        body = raw_text.lstrip()
        if body.startswith("---\n") or body.startswith("---\r\n"):
            parts = re.split(r"\r?\n---\r?\n", body[4:], maxsplit=1)
            if len(parts) == 2:
                frontmatter, body = parts
                for line in frontmatter.splitlines():
                    if ":" not in line:
                        continue
                    k, v = line.split(":", 1)
                    kl = k.strip().lower()
                    val = v.strip().strip("\"'")
                    if kl == "title" and val:
                        title = val
                    elif kl in {"author", "publisher"} and val:
                        author = val
                    elif kl in {"date", "published_at"} and val:
                        published_at = val

        sections: list[ExtractedSection] = []
        cur_heading = title
        cur_level = 1
        buf: list[str] = []
        for line in body.splitlines():
            m = re.match(r"^(#{1,6})\s+(.+)$", line.strip())
            if m:
                if "".join(buf).strip():
                    sections.append(ExtractedSection(heading=cur_heading, body="\n".join(buf).strip(), level=cur_level))
                    buf.clear()
                cur_level = len(m.group(1))
                cur_heading = m.group(2).strip()
                if cur_level == 1 and title == fallback_title:
                    title = cur_heading
            else:
                buf.append(line)
        if "\n".join(buf).strip():
            sections.append(ExtractedSection(heading=cur_heading, body="\n".join(buf).strip(), level=cur_level))
        clean_full = "\n\n".join(f"{s.heading}\n{s.body}".strip() for s in sections).strip()
        if not clean_full:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", "Markdown document has no readable content.")
        return ExtractedDocument(
            title=title,
            text=clean_full,
            doc_format=DocumentFormat.MARKDOWN,
            mime_type=DocumentFormat.MARKDOWN.canonical_mime,
            sections=tuple(sections),
            author=author,
            published_at=published_at,
        )

    def _extract_html(self, raw_bytes: bytes, fallback_title: str) -> ExtractedDocument:
        raw_text = self._decode_text(raw_bytes, DocumentFormat.HTML)
        parser = _SafeHtmlExtractor()
        parser.feed(raw_text)
        parser.close()
        parsed_title, sections = parser.finish()
        title = parsed_title or fallback_title
        if not sections:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", "HTML document contains no visible text after removing scripts and styles.")
        full = "\n\n".join(f"{s.heading}\n{s.body}".strip() for s in sections).strip()
        return ExtractedDocument(
            title=title,
            text=full,
            doc_format=DocumentFormat.HTML,
            mime_type=DocumentFormat.HTML.canonical_mime,
            sections=tuple(sections),
        )

    def _extract_csv(self, raw_bytes: bytes, fallback_title: str) -> ExtractedDocument:
        raw_text = self._decode_text(raw_bytes, DocumentFormat.CSV)
        reader = csv.reader(io.StringIO(raw_text))
        rows = [r for r in reader if any(cell.strip() for cell in r)]
        if not rows:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", "CSV document contains no rows.")
        header = rows[0]
        formatted_rows = []
        for idx, row in enumerate(rows[1:], start=1):
            pairs = [
                f"{header[c] if c < len(header) and header[c].strip() else f'col_{c+1}'}: {val.strip()}"
                for c, val in enumerate(row)
                if val.strip()
            ]
            if pairs:
                formatted_rows.append(f"Row {idx}: " + "; ".join(pairs))
        body = "\n".join(formatted_rows) if formatted_rows else ", ".join(header)
        return ExtractedDocument(
            title=fallback_title,
            text=body,
            doc_format=DocumentFormat.CSV,
            mime_type=DocumentFormat.CSV.canonical_mime,
            sections=(ExtractedSection(heading="CSV Records", body=body, page_number=1),),
        )

    def _extract_json_or_jsonl(
        self,
        raw_bytes: bytes,
        doc_format: DocumentFormat,
        fallback_title: str,
    ) -> ExtractedDocument:
        raw_text = self._decode_text(raw_bytes, doc_format).strip()
        lines_out: list[str] = []
        try:
            if doc_format == DocumentFormat.JSONL:
                for idx, raw_line in enumerate(raw_text.splitlines(), start=1):
                    if not raw_line.strip():
                        continue
                    obj = json.loads(raw_line)
                    lines_out.append(f"Record {idx}: {self._flatten_json(obj)}")
            else:
                obj = json.loads(raw_text)
                if isinstance(obj, list):
                    for idx, item in enumerate(obj, start=1):
                        lines_out.append(f"Item {idx}: {self._flatten_json(item)}")
                else:
                    lines_out.append(self._flatten_json(obj))
        except json.JSONDecodeError as exc:
            raise BadRequestError("CORRUPTED_DOCUMENT", f"Invalid {doc_format.value.upper()} syntax: line {exc.lineno}.") from exc
        body = "\n".join(line for line in lines_out if line.strip()).strip()
        if not body:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", f"{doc_format.value.upper()} document has no extractable text.")
        return ExtractedDocument(
            title=fallback_title,
            text=body,
            doc_format=doc_format,
            mime_type=doc_format.canonical_mime,
            sections=(ExtractedSection(heading=f"{doc_format.value.upper()} Content", body=body),),
        )

    @classmethod
    def _flatten_json(cls, value: Any, prefix: str = "") -> str:
        if isinstance(value, dict):
            parts = [cls._flatten_json(v, f"{prefix}.{k}" if prefix else str(k)) for k, v in value.items()]
            return "; ".join(p for p in parts if p)
        if isinstance(value, list):
            parts = [cls._flatten_json(v, prefix) for v in value]
            return ", ".join(p for p in parts if p)
        if value is None:
            return ""
        text = str(value).strip()
        return f"{prefix}: {text}" if prefix and text else text

    def _extract_docx(self, raw_bytes: bytes, fallback_title: str) -> ExtractedDocument:
        if not raw_bytes.startswith(b"PK"):
            raise BadRequestError("CORRUPTED_DOCUMENT", "Invalid DOCX signature (expected ZIP container).")
        try:
            with zipfile.ZipFile(io.BytesIO(raw_bytes)) as zf:
                if "word/document.xml" not in zf.namelist():
                    raise BadRequestError("CORRUPTED_DOCUMENT", "DOCX archive is missing word/document.xml.")
                doc_xml = zf.read("word/document.xml")
                core_xml = zf.read("docProps/core.xml") if "docProps/core.xml" in zf.namelist() else b""
        except zipfile.BadZipFile as exc:
            raise BadRequestError("CORRUPTED_DOCUMENT", "DOCX file is corrupted or unreadable.") from exc

        title = fallback_title
        author = ""
        published_at = ""
        if core_xml:
            try:
                core_root = ET.fromstring(core_xml)
                for elem in core_root.iter():
                    tag = elem.tag.rsplit("}", 1)[-1].lower()
                    val = (elem.text or "").strip()
                    if tag == "title" and val:
                        title = val
                    elif tag == "creator" and val:
                        author = val
                    elif tag == "created" and val:
                        published_at = val[:10]
            except ET.ParseError:
                pass

        try:
            root = ET.fromstring(doc_xml)
        except ET.ParseError as exc:
            raise BadRequestError("CORRUPTED_DOCUMENT", "DOCX word/document.xml could not be parsed.") from exc

        sections: list[ExtractedSection] = []
        cur_heading = title
        buf: list[str] = []
        body_elem = next((el for el in root.iter() if el.tag.endswith("}body") or el.tag == "body"), root)

        for child in list(body_elem):
            local = child.tag.rsplit("}", 1)[-1]
            if local == "p":
                p_style = ""
                for el in child.iter():
                    if el.tag.rsplit("}", 1)[-1] == "pStyle":
                        for k, v in el.attrib.items():
                            if k.endswith("val"):
                                p_style = v.lower()
                text = self._xml_text(child).strip()
                if not text:
                    continue
                if p_style.startswith("heading") or p_style == "title":
                    if buf:
                        sections.append(ExtractedSection(heading=cur_heading, body="\n".join(buf)))
                        buf.clear()
                    cur_heading = text
                    if p_style == "title" and title == fallback_title:
                        title = text
                else:
                    buf.append(text)
            elif local == "tbl":
                rows_text: list[str] = []
                for tr in child:
                    if tr.tag.rsplit("}", 1)[-1] != "tr":
                        continue
                    cells = [self._xml_text(tc).strip() for tc in tr if tc.tag.rsplit("}", 1)[-1] == "tc"]
                    if any(cells):
                        rows_text.append("| " + " | ".join(cells) + " |")
                if rows_text:
                    buf.append("\n".join(rows_text))

        if buf:
            sections.append(ExtractedSection(heading=cur_heading, body="\n".join(buf)))
        full = "\n\n".join(f"{s.heading}\n{s.body}".strip() for s in sections).strip()
        if not full:
            raise BadRequestError("EMPTY_EXTRACTED_TEXT", "DOCX document contains no readable text.")
        return ExtractedDocument(
            title=title,
            text=full,
            doc_format=DocumentFormat.DOCX,
            mime_type=DocumentFormat.DOCX.canonical_mime,
            sections=tuple(sections),
            author=author,
            published_at=published_at,
        )

    @staticmethod
    def _xml_text(node: ET.Element) -> str:
        parts: list[str] = []
        for elem in node.iter():
            local = elem.tag.rsplit("}", 1)[-1]
            if local == "t" and elem.text:
                parts.append(elem.text)
            elif local == "tab":
                parts.append("\t")
            elif local in {"br", "cr"}:
                parts.append("\n")
        return "".join(parts)

    def _extract_pdf(self, raw_bytes: bytes, fallback_title: str) -> ExtractedDocument:
        if not raw_bytes.lstrip().startswith(b"%PDF-"):
            raise BadRequestError("CORRUPTED_DOCUMENT", "Invalid PDF header (%PDF- signature missing).")
        if b"/Encrypt" in raw_bytes:
            raise BadRequestError("PDF_ENCRYPTED", "Encrypted or password-protected PDFs cannot be ingested.")

        pages_text: list[str] = []
        # Extract from compressed and uncompressed PDF content streams cleanly
        for match in re.finditer(rb"stream\r?\n(.*?)\r?\nendstream", raw_bytes, flags=re.DOTALL):
            stream_data = match.group(1)
            decoded: bytes | None = None
            try:
                decoded = zlib.decompress(stream_data)
            except zlib.error:
                decoded = stream_data
            text_ops = self._extract_pdf_text_operators(decoded)
            if text_ops.strip():
                pages_text.append(text_ops.strip())

        # Also inspect uncompressed BT..ET blocks outside standard streams if none found
        if not pages_text:
            direct = self._extract_pdf_text_operators(raw_bytes)
            if direct.strip():
                pages_text.append(direct.strip())

        if not pages_text:
            raise BadRequestError(
                "PDF_NO_EXTRACTABLE_TEXT",
                "PDF contains no extractable text layer (scanned/image-only or unsupported font encoding).",
            )

        sections = tuple(
            ExtractedSection(heading=f"Page {idx}", body=page_body, page_number=idx)
            for idx, page_body in enumerate(pages_text, start=1)
        )
        full = "\n\n".join(s.body for s in sections)
        return ExtractedDocument(
            title=fallback_title,
            text=full,
            doc_format=DocumentFormat.PDF,
            mime_type=DocumentFormat.PDF.canonical_mime,
            sections=sections,
            page_count=len(sections),
        )

    @staticmethod
    def _extract_pdf_text_operators(blob: bytes) -> str:
        decoded = blob.decode("latin-1", errors="ignore")
        pieces: list[str] = []
        for bt_block in re.finditer(r"BT\b(.*?)\bET\b", decoded, flags=re.DOTALL):
            block = bt_block.group(1)
            line_parts: list[str] = []
            for lit in re.finditer(r"\((?:\\.|[^\\)])*\)\s*(?:Tj|'|\"|\])|\[(.*?)\]\s*TJ", block, flags=re.DOTALL):
                raw = lit.group(0)
                if raw.endswith("TJ"):
                    inner = lit.group(1) or ""
                    sub = [DocumentParserRegistry._unescape_pdf_str(m.group(1)) for m in re.finditer(r"\(((?:\\.|[^\\)])*)\)", inner)]
                    line_parts.append("".join(sub))
                else:
                    m = re.match(r"\(((?:\\.|[^\\)])*)\)", raw)
                    if m:
                        line_parts.append(DocumentParserRegistry._unescape_pdf_str(m.group(1)))
            joined = " ".join(p.strip() for p in line_parts if p.strip())
            if joined:
                pieces.append(joined)
        return "\n".join(pieces)

    @staticmethod
    def _unescape_pdf_str(raw: str) -> str:
        return (
            raw.replace(r"\(", "(")
            .replace(r"\)", ")")
            .replace(r"\\", "\\")
            .replace(r"\n", "\n")
            .replace(r"\r", " ")
            .replace(r"\t", " ")
        )
