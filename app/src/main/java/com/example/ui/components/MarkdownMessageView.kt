package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalObsidianPalette

sealed interface MarkdownBlock {
    data class TextSection(val lines: List<MarkdownLine>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
}

sealed interface MarkdownLine {
    data class Heading(val level: Int, val text: String) : MarkdownLine
    data class Bullet(val text: String) : MarkdownLine
    data class Ordered(val index: String, val text: String) : MarkdownLine
    data class Quote(val text: String) : MarkdownLine
    data class Paragraph(val text: String) : MarkdownLine
    data object Rule : MarkdownLine
}

object MarkdownParser {
    private val FENCE_START = Regex("""^\s*```([A-Za-z0-9_+\-#.]*)\s*$""")
    private val FENCE_END = Regex("""^\s*```\s*$""")
    private val HEADING_REGEX = Regex("""^\s*(#{1,6})\s+(.+)$""")
    private val BULLET_REGEX = Regex("""^\s*[-*•]\s+(.+)$""")
    private val ORDERED_REGEX = Regex("""^\s*(\d+[.)])\s+(.+)$""")
    private val QUOTE_REGEX = Regex("""^\s*>\s?(.*)$""")
    private val RULE_REGEX = Regex("""^\s*([-*_])\1{2,}\s*$""")

    fun parse(input: String): List<MarkdownBlock> {
        if (input.isEmpty()) return emptyList()
        val lines = input.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        val textBuffer = mutableListOf<MarkdownLine>()

        var inCode = false
        var codeLang = ""
        val codeLines = mutableListOf<String>()

        fun flushText() {
            if (textBuffer.isNotEmpty()) {
                blocks += MarkdownBlock.TextSection(textBuffer.toList())
                textBuffer.clear()
            }
        }

        for (line in lines) {
            if (!inCode) {
                val startMatch = FENCE_START.matchEntire(line)
                if (startMatch != null) {
                    flushText()
                    inCode = true
                    codeLang = startMatch.groupValues[1].trim()
                    codeLines.clear()
                    continue
                }
                textBuffer += classifyLine(line)
            } else {
                if (FENCE_END.matchEntire(line) != null) {
                    blocks += MarkdownBlock.CodeBlock(
                        language = codeLang,
                        code = codeLines.joinToString("\n")
                    )
                    inCode = false
                    codeLang = ""
                    codeLines.clear()
                } else {
                    codeLines += line
                }
            }
        }

        if (inCode) {
            blocks += MarkdownBlock.CodeBlock(
                language = codeLang,
                code = codeLines.joinToString("\n")
            )
        }
        flushText()
        return blocks
    }

    private fun classifyLine(line: String): MarkdownLine {
        if (RULE_REGEX.matches(line)) return MarkdownLine.Rule
        HEADING_REGEX.matchEntire(line)?.let { m ->
            return MarkdownLine.Heading(m.groupValues[1].length, m.groupValues[2].trim())
        }
        BULLET_REGEX.matchEntire(line)?.let { m ->
            return MarkdownLine.Bullet(m.groupValues[1])
        }
        ORDERED_REGEX.matchEntire(line)?.let { m ->
            return MarkdownLine.Ordered(m.groupValues[1], m.groupValues[2])
        }
        QUOTE_REGEX.matchEntire(line)?.let { m ->
            return MarkdownLine.Quote(m.groupValues[1])
        }
        return MarkdownLine.Paragraph(line)
    }
}

private val INLINE_TOKEN_REGEX = Regex(
    """(`[^`\n]+`|\[[^\]\n]+\]\(https?://[^\s)]+\)|\*\*[^*\n]+\*\*|__[^_\n]+__|~~[^~\n]+~~|\*[^*\n]+\*|https?://[^\s<>\[\]()]+)""",
    RegexOption.IGNORE_CASE
)

fun buildMarkdownAnnotatedLine(
    raw: String,
    accentColor: Color,
    linkColor: Color,
    inlineCodeBg: Color
): AnnotatedString {
    val clean = BidiTextHelper.stripBidiControls(raw)
    val baseRtl = BidiTextHelper.isRtlParagraph(clean)

    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(clean)) {
            if (match.range.first > cursor) {
                val plainSegment = clean.substring(cursor, match.range.first)
                append(if (baseRtl) BidiTextHelper.formatBidiDisplay(plainSegment) else plainSegment)
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                    val inner = token.substring(1, token.length - 1)
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            background = inlineCodeBg,
                            color = accentColor,
                            fontSize = 13.sp
                        )
                    ) {
                        append("\u2066 $inner \u2069")
                    }
                }
                token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                    val splitIdx = token.indexOf("](")
                    val label = token.substring(1, splitIdx)
                    val url = token.substring(splitIdx + 2, token.length - 1)
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        )
                    ) {
                        append(BidiTextHelper.formatBidiDisplay(label))
                    }
                }
                (token.startsWith("**") && token.endsWith("**") && token.length > 4) ||
                    (token.startsWith("__") && token.endsWith("__") && token.length > 4) -> {
                    val inner = token.substring(2, token.length - 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(if (baseRtl) BidiTextHelper.formatBidiDisplay(inner) else inner)
                    }
                }
                token.startsWith("~~") && token.endsWith("~~") && token.length > 4 -> {
                    val inner = token.substring(2, token.length - 2)
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(if (baseRtl) BidiTextHelper.formatBidiDisplay(inner) else inner)
                    }
                }
                token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                    val inner = token.substring(1, token.length - 1)
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(if (baseRtl) BidiTextHelper.formatBidiDisplay(inner) else inner)
                    }
                }
                token.startsWith("http://", ignoreCase = true) ||
                    token.startsWith("https://", ignoreCase = true) -> {
                    withLink(
                        LinkAnnotation.Url(
                            url = token,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                        )
                    ) {
                        append("\u2066$token\u2069")
                    }
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < clean.length) {
            val tail = clean.substring(cursor)
            append(if (baseRtl) BidiTextHelper.formatBidiDisplay(tail) else tail)
        }
    }
}

@Composable
fun MarkdownMessageView(
    text: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    onMessageToast: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalObsidianPalette.current
    val blocks = remember(text) { MarkdownParser.parse(text) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is MarkdownBlock.CodeBlock -> {
                    CollapsibleCodeBlockCard(
                        block = block,
                        blockKey = "${idx}_${block.code.hashCode()}",
                        onCopied = { onMessageToast("Code copied to clipboard") }
                    )
                }

                is MarkdownBlock.TextSection -> {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.lines.forEach { line ->
                            when (line) {
                                is MarkdownLine.Rule -> {
                                    HorizontalDivider(
                                        color = textColor.copy(alpha = 0.25f),
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                                is MarkdownLine.Heading -> {
                                    val sizeSp = when (line.level) {
                                        1 -> 19.sp
                                        2 -> 17.sp
                                        else -> 15.5.sp
                                    }
                                    val isRtl = BidiTextHelper.isRtlParagraph(line.text)
                                    val annotated = remember(line.text, palette.accent, palette.readTick) {
                                        buildMarkdownAnnotatedLine(
                                            raw = line.text,
                                            accentColor = palette.accent,
                                            linkColor = palette.readTick,
                                            inlineCodeBg = palette.codeBg.copy(alpha = 0.72f)
                                        )
                                    }
                                    Text(
                                        text = annotated,
                                        color = textColor,
                                        style = baseStyle.copy(
                                            fontSize = sizeSp,
                                            fontWeight = FontWeight.Bold,
                                            textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                        )
                                    )
                                }
                                is MarkdownLine.Bullet -> {
                                    val isRtl = BidiTextHelper.isRtlParagraph(line.text)
                                    val annotated = remember(line.text, palette.accent, palette.readTick) {
                                        buildMarkdownAnnotatedLine(
                                            raw = line.text,
                                            accentColor = palette.accent,
                                            linkColor = palette.readTick,
                                            inlineCodeBg = palette.codeBg.copy(alpha = 0.72f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            color = palette.accent,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )
                                        Text(
                                            text = annotated,
                                            color = textColor,
                                            style = baseStyle.copy(
                                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                is MarkdownLine.Ordered -> {
                                    val isRtl = BidiTextHelper.isRtlParagraph(line.text)
                                    val annotated = remember(line.text, palette.accent, palette.readTick) {
                                        buildMarkdownAnnotatedLine(
                                            raw = line.text,
                                            accentColor = palette.accent,
                                            linkColor = palette.readTick,
                                            inlineCodeBg = palette.codeBg.copy(alpha = 0.72f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = line.index,
                                            color = palette.accent,
                                            style = baseStyle.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.padding(end = 6.dp)
                                        )
                                        Text(
                                            text = annotated,
                                            color = textColor,
                                            style = baseStyle.copy(
                                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                is MarkdownLine.Quote -> {
                                    val isRtl = BidiTextHelper.isRtlParagraph(line.text)
                                    val annotated = remember(line.text, palette.accent, palette.readTick) {
                                        buildMarkdownAnnotatedLine(
                                            raw = line.text,
                                            accentColor = palette.accent,
                                            linkColor = palette.readTick,
                                            inlineCodeBg = palette.codeBg.copy(alpha = 0.72f)
                                        )
                                    }
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = annotated,
                                            color = textColor.copy(alpha = 0.9f),
                                            style = baseStyle.copy(
                                                fontStyle = FontStyle.Italic,
                                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                            ),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                is MarkdownLine.Paragraph -> {
                                    if (line.text.isBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                    } else {
                                        val isRtl = BidiTextHelper.isRtlParagraph(line.text)
                                        val annotated = remember(line.text, palette.accent, palette.readTick) {
                                            buildMarkdownAnnotatedLine(
                                                raw = line.text,
                                                accentColor = palette.accent,
                                                linkColor = palette.readTick,
                                                inlineCodeBg = palette.codeBg.copy(alpha = 0.72f)
                                            )
                                        }
                                        Text(
                                            text = annotated,
                                            color = textColor,
                                            style = baseStyle.copy(
                                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsibleCodeBlockCard(
    block: MarkdownBlock.CodeBlock,
    blockKey: String,
    onCopied: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalObsidianPalette.current
    val lineCount = remember(block.code) {
        if (block.code.isEmpty()) 0 else block.code.count { it == '\n' } + 1
    }
    var expanded by rememberSaveable(blockKey) { mutableStateOf(lineCount <= 6) }
    val scrollState = rememberScrollState()

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            color = palette.codeBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, palette.codeBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = block.language.ifBlank { "code" }.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$lineCount ${if (lineCount == 1) "line" else "lines"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9498AD)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                copyTextToClipboard(context, "Code", block.code)
                                onCopied()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copy code",
                                tint = Color(0xFFD6DAE6),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        IconButton(
                            onClick = { expanded = !expanded },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (expanded) "Collapse code" else "Expand code",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (expanded) {
                    HorizontalDivider(color = palette.codeBorder)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(scrollState)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = block.code,
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = Color(0xFFE6E9F5),
                                textDirection = TextDirection.Ltr
                            )
                        )
                    }
                } else {
                    val previewLine = block.code.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: "..."
                    Text(
                        text = "$previewLine  (tap arrow to expand)",
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = Color(0xFF9498AD),
                            textDirection = TextDirection.Ltr
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                    )
                }
            }
        }
    }
}
