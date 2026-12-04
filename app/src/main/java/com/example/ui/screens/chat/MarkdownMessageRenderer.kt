package com.example.ui.screens.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.research.SourceEvaluationEngine
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String, val isIncomplete: Boolean = false) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.*)$")
private val BULLET_REGEX = Regex("^(\\s*)[*+-]\\s+(.*)$")
private val NUMBERED_REGEX = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
private val FENCE_START_REGEX = Regex("^```\\s*([A-Za-z0-9_+.-]*)\\s*$")
private val DIVIDER_REGEX = Regex("^([-*_])\\1{2,}\\s*$")

/**
 * Resilient line-based Markdown block parser safe for partial/streaming tokens and malformed syntax.
 */
fun parseMarkdownBlocks(rawText: String): List<MarkdownBlock> {
    if (rawText.isEmpty()) return emptyList()
    val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split('\n')
    val blocks = mutableListOf<MarkdownBlock>()

    var index = 0
    val paragraphBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            val joined = paragraphBuffer.joinToString("\n").trim()
            if (joined.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(joined))
            }
            paragraphBuffer.clear()
        }
    }

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()

        // 1. Fenced code block (```lang ... ```), safe when closing fence hasn't streamed yet
        val fenceMatch = FENCE_START_REGEX.matchEntire(trimmed)
        if (fenceMatch != null) {
            flushParagraph()
            val language = fenceMatch.groupValues[1].trim()
            index++
            val codeLines = mutableListOf<String>()
            var closed = false
            while (index < lines.size) {
                val candidate = lines[index]
                if (candidate.trim().startsWith("```")) {
                    closed = true
                    index++
                    break
                }
                codeLines.add(candidate)
                index++
            }
            blocks.add(
                MarkdownBlock.CodeBlock(
                    language = language,
                    code = codeLines.joinToString("\n"),
                    isIncomplete = !closed
                )
            )
            continue
        }

        // 2. Blank line
        if (trimmed.isEmpty()) {
            flushParagraph()
            index++
            continue
        }

        // 3. Divider
        if (DIVIDER_REGEX.matches(trimmed)) {
            flushParagraph()
            blocks.add(MarkdownBlock.Divider)
            index++
            continue
        }

        // 4. Headings
        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            val level = headingMatch.groupValues[1].length.coerceIn(1, 6)
            val headingText = headingMatch.groupValues[2].trim()
            if (headingText.isNotEmpty()) {
                blocks.add(MarkdownBlock.Heading(level = level, text = headingText))
            }
            index++
            continue
        }

        // 5. Markdown pipe table (header row + |---| separator row)
        if (trimmed.startsWith("|") && index + 1 < lines.size && isTableSeparatorRow(lines[index + 1])) {
            flushParagraph()
            val headers = splitTableCells(trimmed)
            index += 2
            val tableRows = mutableListOf<List<String>>()
            while (index < lines.size) {
                val rowTrimmed = lines[index].trim()
                if (!rowTrimmed.startsWith("|")) break
                tableRows.add(splitTableCells(rowTrimmed))
                index++
            }
            if (headers.isNotEmpty()) {
                blocks.add(MarkdownBlock.Table(headers = headers, rows = tableRows))
            }
            continue
        }

        // 6. Blockquote
        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteLines = mutableListOf<String>()
            while (index < lines.size && lines[index].trim().startsWith(">")) {
                quoteLines.add(lines[index].trim().removePrefix(">").trimStart())
                index++
            }
            val quoteText = quoteLines.joinToString("\n").trim()
            if (quoteText.isNotEmpty()) {
                blocks.add(MarkdownBlock.BlockQuote(quoteText))
            }
            continue
        }

        // 7. Bullet list item
        val bulletMatch = BULLET_REGEX.matchEntire(line)
        if (bulletMatch != null) {
            flushParagraph()
            val indent = (bulletMatch.groupValues[1].length / 2).coerceIn(0, 3)
            val content = bulletMatch.groupValues[2].trim()
            if (content.isNotEmpty()) {
                blocks.add(MarkdownBlock.BulletItem(text = content, indentLevel = indent))
            }
            index++
            continue
        }

        // 8. Numbered list item
        val numberedMatch = NUMBERED_REGEX.matchEntire(line)
        if (numberedMatch != null) {
            flushParagraph()
            val indent = (numberedMatch.groupValues[1].length / 2).coerceIn(0, 3)
            val number = numberedMatch.groupValues[2]
            val content = numberedMatch.groupValues[3].trim()
            if (content.isNotEmpty()) {
                blocks.add(MarkdownBlock.NumberedItem(number = number, text = content, indentLevel = indent))
            }
            index++
            continue
        }

        paragraphBuffer.add(line)
        index++
    }

    flushParagraph()
    return blocks
}

private fun isTableSeparatorRow(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.contains('|')) return false
    val cleaned = trimmed.trim('|')
    if (cleaned.isBlank()) return false
    return cleaned.split('|').all { cell ->
        val c = cell.trim()
        c.isNotEmpty() && c.all { it == '-' || it == ':' }
    }
}

private fun splitTableCells(row: String): List<String> =
    row.trim().trim('|').split('|').map { it.trim() }

private const val LINK_TAG = "URL"

fun parseInlineMarkdownAnnotatedString(
    raw: String,
    linkColor: Color,
    inlineCodeBackground: Color,
    inlineCodeForeground: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = raw.length

    while (i < len) {
        // Inline code: `code`
        if (raw[i] == '`') {
            val end = raw.indexOf('`', i + 1)
            if (end > i + 1) {
                val codeSlice = raw.substring(i + 1, end)
                val startIdx = length
                append(codeSlice)
                addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = inlineCodeBackground,
                        color = inlineCodeForeground,
                        fontWeight = FontWeight.Medium
                    ),
                    startIdx,
                    length
                )
                i = end + 1
                continue
            } else if (end == -1 && i + 1 < len) {
                // Streaming unclosed inline code: render trailing snippet safely as code
                val startIdx = length
                append(raw.substring(i + 1))
                addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = inlineCodeBackground,
                        color = inlineCodeForeground
                    ),
                    startIdx,
                    length
                )
                break
            }
        }

        // Markdown link: [label](url)
        if (raw[i] == '[') {
            val labelEnd = raw.indexOf("](", i + 1)
            if (labelEnd > i + 1) {
                val urlEnd = raw.indexOf(')', labelEnd + 2)
                if (urlEnd > labelEnd + 2) {
                    val label = raw.substring(i + 1, labelEnd)
                    val url = raw.substring(labelEnd + 2, urlEnd).trim()
                    val startIdx = length
                    append(label)
                    if (SourceEvaluationEngine.isSafeOpenableUrl(url)) {
                        addStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            ),
                            startIdx,
                            length
                        )
                        addStringAnnotation(LINK_TAG, url, startIdx, length)
                    }
                    i = urlEnd + 1
                    continue
                }
            }
        }

        // Bold+Italic ***text***
        if (raw.startsWith("***", i)) {
            val end = raw.indexOf("***", i + 3)
            if (end > i + 3) {
                val startIdx = length
                append(
                    parseInlineMarkdownAnnotatedString(
                        raw.substring(i + 3, end),
                        linkColor,
                        inlineCodeBackground,
                        inlineCodeForeground
                    )
                )
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic), startIdx, length)
                i = end + 3
                continue
            }
        }

        // Bold **text** or __text__
        if (raw.startsWith("**", i) || raw.startsWith("__", i)) {
            val delimiter = raw.substring(i, i + 2)
            val end = raw.indexOf(delimiter, i + 2)
            if (end > i + 2) {
                val startIdx = length
                append(
                    parseInlineMarkdownAnnotatedString(
                        raw.substring(i + 2, end),
                        linkColor,
                        inlineCodeBackground,
                        inlineCodeForeground
                    )
                )
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), startIdx, length)
                i = end + 2
                continue
            }
        }

        // Strikethrough ~~text~~
        if (raw.startsWith("~~", i)) {
            val end = raw.indexOf("~~", i + 2)
            if (end > i + 2) {
                val startIdx = length
                append(raw.substring(i + 2, end))
                addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), startIdx, length)
                i = end + 2
                continue
            }
        }

        // Italic *text* or _text_ (avoid underscoring snake_case identifiers mid-word)
        val ch = raw[i]
        if (ch == '*' || (ch == '_' && (i == 0 || raw[i - 1].isWhitespace()))) {
            val end = raw.indexOf(ch, i + 1)
            if (end > i + 1 && !raw[i + 1].isWhitespace() && !raw[end - 1].isWhitespace()) {
                val inner = raw.substring(i + 1, end)
                if (!inner.contains('\n')) {
                    val startIdx = length
                    append(
                        parseInlineMarkdownAnnotatedString(
                            inner,
                            linkColor,
                            inlineCodeBackground,
                            inlineCodeForeground
                        )
                    )
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), startIdx, length)
                    i = end + 1
                    continue
                }
            }
        }

        // Bare safe http(s) URL
        if (raw.startsWith("https://", i) || raw.startsWith("http://", i)) {
            var urlEnd = i
            while (urlEnd < len && !raw[urlEnd].isWhitespace()) {
                urlEnd++
            }
            var candidate = raw.substring(i, urlEnd)
            while (candidate.isNotEmpty() && candidate.last() in charArrayOf('.', ',', ';', ')', ']', '!', '?')) {
                candidate = candidate.dropLast(1)
                urlEnd--
            }
            if (SourceEvaluationEngine.isSafeOpenableUrl(candidate)) {
                val startIdx = length
                append(candidate)
                addStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline
                    ),
                    startIdx,
                    length
                )
                addStringAnnotation(LINK_TAG, candidate, startIdx, length)
                i = urlEnd
                continue
            }
        }

        append(raw[i])
        i++
    }
}

@Composable
fun MarkdownMessageRenderer(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    baseTextStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    selectable: Boolean = true
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    val content: @Composable () -> Unit = {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            blocks.forEachIndexed { idx, block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val headingStyle = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            3 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        }
                        MarkdownInlineText(
                            raw = block.text,
                            style = headingStyle.copy(color = textColor),
                            modifier = Modifier.padding(top = if (idx > 0) 4.dp else 0.dp)
                        )
                    }

                    is MarkdownBlock.Paragraph -> {
                        MarkdownInlineText(
                            raw = block.text,
                            style = baseTextStyle.copy(color = textColor)
                        )
                    }

                    is MarkdownBlock.BulletItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 12 + 4).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                style = baseTextStyle,
                                color = YuzinTheme.colors.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            MarkdownInlineText(
                                raw = block.text,
                                style = baseTextStyle.copy(color = textColor),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.NumberedItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 12 + 4).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${block.number}.",
                                style = baseTextStyle,
                                color = YuzinTheme.colors.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            MarkdownInlineText(
                                raw = block.text,
                                style = baseTextStyle.copy(color = textColor),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.BlockQuote -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = YuzinComponentShapes.Chip,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .background(YuzinTheme.colors.primary)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                MarkdownInlineText(
                                    raw = block.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = YuzinTheme.colors.textSecondary,
                                        fontStyle = FontStyle.Italic
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    is MarkdownBlock.CodeBlock -> {
                        MarkdownCodeBlockCard(
                            language = block.language,
                            code = block.code,
                            isIncomplete = block.isIncomplete,
                            blockIndex = idx
                        )
                    }

                    is MarkdownBlock.Table -> {
                        MarkdownTableCard(
                            headers = block.headers,
                            rows = block.rows
                        )
                    }

                    MarkdownBlock.Divider -> {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    if (selectable) {
        SelectionContainer { content() }
    } else {
        content()
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MarkdownInlineText(
    raw: String,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val codeFg = MaterialTheme.colorScheme.onSurface
    val annotated = remember(raw, linkColor, codeBg, codeFg) {
        parseInlineMarkdownAnnotatedString(
            raw = raw,
            linkColor = linkColor,
            inlineCodeBackground = codeBg,
            inlineCodeForeground = codeFg
        )
    }
    val hasLinks = remember(annotated) {
        annotated.getStringAnnotations(LINK_TAG, 0, annotated.length).isNotEmpty()
    }

    if (hasLinks) {
        ClickableText(
            text = annotated,
            style = style,
            modifier = modifier,
            onClick = { offset ->
                val url = annotated.getStringAnnotations(LINK_TAG, offset, offset)
                    .firstOrNull()?.item
                if (!url.isNullOrBlank() && SourceEvaluationEngine.isSafeOpenableUrl(url)) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Throwable) {
                    }
                }
            }
        )
    } else {
        Text(
            text = annotated,
            style = style,
            modifier = modifier
        )
    }
}

@Composable
private fun MarkdownCodeBlockCard(
    language: String,
    code: String,
    isIncomplete: Boolean,
    blockIndex: Int
) {
    val context = LocalContext.current
    val semantic = YuzinTheme.colors
    var copied by remember(code) { mutableStateOf(false) }

    val cardColor = if (semantic.isDark) semantic.surfaceContainerLowest else semantic.surfaceContainerLow
    val headerColor = if (semantic.isDark) semantic.surfaceContainer else semantic.surfaceVariant

    Surface(
        color = cardColor,
        shape = YuzinComponentShapes.CodeBlock,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("markdown_code_block_$blockIndex")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerColor)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        language.isNotBlank() -> language.lowercase()
                        isIncomplete -> "code…"
                        else -> "code"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Code Snippet", code))
                        copied = true
                        Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("copy_code_block_btn_$blockIndex")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = if (copied) "Code copied" else "Copy code block",
                        tint = if (copied) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = code,
                    style = YuzinTheme.typography.codeBlock.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableCard(
    headers: List<String>,
    rows: List<List<String>>
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = YuzinComponentShapes.CodeBlock,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("markdown_table")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                headers.forEach { header ->
                    Text(
                        text = header,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(116.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    headers.indices.forEach { colIdx ->
                        Text(
                            text = row.getOrNull(colIdx).orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(116.dp)
                        )
                    }
                }
            }
        }
    }
}
