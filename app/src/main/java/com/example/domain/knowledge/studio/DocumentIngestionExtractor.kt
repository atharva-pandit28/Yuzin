package com.example.domain.knowledge.studio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.training.DatasetFormat
import com.example.domain.training.TrainingSecurityPolicy
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Phase 25/32 Document Acquisition & Format-Specific Text Extractor.
 * Supports PDF, DOCX, HTML, TXT, Markdown, CSV, JSON, and JSONL from Android SAF URIs or raw byte streams.
 * Never fakes extraction success on empty, binary-corrupt, or image-only encrypted files.
 */
object DocumentIngestionExtractor {

    const val MAX_CLIENT_INGESTION_BYTES: Long = TrainingSecurityPolicy.MAX_CLIENT_UPLOAD_BYTES // 50 MB
    private const val MAX_EXTRACTED_CHARS: Int = 2_500_000

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun resolveFileMetadata(context: Context, uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
        var size = -1L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        val queriedName = cursor.getString(nameIdx)?.trim().orEmpty()
                        if (queriedName.isNotBlank()) name = queriedName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return name.ifBlank { "document_${System.currentTimeMillis()}" } to size
    }

    fun extractFromUri(
        context: Context,
        uri: Uri,
        explicitFileName: String? = null,
        explicitFormat: DatasetFormat? = null
    ): DocumentExtractionResult {
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme !in setOf("content", "file")) {
            return failure(
                fileName = explicitFileName ?: "unknown",
                format = explicitFormat,
                bytes = ByteArray(0),
                code = "UNSUPPORTED_URI_SCHEME",
                message = "Blocked unsupported URI scheme '$scheme'. Select a local file via Android Storage Access Framework."
            )
        }
        val (queriedName, queriedSize) = resolveFileMetadata(context, uri)
        val fileName = explicitFileName?.takeIf { it.isNotBlank() } ?: queriedName
        if (fileName.contains("..") || fileName.contains('\\')) {
            return failure(
                fileName = fileName,
                format = explicitFormat,
                bytes = ByteArray(0),
                code = "UNSAFE_PATH",
                message = "Unsafe file name/path rejected."
            )
        }
        if (queriedSize > MAX_CLIENT_INGESTION_BYTES) {
            return failure(
                fileName = fileName,
                format = explicitFormat,
                bytes = ByteArray(0),
                code = "FILE_TOO_LARGE",
                message = "File exceeds the 50 MB ingestion limit."
            )
        }
        val mimeType = try { context.contentResolver.getType(uri) } catch (_: Exception) { null }
        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return failure(
                    fileName = fileName,
                    format = explicitFormat,
                    bytes = ByteArray(0),
                    code = "STREAM_UNAVAILABLE",
                    message = "Unable to open input stream for selected document."
                )
            stream.use { input ->
                val rawBytes = readBoundedBytes(input, MAX_CLIENT_INGESTION_BYTES)
                    ?: return failure(
                        fileName = fileName,
                        format = explicitFormat,
                        bytes = ByteArray(0),
                        code = "FILE_TOO_LARGE",
                        message = "File exceeds the 50 MB ingestion limit."
                    )
                extractFromBytes(
                    bytes = rawBytes,
                    fileName = fileName,
                    mimeType = mimeType,
                    explicitFormat = explicitFormat
                )
            }
        } catch (e: SecurityException) {
            failure(
                fileName = fileName,
                format = explicitFormat,
                bytes = ByteArray(0),
                code = "URI_PERMISSION_DENIED",
                message = "Storage access permission missing or revoked for this document: ${e.message ?: "SecurityException"}"
            )
        } catch (e: Exception) {
            failure(
                fileName = fileName,
                format = explicitFormat,
                bytes = ByteArray(0),
                code = "READ_ERROR",
                message = "Failed reading document stream: ${e.message ?: "Unknown I/O error"}"
            )
        }
    }

    fun extractFromBytes(
        bytes: ByteArray,
        fileName: String,
        mimeType: String? = null,
        explicitFormat: DatasetFormat? = null
    ): DocumentExtractionResult {
        if (fileName.contains("..") || fileName.contains('\\')) {
            return failure(
                fileName = fileName,
                format = explicitFormat,
                bytes = bytes,
                code = "UNSAFE_PATH",
                message = "Unsafe file path characters detected."
            )
        }
        if (bytes.isEmpty()) {
            return failure(
                fileName = fileName,
                format = explicitFormat ?: detectFormat(fileName, mimeType, bytes),
                bytes = bytes,
                code = "EMPTY_DOCUMENT",
                message = "Document is empty (0 bytes)."
            )
        }
        if (bytes.size.toLong() > MAX_CLIENT_INGESTION_BYTES) {
            return failure(
                fileName = fileName,
                format = explicitFormat,
                bytes = ByteArray(0),
                code = "FILE_TOO_LARGE",
                message = "File size exceeds 50 MB limit."
            )
        }

        val detected = explicitFormat ?: detectFormat(fileName, mimeType, bytes)
            ?: return failure(
                fileName = fileName,
                format = null,
                bytes = bytes,
                code = "UNSUPPORTED_FORMAT",
                message = "Unsupported or unrecognized file format for '$fileName'. Supported: PDF, DOCX, HTML, TXT, MD, CSV, JSON, JSONL."
            )

        return when (detected) {
            DatasetFormat.TXT -> extractPlainText(bytes, fileName, isMarkdown = false)
            DatasetFormat.MARKDOWN -> extractPlainText(bytes, fileName, isMarkdown = true)
            DatasetFormat.HTML -> extractHtml(bytes, fileName)
            DatasetFormat.CSV -> extractCsv(bytes, fileName)
            DatasetFormat.JSON -> extractJson(bytes, fileName)
            DatasetFormat.JSONL -> extractJsonl(bytes, fileName)
            DatasetFormat.DOCX -> extractDocx(bytes, fileName)
            DatasetFormat.PDF -> extractPdf(bytes, fileName)
        }
    }

    fun detectFormat(fileName: String, mimeType: String?, bytes: ByteArray): DatasetFormat? {
        DatasetFormat.fromExtensionOrMime(fileName, mimeType)?.let { return it }
        if (bytes.size >= 5 && bytes.copyOfRange(0, 5).toString(Charsets.US_ASCII) == "%PDF-") {
            return DatasetFormat.PDF
        }
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return DatasetFormat.DOCX
        }
        val sample = try {
            bytes.copyOfRange(0, minOf(bytes.size, 512)).toString(Charsets.UTF_8).trimStart()
        } catch (_: Exception) {
            ""
        }
        val sampleLower = sample.lowercase(Locale.ROOT)
        return when {
            sampleLower.startsWith("<!doctype html") ||
                sampleLower.startsWith("<html") ||
                (sampleLower.contains("<head") && sampleLower.contains("<body")) -> DatasetFormat.HTML
            sample.startsWith("{") && sample.contains("\n{") -> DatasetFormat.JSONL
            sample.startsWith("{") || sample.startsWith("[") -> DatasetFormat.JSON
            sample.startsWith("# ") || sample.contains("\n## ") -> DatasetFormat.MARKDOWN
            sample.isNotBlank() -> DatasetFormat.TXT
            else -> null
        }
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeTextValidated(bytes: ByteArray): Pair<String, String>? {
        if (bytes.isEmpty()) return null
        val (charset, offset) = when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                Charsets.UTF_8 to 3
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                Charsets.UTF_16BE to 2
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                Charsets.UTF_16LE to 2
            else -> Charsets.UTF_8 to 0
        }

        // Reject raw null bytes in UTF-8 plain text (corrupted binary disguised as text)
        val payload = if (offset > 0) bytes.copyOfRange(offset, bytes.size) else bytes
        if (charset == Charsets.UTF_8 && payload.any { it == 0.toByte() }) {
            return null
        }

        return try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val decoded = decoder.decode(ByteBuffer.wrap(payload)).toString()
            decoded to charset.name()
        } catch (_: Exception) {
            // Try UTF-8 lenient only if invalid-replacement ratio stays tiny (<2%)
            val fallback = payload.toString(Charsets.UTF_8)
            val badChars = fallback.count { it == '\uFFFD' }
            if (fallback.isNotEmpty() && (badChars.toDouble() / fallback.length.toDouble()) <= 0.02) {
                fallback to "UTF-8 (lossy-safe)"
            } else {
                null
            }
        }
    }

    private fun extractPlainText(
        bytes: ByteArray,
        fileName: String,
        isMarkdown: Boolean
    ): DocumentExtractionResult {
        val hash = computeSha256Hex(bytes)
        val decodedPair = decodeTextValidated(bytes)
            ?: return failure(
                fileName = fileName,
                format = if (isMarkdown) DatasetFormat.MARKDOWN else DatasetFormat.TXT,
                bytes = bytes,
                code = "INVALID_ENCODING",
                message = "File is not valid UTF-8/UTF-16 text or contains binary corruption."
            )
        val (rawText, encoding) = decodedPair
        if (rawText.isBlank()) {
            return failure(
                fileName = fileName,
                format = if (isMarkdown) DatasetFormat.MARKDOWN else DatasetFormat.TXT,
                bytes = bytes,
                code = "EMPTY_DOCUMENT",
                message = "Text document contains only whitespace."
            )
        }

        val capped = rawText.take(MAX_EXTRACTED_CHARS)
        var title: String? = null
        var author: String? = null
        var pubDate: String? = null
        val sections = mutableListOf<ExtractedStructuredSection>()

        if (isMarkdown) {
            var bodyText = capped
            if (bodyText.startsWith("---\n") || bodyText.startsWith("---\r\n")) {
                val endIdx = bodyText.indexOf("\n---", startIndex = 4)
                if (endIdx > 4) {
                    val frontMatter = bodyText.substring(4, endIdx)
                    frontMatter.lines().forEach { line ->
                        val key = line.substringBefore(':').trim().lowercase(Locale.ROOT)
                        val value = line.substringAfter(':', "").trim().trim('"', '\'')
                        if (value.isNotBlank()) {
                            when (key) {
                                "title" -> title = value
                                "author", "publisher" -> author = value
                                "date", "published", "publication_date" -> pubDate = value
                            }
                        }
                    }
                    bodyText = bodyText.substring(endIdx + 4).trimStart()
                }
            }

            var currentHeading = title ?: fileName.substringBeforeLast('.')
            val buffer = StringBuilder()
            bodyText.lines().forEach { line ->
                val trimmed = line.trim()
                val headingMatch = Regex("""^#{1,6}\s+(.+)$""").find(trimmed)
                if (headingMatch != null) {
                    if (buffer.isNotBlank()) {
                        sections.add(ExtractedStructuredSection(currentHeading, buffer.toString().trim()))
                        buffer.clear()
                    }
                    currentHeading = headingMatch.groupValues[1].trim()
                    if (title == null) title = currentHeading
                } else {
                    buffer.appendLine(line)
                }
            }
            if (buffer.isNotBlank()) {
                sections.add(ExtractedStructuredSection(currentHeading, buffer.toString().trim()))
            }
        } else {
            val paragraphs = capped.split(Regex("""\r?\n\s*\r?\n""")).map { it.trim() }.filter { it.isNotBlank() }
            if (paragraphs.size <= 1) {
                sections.add(ExtractedStructuredSection(fileName.substringBeforeLast('.'), capped.trim()))
            } else {
                var idx = 1
                val chunkBuf = StringBuilder()
                paragraphs.forEach { para ->
                    if (chunkBuf.length + para.length > 1800 && chunkBuf.isNotBlank()) {
                        sections.add(ExtractedStructuredSection("${fileName.substringBeforeLast('.')} (Part $idx)", chunkBuf.toString().trim()))
                        chunkBuf.clear()
                        idx++
                    }
                    chunkBuf.appendLine(para).appendLine()
                }
                if (chunkBuf.isNotBlank()) {
                    sections.add(ExtractedStructuredSection("${fileName.substringBeforeLast('.')} (Part $idx)", chunkBuf.toString().trim()))
                }
            }
        }

        val warnings = mutableListOf<String>()
        if (rawText.length > MAX_EXTRACTED_CHARS) {
            warnings.add("Document exceeded $MAX_EXTRACTED_CHARS chars and was safely capped.")
        }

        val combinedText = sections.joinToString("\n\n") { "${it.heading}\n${it.body}" }.ifBlank { capped.trim() }
        return DocumentExtractionResult(
            success = true,
            detectedFormat = if (isMarkdown) DatasetFormat.MARKDOWN else DatasetFormat.TXT,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = hash,
            rawExtractedText = combinedText,
            sections = sections.ifEmpty { listOf(ExtractedStructuredSection(fileName, combinedText)) },
            recordCount = sections.size.coerceAtLeast(1),
            extractedTitle = title,
            extractedAuthor = author,
            extractedDate = pubDate,
            encodingUsed = encoding,
            warnings = warnings
        )
    }

    private fun extractHtml(bytes: ByteArray, fileName: String): DocumentExtractionResult {
        val hash = computeSha256Hex(bytes)
        val decodedPair = decodeTextValidated(bytes)
            ?: return failure(
                fileName = fileName,
                format = DatasetFormat.HTML,
                bytes = bytes,
                code = "INVALID_ENCODING",
                message = "HTML document is not valid UTF-8/UTF-16 text or contains binary corruption."
            )
        val (rawHtml, encoding) = decodedPair
        if (rawHtml.isBlank()) {
            return failure(fileName, DatasetFormat.HTML, bytes, "EMPTY_DOCUMENT", "HTML file is empty.")
        }

        val cappedHtml = rawHtml.take(MAX_EXTRACTED_CHARS * 2)
        val extractedTitle = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(cappedHtml)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }
        val extractedAuthor = Regex(
            """<meta[^>]*name=["'](?:author|publisher)["'][^>]*content=["']([^"']{1,200})["'][^>]*>""",
            setOf(RegexOption.IGNORE_CASE)
        ).find(cappedHtml)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }
        val extractedDate = Regex(
            """<meta[^>]*name=["'](?:date|published|article:published_time)["'][^>]*content=["']([^"']{1,80})["'][^>]*>""",
            setOf(RegexOption.IGNORE_CASE)
        ).find(cappedHtml)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }

        // Strip unsafe or boilerplate non-content tags completely before visible text extraction
        var cleanedHtml = cappedHtml
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<noscript\b[^>]*>.*?</noscript>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<iframe\b[^>]*>.*?</iframe>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")

        // Convert structural blocks & table cells to clean markdown/text markers
        cleanedHtml = cleanedHtml
            .replace(Regex("""<h([1-6])\b[^>]*>(.*?)</h\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) { m ->
                "\n\n##HTML_HEADING## ${stripInlineTags(m.groupValues[2])}\n"
            }
            .replace(Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) { m ->
                val cells = Regex("""<t[hd]\b[^>]*>(.*?)</t[hd]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .findAll(m.groupValues[1])
                    .map { stripInlineTags(it.groupValues[1]) }
                    .filter { it.isNotBlank() }
                    .toList()
                if (cells.isNotEmpty()) "\n${cells.joinToString(" | ")}\n" else "\n"
            }
            .replace(Regex("""<li\b[^>]*>""", RegexOption.IGNORE_CASE), "\n• ")
            .replace(Regex("""<(?:p|div|section|article|blockquote|br|hr)\b[^>]*>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|div|section|article|blockquote|li|ul|ol|table)>""", RegexOption.IGNORE_CASE), "\n")

        val strippedText = decodeHtmlEntities(
            cleanedHtml.replace(Regex("""<[^>]+>"""), " ")
        )
        val lines = strippedText.lines()
            .map { it.replace(Regex("""[ \t]+"""), " ").trim() }
            .filter { it.isNotBlank() }

        val sections = mutableListOf<ExtractedStructuredSection>()
        var currentHeading = extractedTitle ?: fileName.substringBeforeLast('.').ifBlank { "HTML Document" }
        val bodyBuf = StringBuilder()
        for (line in lines) {
            if (line.startsWith("##HTML_HEADING##")) {
                if (bodyBuf.isNotBlank()) {
                    sections.add(ExtractedStructuredSection(currentHeading, bodyBuf.toString().trim()))
                    bodyBuf.clear()
                }
                val h = line.removePrefix("##HTML_HEADING##").trim()
                if (h.isNotBlank()) currentHeading = h
            } else {
                bodyBuf.appendLine(line)
            }
        }
        if (bodyBuf.isNotBlank()) {
            sections.add(ExtractedStructuredSection(currentHeading, bodyBuf.toString().trim()))
        }

        val combined = sections.joinToString("\n\n") { "${it.heading}\n${it.body}" }
            .trim()
            .take(MAX_EXTRACTED_CHARS)
        if (combined.isBlank()) {
            return failure(
                fileName = fileName,
                format = DatasetFormat.HTML,
                bytes = bytes,
                code = "EMPTY_DOCUMENT",
                message = "HTML contains no readable visible text after removing scripts and styling."
            )
        }
        return DocumentExtractionResult(
            success = true,
            detectedFormat = DatasetFormat.HTML,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = hash,
            rawExtractedText = combined,
            sections = sections,
            recordCount = sections.size.coerceAtLeast(1),
            extractedTitle = extractedTitle ?: sections.firstOrNull()?.heading,
            extractedAuthor = extractedAuthor,
            extractedDate = extractedDate,
            encodingUsed = encoding
        )
    }

    private fun stripInlineTags(htmlFragment: String): String =
        decodeHtmlEntities(htmlFragment.replace(Regex("""<[^>]+>"""), " "))
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun decodeHtmlEntities(input: String): String {
        var text = input
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
            .replace("&apos;", "'", ignoreCase = true)
        text = Regex("""&#x([0-9a-fA-F]{1,6});""").replace(text) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && cp in 9..0x10FFFF) String(Character.toChars(cp)) else ""
        }
        text = Regex("""&#(\d{1,7});""").replace(text) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp in 9..0x10FFFF) String(Character.toChars(cp)) else ""
        }
        return text
    }

    private fun extractCsv(bytes: ByteArray, fileName: String): DocumentExtractionResult {
        val decodedPair = decodeTextValidated(bytes)
            ?: return failure(fileName, DatasetFormat.CSV, bytes, "INVALID_ENCODING", "CSV file is not valid text encoding.")
        val (text, encoding) = decodedPair
        if (text.isBlank()) {
            return failure(fileName, DatasetFormat.CSV, bytes, "EMPTY_DOCUMENT", "CSV file is empty.")
        }

        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = when {
            firstLine.count { it == ',' } >= firstLine.count { it == ';' } && firstLine.count { it == ',' } >= firstLine.count { it == '\t' } -> ','
            firstLine.count { it == ';' } >= firstLine.count { it == '\t' } -> ';'
            else -> '\t'
        }

        val rows = parseRfc4180Csv(text, delimiter)
            ?: return failure(fileName, DatasetFormat.CSV, bytes, "CORRUPTED_CSV", "Malformed CSV: unclosed quoted cell detected.")
        val nonEmptyRows = rows.filter { row -> row.any { it.isNotBlank() } }
        if (nonEmptyRows.size < 2) {
            return failure(fileName, DatasetFormat.CSV, bytes, "EMPTY_DOCUMENT", "CSV must contain a header row and at least one data row.")
        }

        val headers = nonEmptyRows.first().mapIndexed { i, h -> h.trim().ifBlank { "col_${i + 1}" } }
        val sections = mutableListOf<ExtractedStructuredSection>()
        nonEmptyRows.drop(1).forEachIndexed { rowIdx, cells ->
            val pairs = headers.mapIndexedNotNull { idx, col ->
                val value = cells.getOrNull(idx)?.trim().orEmpty()
                if (value.isNotBlank()) "$col: $value" else null
            }
            if (pairs.isNotEmpty()) {
                val rowTitle = cells.firstOrNull()?.trim()?.takeIf { it.isNotBlank() && it.length <= 80 }
                    ?: "Row ${rowIdx + 1}"
                sections.add(
                    ExtractedStructuredSection(
                        heading = rowTitle,
                        body = pairs.joinToString("\n")
                    )
                )
            }
        }
        if (sections.isEmpty()) {
            return failure(fileName, DatasetFormat.CSV, bytes, "EMPTY_DOCUMENT", "CSV rows contain no readable cell values.")
        }
        val combined = sections.joinToString("\n\n") { "${it.heading}\n${it.body}" }.take(MAX_EXTRACTED_CHARS)
        return DocumentExtractionResult(
            success = true,
            detectedFormat = DatasetFormat.CSV,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = computeSha256Hex(bytes),
            rawExtractedText = combined,
            sections = sections,
            recordCount = sections.size,
            encodingUsed = encoding
        )
    }

    private fun parseRfc4180Csv(text: String, delimiter: Char): List<List<String>>? {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(cell.toString())
                        cell.clear()
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        currentRow.add(cell.toString())
                        cell.clear()
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(cell.toString())
                        cell.clear()
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (inQuotes) return null
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow)
        }
        return rows
    }

    private fun extractJson(bytes: ByteArray, fileName: String): DocumentExtractionResult {
        val decodedPair = decodeTextValidated(bytes)
            ?: return failure(fileName, DatasetFormat.JSON, bytes, "INVALID_ENCODING", "JSON file encoding is invalid.")
        val (text, encoding) = decodedPair
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            return failure(fileName, DatasetFormat.JSON, bytes, "EMPTY_DOCUMENT", "JSON file is empty.")
        }

        val sections = mutableListOf<ExtractedStructuredSection>()
        var docTitle: String? = null
        var docAuthor: String? = null
        var docDate: String? = null

        try {
            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val el = arr.opt(i)
                        sections.addAll(flattenJsonElement(el, "Record ${i + 1}"))
                    }
                }
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    docTitle = obj.optString("title", "").takeIf { it.isNotBlank() }
                    docAuthor = obj.optString("author", obj.optString("publisher", "")).takeIf { it.isNotBlank() }
                    docDate = obj.optString("publicationDate", obj.optString("date", "")).takeIf { it.isNotBlank() }

                    val nestedArrayKey = listOf("records", "items", "articles", "data", "entries", "documents")
                        .firstOrNull { obj.optJSONArray(it) != null }
                    if (nestedArrayKey != null) {
                        val arr = obj.getJSONArray(nestedArrayKey)
                        for (i in 0 until arr.length()) {
                            sections.addAll(flattenJsonElement(arr.opt(i), "Entry ${i + 1}"))
                        }
                    } else {
                        sections.addAll(flattenJsonElement(obj, docTitle ?: fileName.substringBeforeLast('.')))
                    }
                }
                else -> {
                    return failure(fileName, DatasetFormat.JSON, bytes, "CORRUPTED_JSON", "JSON root must be an object or array.")
                }
            }
        } catch (e: Exception) {
            return failure(fileName, DatasetFormat.JSON, bytes, "CORRUPTED_JSON", "Invalid JSON syntax: ${e.message ?: "Parse error"}")
        }

        if (sections.isEmpty()) {
            return failure(fileName, DatasetFormat.JSON, bytes, "EMPTY_DOCUMENT", "JSON contains no extractable text fields.")
        }

        val combined = sections.joinToString("\n\n") { "${it.heading}\n${it.body}" }.take(MAX_EXTRACTED_CHARS)
        return DocumentExtractionResult(
            success = true,
            detectedFormat = DatasetFormat.JSON,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = computeSha256Hex(bytes),
            rawExtractedText = combined,
            sections = sections,
            recordCount = sections.size,
            extractedTitle = docTitle,
            extractedAuthor = docAuthor,
            extractedDate = docDate,
            encodingUsed = encoding
        )
    }

    private fun extractJsonl(bytes: ByteArray, fileName: String): DocumentExtractionResult {
        val decodedPair = decodeTextValidated(bytes)
            ?: return failure(fileName, DatasetFormat.JSONL, bytes, "INVALID_ENCODING", "JSONL file encoding is invalid.")
        val (text, encoding) = decodedPair
        val nonEmptyLines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        if (nonEmptyLines.isEmpty()) {
            return failure(fileName, DatasetFormat.JSONL, bytes, "EMPTY_DOCUMENT", "JSONL file contains no lines.")
        }

        val sections = mutableListOf<ExtractedStructuredSection>()
        var malformedCount = 0
        nonEmptyLines.forEachIndexed { idx, line ->
            try {
                val obj = JSONObject(line)
                sections.addAll(flattenJsonElement(obj, "Line ${idx + 1}"))
            } catch (_: Exception) {
                malformedCount++
            }
        }

        if (sections.isEmpty()) {
            return failure(fileName, DatasetFormat.JSONL, bytes, "CORRUPTED_JSONL", "All $malformedCount JSONL lines failed JSON parsing.")
        }

        val warnings = mutableListOf<String>()
        if (malformedCount > 0) {
            warnings.add("$malformedCount malformed JSONL line(s) were skipped during extraction.")
        }
        val combined = sections.joinToString("\n\n") { "${it.heading}\n${it.body}" }.take(MAX_EXTRACTED_CHARS)
        return DocumentExtractionResult(
            success = true,
            detectedFormat = DatasetFormat.JSONL,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = computeSha256Hex(bytes),
            rawExtractedText = combined,
            sections = sections,
            recordCount = sections.size,
            encodingUsed = encoding,
            warnings = warnings
        )
    }

    private fun flattenJsonElement(el: Any?, defaultHeading: String): List<ExtractedStructuredSection> {
        return when (el) {
            is JSONObject -> {
                val heading = el.optString("title", "")
                    .ifBlank { el.optString("heading", "") }
                    .ifBlank { el.optString("instruction", "").take(90) }
                    .ifBlank { el.optString("question", "").take(90) }
                    .ifBlank { defaultHeading }

                val bodyParts = mutableListOf<String>()
                val directKeys = listOf("instruction", "question", "input", "context", "content", "text", "body", "answer", "output", "summary")
                for (k in directKeys) {
                    val v = el.optString(k, "").trim()
                    if (v.isNotBlank() && v != "null") {
                        bodyParts.add(if (k in setOf("instruction", "question", "input", "answer", "output")) "${k.replaceFirstChar { it.uppercase() }}: $v" else v)
                    }
                }
                val messages = el.optJSONArray("messages")
                if (messages != null) {
                    for (i in 0 until messages.length()) {
                        val m = messages.optJSONObject(i) ?: continue
                        val role = m.optString("role", "turn")
                        val content = m.optString("content", "").trim()
                        if (content.isNotBlank()) bodyParts.add("$role: $content")
                    }
                }
                if (bodyParts.isEmpty()) {
                    val keys = el.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = el.opt(k)
                        if (v != null && v != JSONObject.NULL && v.toString().isNotBlank()) {
                            bodyParts.add("$k: $v")
                        }
                    }
                }
                if (bodyParts.isEmpty()) emptyList()
                else listOf(ExtractedStructuredSection(heading, bodyParts.joinToString("\n")))
            }
            is String -> if (el.isNotBlank()) listOf(ExtractedStructuredSection(defaultHeading, el.trim())) else emptyList()
            else -> emptyList()
        }
    }

    private fun extractDocx(bytes: ByteArray, fileName: String): DocumentExtractionResult {
        val hash = computeSha256Hex(bytes)
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) {
            return failure(fileName, DatasetFormat.DOCX, bytes, "CORRUPTED_DOCX", "Invalid DOCX signature: expected OOXML ZIP header.")
        }

        var documentXml: ByteArray? = null
        var coreXml: ByteArray? = null
        var entryCount = 0

        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > 2000) break
                    val entryName = entry.name.lowercase(Locale.ROOT)
                    if (!entry.isDirectory && !entryName.contains("..")) {
                        when (entryName) {
                            "word/document.xml" -> documentXml = readBoundedBytes(zis, 20L * 1024L * 1024L)
                            "docprops/core.xml" -> coreXml = readBoundedBytes(zis, 1024L * 1024L)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            return failure(fileName, DatasetFormat.DOCX, bytes, "CORRUPTED_DOCX", "Corrupted DOCX archive: ${e.message ?: "ZIP error"}")
        }

        val docBytes = documentXml
            ?: return failure(fileName, DatasetFormat.DOCX, bytes, "CORRUPTED_DOCX", "DOCX archive is missing word/document.xml.")

        val sections = mutableListOf<ExtractedStructuredSection>()
        var extractedTitle: String? = null
        var extractedAuthor: String? = null
        var extractedDate: String? = null

        coreXml?.let { core ->
            try {
                val doc = newSecureXmlDocumentBuilder().parse(ByteArrayInputStream(core))
                extractedTitle = doc.getElementsByTagName("dc:title").item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
                    ?: doc.getElementsByTagName("title").item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
                extractedAuthor = doc.getElementsByTagName("dc:creator").item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
                extractedDate = doc.getElementsByTagName("dcterms:created").item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
            }
        }

        try {
            val xmlDoc = newSecureXmlDocumentBuilder().parse(ByteArrayInputStream(docBytes))
            val paragraphs = xmlDoc.getElementsByTagName("w:p")
            var currentHeading = extractedTitle ?: fileName.substringBeforeLast('.')
            val currentBody = StringBuilder()

            for (i in 0 until paragraphs.length) {
                val pElem = paragraphs.item(i) as? Element ?: continue
                val pStyleNodes = pElem.getElementsByTagName("w:pStyle")
                val styleVal = (pStyleNodes.item(0) as? Element)?.getAttribute("w:val").orEmpty()
                val textRuns = pElem.getElementsByTagName("w:t")
                val paraText = buildString {
                    for (t in 0 until textRuns.length) {
                        append(textRuns.item(t).textContent.orEmpty())
                    }
                }.trim()
                if (paraText.isBlank()) continue

                if (styleVal.contains("Heading", ignoreCase = true) || styleVal.equals("Title", ignoreCase = true)) {
                    if (currentBody.isNotBlank()) {
                        sections.add(ExtractedStructuredSection(currentHeading, currentBody.toString().trim()))
                        currentBody.clear()
                    }
                    currentHeading = paraText
                    if (extractedTitle == null && styleVal.equals("Title", ignoreCase = true)) {
                        extractedTitle = paraText
                    }
                } else {
                    currentBody.appendLine(paraText)
                }
            }
            if (currentBody.isNotBlank()) {
                sections.add(ExtractedStructuredSection(currentHeading, currentBody.toString().trim()))
            }
        } catch (e: Exception) {
            return failure(fileName, DatasetFormat.DOCX, bytes, "CORRUPTED_DOCX", "Failed parsing DOCX XML: ${e.message ?: "XML error"}")
        }

        val combined = sections.joinToString("\n\n") { "${it.heading}\n${it.body}" }.take(MAX_EXTRACTED_CHARS)
        if (combined.isBlank()) {
            return failure(fileName, DatasetFormat.DOCX, bytes, "EMPTY_DOCUMENT", "DOCX contains no readable paragraph text.")
        }

        return DocumentExtractionResult(
            success = true,
            detectedFormat = DatasetFormat.DOCX,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = hash,
            rawExtractedText = combined,
            sections = sections,
            recordCount = sections.size.coerceAtLeast(1),
            extractedTitle = extractedTitle,
            extractedAuthor = extractedAuthor,
            extractedDate = extractedDate,
            encodingUsed = "OOXML-UTF8"
        )
    }

    private fun extractPdf(bytes: ByteArray, fileName: String): DocumentExtractionResult {
        val hash = computeSha256Hex(bytes)
        val asciiHeader = bytes.copyOfRange(0, minOf(bytes.size, 16)).toString(Charsets.ISO_8859_1)
        if (!asciiHeader.startsWith("%PDF-")) {
            return failure(fileName, DatasetFormat.PDF, bytes, "CORRUPTED_PDF", "Invalid PDF header: missing %PDF- signature.")
        }

        val rawLatin = bytes.toString(Charsets.ISO_8859_1)
        if (rawLatin.contains("/Encrypt ") && rawLatin.contains("/Filter")) {
            return failure(
                fileName = fileName,
                format = DatasetFormat.PDF,
                bytes = bytes,
                code = "PDF_ENCRYPTED",
                message = "PDF is encrypted/password-protected and cannot be extracted without decryption."
            )
        }

        val extractedTitle = extractPdfInfoValue(rawLatin, "Title")
        val extractedAuthor = extractPdfInfoValue(rawLatin, "Author")
        val extractedDate = extractPdfInfoValue(rawLatin, "CreationDate")

        val streamTexts = mutableListOf<String>()
        val streamRegex = Regex("""(<<[^>]*>>)?\s*stream\r?\n(.*?)\r?\n?endstream""", setOf(RegexOption.DOT_MATCHES_ALL))
        val rawLatinBytesStart = rawLatin
        var match = streamRegex.find(rawLatinBytesStart)
        var streamCount = 0
        while (match != null && streamCount < 400) {
            streamCount++
            val dict = match.groupValues[1]
            val streamRangeStart = match.groups[2]?.range?.first ?: -1
            val streamRangeEnd = match.groups[2]?.range?.last ?: -1
            if (streamRangeStart in bytes.indices && streamRangeEnd in streamRangeStart until bytes.size) {
                val streamBytes = bytes.copyOfRange(streamRangeStart, streamRangeEnd + 1)
                val decodedStream = if (dict.contains("/FlateDecode", ignoreCase = true) || isZlibHeader(streamBytes)) {
                    inflatePdfStream(streamBytes)
                } else {
                    streamBytes.toString(Charsets.ISO_8859_1)
                }
                if (!decodedStream.isNullOrBlank()) {
                    val textFromOps = extractTextFromPdfContentOperators(decodedStream)
                    if (textFromOps.isNotBlank()) {
                        streamTexts.add(textFromOps)
                    }
                }
            }
            match = match.next()
        }

        // Also scan uncompressed inline BT..ET blocks in case PDF lacked standard stream dictionaries
        if (streamTexts.isEmpty() && rawLatin.contains("BT") && rawLatin.contains("ET")) {
            val inlineText = extractTextFromPdfContentOperators(rawLatin)
            if (inlineText.isNotBlank()) {
                streamTexts.add(inlineText)
            }
        }

        val combined = streamTexts.joinToString("\n\n")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
            .take(MAX_EXTRACTED_CHARS)

        val readableWords = combined.split(Regex("""\s+""")).count { it.any(Char::isLetterOrDigit) }
        if (combined.isBlank() || readableWords < 2) {
            return failure(
                fileName = fileName,
                format = DatasetFormat.PDF,
                bytes = bytes,
                code = "PDF_NO_EXTRACTABLE_TEXT",
                message = "PDF contains no extractable embedded text stream (likely scanned image-only PDF requiring OCR or custom ToUnicode font mapping)."
            )
        }

        val sections = combined.split(Regex("""\n\n+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapIndexed { idx, block ->
                ExtractedStructuredSection(
                    heading = if (idx == 0 && !extractedTitle.isNullOrBlank()) extractedTitle else "${fileName.substringBeforeLast('.')} Page/Section ${idx + 1}",
                    body = block
                )
            }

        return DocumentExtractionResult(
            success = true,
            detectedFormat = DatasetFormat.PDF,
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            contentHashSha256 = hash,
            rawExtractedText = combined,
            sections = sections,
            recordCount = sections.size.coerceAtLeast(1),
            extractedTitle = extractedTitle,
            extractedAuthor = extractedAuthor,
            extractedDate = extractedDate,
            encodingUsed = "PDF-Stream"
        )
    }

    private fun isZlibHeader(data: ByteArray): Boolean {
        return data.size >= 2 && data[0] == 0x78.toByte() &&
            (data[1] == 0x9C.toByte() || data[1] == 0x01.toByte() || data[1] == 0xDA.toByte())
    }

    private fun inflatePdfStream(compressed: ByteArray): String? {
        return try {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var guard = 0
            while (!inflater.finished() && guard < 2000) {
                guard++
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                    if (out.size() > 8 * 1024 * 1024) break
                }
            }
            inflater.end()
            out.toByteArray().toString(Charsets.ISO_8859_1)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractTextFromPdfContentOperators(streamContent: String): String {
        val out = StringBuilder()
        val btEtRegex = Regex("""\bBT\b(.*?)\bET\b""", setOf(RegexOption.DOT_MATCHES_ALL))
        val blocks = btEtRegex.findAll(streamContent).map { it.groupValues[1] }.toList()
        val targets = if (blocks.isNotEmpty()) blocks else listOf(streamContent)

        for (block in targets) {
            val lineOut = StringBuilder()
            var i = 0
            while (i < block.length) {
                val ch = block[i]
                when (ch) {
                    '(' -> {
                        val (parsed, nextIdx) = parsePdfLiteralString(block, i)
                        if (parsed.isNotBlank()) {
                            if (lineOut.isNotEmpty() && !lineOut.endsWith(' ') && !parsed.startsWith(' ')) {
                                lineOut.append(' ')
                            }
                            lineOut.append(parsed)
                        }
                        i = nextIdx
                    }
                    '<' -> {
                        if (i + 1 < block.length && block[i + 1] != '<') {
                            val endHex = block.indexOf('>', i + 1)
                            if (endHex > i + 1) {
                                val hexDecoded = decodePdfHexString(block.substring(i + 1, endHex))
                                if (hexDecoded.isNotBlank()) lineOut.append(hexDecoded)
                                i = endHex + 1
                                continue
                            }
                        }
                        i++
                    }
                    else -> {
                        if ((ch == 'T' && i + 1 < block.length && (block[i + 1] == 'd' || block[i + 1] == 'D' || block[i + 1] == '*'))) {
                            if (lineOut.isNotEmpty() && !lineOut.endsWith('\n')) lineOut.append('\n')
                        }
                        i++
                    }
                }
            }
            val cleanedBlock = lineOut.toString().trim()
            if (cleanedBlock.isNotBlank()) {
                out.appendLine(cleanedBlock)
            }
        }
        return out.toString().trim()
    }

    private fun parsePdfLiteralString(s: String, startIndex: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startIndex + 1
        var depth = 1
        while (i < s.length && depth > 0) {
            val c = s[i]
            when (c) {
                '\\' -> {
                    if (i + 1 < s.length) {
                        when (val next = s[i + 1]) {
                            'n' -> { sb.append('\n'); i += 2 }
                            'r' -> { sb.append('\r'); i += 2 }
                            't' -> { sb.append('\t'); i += 2 }
                            '(', ')', '\\' -> { sb.append(next); i += 2 }
                            in '0'..'7' -> {
                                val octEnd = minOf(s.length, i + 4)
                                val oct = s.substring(i + 1, octEnd).takeWhile { it in '0'..'7' }
                                sb.append(oct.toInt(8).toChar())
                                i += 1 + oct.length
                            }
                            else -> { sb.append(next); i += 2 }
                        }
                    } else {
                        i++
                    }
                }
                '(' -> { depth++; sb.append('('); i++ }
                ')' -> { depth--; if (depth > 0) sb.append(')'); i++ }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString() to i
    }

    private fun decodePdfHexString(hex: String): String {
        val clean = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (clean.length < 2) return ""
        val even = if (clean.length % 2 == 1) "${clean}0" else clean
        val bytes = ByteArray(even.length / 2) { idx ->
            even.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
        } else {
            bytes.toString(Charsets.ISO_8859_1).filter { !it.isISOControl() || it == '\n' }
        }
    }

    private fun extractPdfInfoValue(rawLatin: String, key: String): String? {
        val m = Regex("""/$key\s*\(([^)]{1,200})\)""").find(rawLatin) ?: return null
        val cleaned = m.groupValues[1]
            .replace("\\(", "(")
            .replace("\\)", ")")
            .trim()
            .takeIf { it.isNotBlank() } ?: return null
        if (key.contains("Date", ignoreCase = true)) {
            val dateMatch = Regex("""^(?:D:)?(\d{4})(\d{2})?(\d{2})?""").find(cleaned)
            if (dateMatch != null) {
                val year = dateMatch.groupValues[1]
                val month = dateMatch.groupValues[2]
                val day = dateMatch.groupValues[3]
                return when {
                    month.isNotBlank() && day.isNotBlank() -> "$year-$month-$day"
                    month.isNotBlank() -> "$year-$month"
                    else -> year
                }
            }
        }
        return cleaned
    }

    private fun newSecureXmlDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        isXIncludeAware = false
        isExpandEntityReferences = false
    }.newDocumentBuilder()

    private fun failure(
        fileName: String,
        format: DatasetFormat?,
        bytes: ByteArray,
        code: String,
        message: String
    ): DocumentExtractionResult = DocumentExtractionResult(
        success = false,
        detectedFormat = format,
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
        contentHashSha256 = if (bytes.isEmpty()) "" else computeSha256Hex(bytes),
        errorCode = code,
        errorMessage = message
    )
}
