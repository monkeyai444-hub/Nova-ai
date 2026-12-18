package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeBlockBackgroundDark
import com.example.ui.theme.CodeBlockBackgroundLight
import com.example.ui.theme.CodeBlockHeaderDark
import com.example.ui.theme.CodeBlockHeaderLight
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class BulletItem(val text: String, val indent: Int = 0) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

@Composable
fun MarkdownMessageContent(
    markdown: String,
    isStreaming: Boolean,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    val cursorAlpha = if (isStreaming) {
        val transition = rememberInfiniteTransition(label = "streaming_cursor")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(500),
                repeatMode = RepeatMode.Reverse
            ),
            label = "cursor_alpha"
        )
        alpha
    } else 0f

    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEachIndexed { index, block ->
                val isLast = index == blocks.lastIndex
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            3 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        }
                        RichInlineText(
                            text = block.text,
                            style = style.copy(color = MaterialTheme.colorScheme.onBackground),
                            isDarkTheme = isDarkTheme,
                            showCursor = isLast && isStreaming,
                            cursorAlpha = cursorAlpha,
                            modifier = Modifier.padding(top = if (index > 0) 6.dp else 0.dp)
                        )
                    }
                    is MarkdownBlock.Paragraph -> {
                        RichInlineText(
                            text = block.text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            isDarkTheme = isDarkTheme,
                            showCursor = isLast && isStreaming,
                            cursorAlpha = cursorAlpha
                        )
                    }
                    is MarkdownBlock.BulletItem -> {
                        Row(
                            modifier = Modifier.padding(start = (block.indent * 12 + 4).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                            RichInlineText(
                                text = block.text,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onBackground
                                ),
                                isDarkTheme = isDarkTheme,
                                showCursor = isLast && isStreaming,
                                cursorAlpha = cursorAlpha,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MarkdownBlock.NumberedItem -> {
                        Row(
                            modifier = Modifier.padding(start = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${block.number}.",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            RichInlineText(
                                text = block.text,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onBackground
                                ),
                                isDarkTheme = isDarkTheme,
                                showCursor = isLast && isStreaming,
                                cursorAlpha = cursorAlpha,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MarkdownBlock.BlockQuote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .padding(vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            RichInlineText(
                                text = block.text,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontStyle = FontStyle.Italic
                                ),
                                isDarkTheme = isDarkTheme,
                                showCursor = isLast && isStreaming,
                                cursorAlpha = cursorAlpha,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MarkdownBlock.CodeBlock -> {
                        CodeBlockCard(
                            language = block.language,
                            code = block.code,
                            isDarkTheme = isDarkTheme
                        )
                    }
                    is MarkdownBlock.TableBlock -> {
                        MarkdownTable(
                            headers = block.headers,
                            rows = block.rows,
                            isDarkTheme = isDarkTheme
                        )
                    }
                    is MarkdownBlock.Divider -> {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
            }
            if (blocks.isEmpty() && isStreaming) {
                Text(
                    text = "▌",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = cursorAlpha)
                )
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    isDarkTheme: Boolean
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val containerColor = if (isDarkTheme) CodeBlockBackgroundDark else CodeBlockBackgroundLight
    val headerColor = if (isDarkTheme) CodeBlockHeaderDark else CodeBlockHeaderLight
    val highlighted = remember(code, isDarkTheme) { highlightCode(code, isDarkTheme) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .background(containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerColor)
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = language.ifBlank { "code" }.lowercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
                shape = RoundedCornerShape(8.dp),
                color = Color.Transparent,
                modifier = Modifier.height(48.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                        contentDescription = if (copied) "Copied code" else "Copy code",
                        tint = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(14.dp)
        ) {
            Text(
                text = highlighted,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    }
}

@Composable
private fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    isDarkTheme: Boolean
) {
    val headerBg = if (isDarkTheme) CodeBlockHeaderDark else CodeBlockHeaderLight
    val cellBg = if (isDarkTheme) CodeBlockBackgroundDark else CodeBlockBackgroundLight
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .background(cellBg)
    ) {
        if (headers.isNotEmpty()) {
            Row(modifier = Modifier.background(headerBg)) {
                headers.forEach { cell ->
                    Box(
                        modifier = Modifier
                            .widthIn(min = 100.dp, max = 220.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        RichInlineText(
                            text = cell,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            isDarkTheme = isDarkTheme,
                            showCursor = false,
                            cursorAlpha = 0f
                        )
                    }
                }
            }
            HorizontalDivider(color = borderColor)
        }
        rows.forEachIndexed { rowIdx, row ->
            Row {
                val colCount = maxOf(headers.size, row.size)
                for (c in 0 until colCount) {
                    val value = row.getOrElse(c) { "" }
                    Box(
                        modifier = Modifier
                            .widthIn(min = 100.dp, max = 220.dp)
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        RichInlineText(
                            text = value,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            isDarkTheme = isDarkTheme,
                            showCursor = false,
                            cursorAlpha = 0f
                        )
                    }
                }
            }
            if (rowIdx < rows.lastIndex) {
                HorizontalDivider(color = borderColor.copy(alpha = 0.6f))
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun RichInlineText(
    text: String,
    style: TextStyle,
    isDarkTheme: Boolean,
    showCursor: Boolean,
    cursorAlpha: Float,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val codeBg = if (isDarkTheme) Color(0xFF232732) else Color(0xFFE7ECF4)
    val codeFg = if (isDarkTheme) Color(0xFF93C5FD) else Color(0xFF1E40AF)

    val annotated = remember(text, showCursor, cursorAlpha, isDarkTheme) {
        buildAnnotatedString {
            appendInlineMarkdown(
                input = text,
                codeBg = codeBg,
                codeFg = codeFg,
                linkColor = primaryColor
            )
            if (showCursor) {
                withStyle(SpanStyle(color = primaryColor.copy(alpha = cursorAlpha), fontWeight = FontWeight.Bold)) {
                    append(" ▌")
                }
            }
        }
    }

    val hasLinks = remember(annotated) { annotated.getStringAnnotations("URL", 0, annotated.length).isNotEmpty() }
    if (hasLinks) {
        ClickableText(
            text = annotated,
            style = style,
            modifier = modifier,
            onClick = { offset ->
                annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { ann ->
                    runCatching { uriHandler.openUri(ann.item) }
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

private fun AnnotatedString.Builder.appendInlineMarkdown(
    input: String,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color
) {
    var i = 0
    while (i < input.length) {
        // Inline code: `code`
        if (input[i] == '`') {
            val end = input.indexOf('`', i + 1)
            if (end > i + 1) {
                withStyle(
                    SpanStyle(
                        fontFamily = JetBrainsMonoFamily,
                        background = codeBg,
                        color = codeFg,
                        fontSize = 13.5.sp
                    )
                ) {
                    append(" ${input.substring(i + 1, end)} ")
                }
                i = end + 1
                continue
            }
        }
        // Markdown link: [label](url)
        if (input[i] == '[') {
            val closeBracket = input.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                val closeParen = input.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = input.substring(i + 1, closeBracket)
                    val url = input.substring(closeBracket + 2, closeParen)
                    pushStringAnnotation(tag = "URL", annotation = url)
                    withStyle(
                        SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                            fontWeight = FontWeight.Medium
                        )
                    ) {
                        append(label)
                    }
                    pop()
                    i = closeParen + 1
                    continue
                }
            }
        }
        // Bold+Italic ***text***
        if (input.startsWith("***", i)) {
            val end = input.indexOf("***", i + 3)
            if (end > i + 3) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                    append(input.substring(i + 3, end))
                }
                i = end + 3
                continue
            }
        }
        // Bold **text**
        if (input.startsWith("**", i)) {
            val end = input.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    appendInlineMarkdown(input.substring(i + 2, end), codeBg, codeFg, linkColor)
                }
                i = end + 2
                continue
            }
        }
        // Strikethrough ~~text~~
        if (input.startsWith("~~", i)) {
            val end = input.indexOf("~~", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(input.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        // Italic *text*
        if (input[i] == '*' && (i + 1 < input.length && input[i + 1] != ' ')) {
            val end = input.indexOf('*', i + 1)
            if (end > i + 1) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(input.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
        }
        append(input[i])
        i++
    }
}

private fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()
    val lines = markdown.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraphBuffer = StringBuilder()
    var i = 0

    fun flushParagraph() {
        val content = paragraphBuffer.toString().trim()
        if (content.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(content))
        }
        paragraphBuffer.clear()
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // Fenced code block ```lang
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            i++ // skip closing ``` if present
            continue
        }

        // Table detection
        if (trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            flushParagraph()
            val headers = parseTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows.add(parseTableRow(lines[i].trim()))
                i++
            }
            blocks.add(MarkdownBlock.TableBlock(headers, rows))
            continue
        }

        // Horizontal rule
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            flushParagraph()
            blocks.add(MarkdownBlock.Divider)
            i++
            continue
        }

        // Headings
        val headingMatch = Regex("^(#{1,4})\\s+(.+)$").find(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            val level = headingMatch.groupValues[1].length
            val title = headingMatch.groupValues[2]
            blocks.add(MarkdownBlock.Heading(level, title))
            i++
            continue
        }

        // Blockquote
        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteText = trimmed.removePrefix(">").trim()
            blocks.add(MarkdownBlock.BlockQuote(quoteText))
            i++
            continue
        }

        // Bullet list
        val bulletMatch = Regex("^(\\s*)[-*+]\\s+(.+)$").find(line)
        if (bulletMatch != null) {
            flushParagraph()
            val indent = bulletMatch.groupValues[1].length / 2
            blocks.add(MarkdownBlock.BulletItem(bulletMatch.groupValues[2], indent))
            i++
            continue
        }

        // Numbered list
        val numMatch = Regex("^\\s*(\\d+)\\.\\s+(.+)$").find(line)
        if (numMatch != null) {
            flushParagraph()
            blocks.add(MarkdownBlock.NumberedItem(numMatch.groupValues[1], numMatch.groupValues[2]))
            i++
            continue
        }

        // Blank line
        if (trimmed.isEmpty()) {
            flushParagraph()
            i++
            continue
        }

        // Normal paragraph line
        if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append("\n")
        paragraphBuffer.append(line)
        i++
    }
    flushParagraph()
    return blocks
}

private fun isTableSeparator(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.startsWith("|")) return false
    val parts = trimmed.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    return parts.isNotEmpty() && parts.all { Regex("^:?-{2,}:?$").matches(it) }
}

private fun parseTableRow(line: String): List<String> =
    line.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { it.trim() }

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data",
    "return", "if", "else", "when", "for", "while", "try", "catch", "finally",
    "import", "package", "private", "public", "internal", "override", "suspend",
    "async", "await", "const", "let", "function", "export", "default", "from",
    "def", "lambda", "with", "as", "in", "is", "not", "and", "or", "true", "false",
    "null", "None", "True", "False", "SELECT", "FROM", "WHERE", "INSERT", "UPDATE",
    "DELETE", "CREATE", "TABLE", "JOIN", "ORDER", "BY", "GROUP", "LIMIT", "type"
)

private fun highlightCode(code: String, isDarkTheme: Boolean): AnnotatedString {
    val keywordColor = if (isDarkTheme) Color(0xFFC084FC) else Color(0xFF7C3AED)
    val stringColor = if (isDarkTheme) Color(0xFF86EFAC) else Color(0xFF15803D)
    val commentColor = if (isDarkTheme) Color(0xFF6B7280) else Color(0xFF64748B)
    val numberColor = if (isDarkTheme) Color(0xFFFCA5A5) else Color(0xFFB91C1C)

    return buildAnnotatedString {
        var i = 0
        while (i < code.length) {
            // Line comment // or #
            if (code.startsWith("//", i) || (code[i] == '#' && (i == 0 || code[i - 1] == '\n'))) {
                val end = code.indexOf('\n', i).let { if (it == -1) code.length else it }
                withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                    append(code.substring(i, end))
                }
                i = end
                continue
            }
            // String literals "..." or '...'
            if (code[i] == '"' || code[i] == '\'') {
                val quote = code[i]
                var end = i + 1
                while (end < code.length) {
                    if (code[end] == '\\') {
                        end += 2
                        continue
                    }
                    if (code[end] == quote) {
                        end++
                        break
                    }
                    if (code[end] == '\n') break
                    end++
                }
                withStyle(SpanStyle(color = stringColor)) {
                    append(code.substring(i, end.coerceAtMost(code.length)))
                }
                i = end.coerceAtMost(code.length)
                continue
            }
            // Numbers
            if (code[i].isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit())) {
                var end = i + 1
                while (end < code.length && (code[end].isDigit() || code[end] == '.' || code[end] == '_')) {
                    end++
                }
                withStyle(SpanStyle(color = numberColor)) {
                    append(code.substring(i, end))
                }
                i = end
                continue
            }
            // Identifiers / Keywords
            if (code[i].isLetter() || code[i] == '_') {
                var end = i + 1
                while (end < code.length && (code[end].isLetterOrDigit() || code[end] == '_')) {
                    end++
                }
                val word = code.substring(i, end)
                if (word in CODE_KEYWORDS) {
                    withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Medium)) {
                        append(word)
                    }
                } else {
                    append(word)
                }
                i = end
                continue
            }
            append(code[i])
            i++
        }
    }
}
