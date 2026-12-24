package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

sealed class ChatMdBlock {
    data class Heading(val level: Int, val text: String) : ChatMdBlock()
    data class CodeBlock(val language: String, val code: String) : ChatMdBlock()
    data class BulletList(val items: List<String>) : ChatMdBlock()
    data class NumberedList(val items: List<String>) : ChatMdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : ChatMdBlock()
    data object Rule : ChatMdBlock()
    data class Paragraph(val text: String) : ChatMdBlock()
}

private val MD_HEADING_RE = Regex("^(#{1,6})\\s+(.*)$")
private val MD_BULLET_RE = Regex("^\\s*[-*•]\\s+(.*)$")
private val MD_NUMBERED_RE = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
private val MD_HR_RE = Regex("^\\s*([-*_])\\s*\\1\\s*\\1[\\s\\-*_]*$")
private val MD_TABLE_SEP_RE = Regex("^\\s*\\|?(\\s*:?-{2,}:?\\s*\\|)+\\s*:?-{2,}:?\\s*\\|?\\s*$")
private val MD_SINGLE_SEP_RE = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*\\|?\\s*$")

private fun isTableSep(line: String): Boolean {
    if (!line.contains('-')) return false
    return MD_TABLE_SEP_RE.matches(line) || (line.contains('|') && MD_SINGLE_SEP_RE.matches(line))
}

private fun splitMdTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith('|')) trimmed = trimmed.substring(1)
    if (trimmed.endsWith('|')) trimmed = trimmed.substring(0, trimmed.length - 1)
    return trimmed.split('|').map { it.trim() }
}

/**
 * Pure Kotlin streaming-safe Markdown block parser for GVPL Dost & Screen Copilot.
 */
fun parseChatMarkdownBlocks(raw: String): List<ChatMdBlock> {
    val normalized = raw.replace("\r\n", "\n")
    if (normalized.isBlank()) return emptyList()

    val lines = normalized.split('\n')
    val blocks = ArrayList<ChatMdBlock>()
    var i = 0

    while (i < lines.size) {
        val rawLine = lines[i]
        val trimmed = rawLine.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced code block (safe when unclosed mid-stream)
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = ArrayList<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size && lines[i].trim().startsWith("```")) {
                i++
            }
            blocks.add(ChatMdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            continue
        }

        if (MD_HR_RE.matches(trimmed)) {
            blocks.add(ChatMdBlock.Rule)
            i++
            continue
        }

        val headingMatch = MD_HEADING_RE.matchEntire(trimmed)
        if (headingMatch != null) {
            blocks.add(
                ChatMdBlock.Heading(
                    level = headingMatch.groupValues[1].length.coerceIn(1, 6),
                    text = headingMatch.groupValues[2].trim()
                )
            )
            i++
            continue
        }

        if (trimmed.contains('|') && i + 1 < lines.size && isTableSep(lines[i + 1])) {
            val headers = splitMdTableRow(rawLine)
            i += 2
            val rows = ArrayList<List<String>>()
            while (i < lines.size) {
                val rowTrim = lines[i].trim()
                if (rowTrim.isEmpty() || !rowTrim.contains('|')) break
                val cells = splitMdTableRow(lines[i]).toMutableList()
                while (cells.size < headers.size) cells.add("")
                rows.add(cells)
                i++
            }
            if (headers.isNotEmpty()) {
                blocks.add(ChatMdBlock.Table(headers, rows))
                continue
            }
        }

        if (MD_BULLET_RE.matches(rawLine)) {
            val items = ArrayList<String>()
            while (i < lines.size) {
                val m = MD_BULLET_RE.matchEntire(lines[i]) ?: break
                items.add(m.groupValues[1].trim())
                i++
            }
            blocks.add(ChatMdBlock.BulletList(items))
            continue
        }

        if (MD_NUMBERED_RE.matches(rawLine)) {
            val items = ArrayList<String>()
            while (i < lines.size) {
                val m = MD_NUMBERED_RE.matchEntire(lines[i]) ?: break
                items.add(m.groupValues[2].trim())
                i++
            }
            blocks.add(ChatMdBlock.NumberedList(items))
            continue
        }

        val paraLines = ArrayList<String>()
        while (i < lines.size) {
            val cand = lines[i]
            val cTrim = cand.trim()
            if (
                cTrim.isEmpty() ||
                cTrim.startsWith("```") ||
                MD_HR_RE.matches(cTrim) ||
                MD_HEADING_RE.matches(cTrim) ||
                MD_BULLET_RE.matches(cand) ||
                MD_NUMBERED_RE.matches(cand) ||
                (cTrim.contains('|') && i + 1 < lines.size && isTableSep(lines[i + 1]))
            ) {
                break
            }
            paraLines.add(cTrim)
            i++
        }
        if (paraLines.isNotEmpty()) {
            blocks.add(ChatMdBlock.Paragraph(paraLines.joinToString("\n")))
        } else {
            i++
        }
    }

    return blocks
}

private fun appendInlineMarkdown(
    builder: AnnotatedString.Builder,
    input: String,
    strongColor: Color,
    codeBg: Color
) {
    var i = 0
    while (i < input.length) {
        // Inline code `...`
        if (input[i] == '`') {
            val end = input.indexOf('`', i + 1)
            if (end > i + 1) {
                builder.withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        background = codeBg,
                        color = strongColor
                    )
                ) {
                    append(input.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
            if (end == -1 && i == input.lastIndex) {
                i++
                continue
            }
        }

        // Bold **...** (streaming-safe if unclosed)
        if (i + 1 < input.length && input[i] == '*' && input[i + 1] == '*') {
            val end = input.indexOf("**", i + 2)
            if (end > i + 2) {
                builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strongColor)) {
                    appendInlineMarkdown(this, input.substring(i + 2, end), strongColor, codeBg)
                }
                i = end + 2
                continue
            }
            if (end == -1) {
                val rest = input.substring(i + 2)
                if (rest.isNotEmpty()) {
                    builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strongColor)) {
                        append(rest)
                    }
                }
                break
            }
        }

        // Italic *...*
        if (i + 1 < input.length && input[i] == '*' && input[i + 1] != '*' && input[i + 1] != ' ') {
            val end = input.indexOf('*', i + 1)
            if (end > i + 1 && input[end - 1] != ' ') {
                builder.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineMarkdown(this, input.substring(i + 1, end), strongColor, codeBg)
                }
                i = end + 1
                continue
            }
        }

        builder.append(input[i])
        i++
    }
}

private fun buildInlineMdAnnotated(
    input: String,
    strongColor: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    appendInlineMarkdown(this, input, strongColor, codeBg)
}

@Composable
fun MarkdownChatText(
    text: String,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    val blocks = remember(text) { parseChatMarkdownBlocks(text) }
    if (blocks.isEmpty()) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is ChatMdBlock.Heading -> {
                    val isTop = block.level <= 2
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(top = if (isTop) 4.dp else 2.dp)
                    ) {
                        Text(
                            text = buildInlineMdAnnotated(block.text, t.textPrimary, t.headerSurface),
                            style = when (block.level) {
                                1 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold)
                                2 -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                else -> MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            },
                            color = if (block.level == 2) t.accentPrimary else t.textPrimary
                        )
                        if (isTop) {
                            HorizontalDivider(color = t.border)
                        }
                    }
                }
                ChatMdBlock.Rule -> HorizontalDivider(color = t.border, modifier = Modifier.padding(vertical = 2.dp))
                is ChatMdBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, t.border, RoundedCornerShape(8.dp))
                            .background(t.headerSurface.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    ) {
                        if (block.language.isNotBlank()) {
                            Text(
                                text = block.language.uppercase(),
                                style = MonoCodeStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = t.textMeta,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                            HorizontalDivider(color = t.border)
                        }
                        Text(
                            text = block.code,
                            style = MonoCodeStyle.copy(fontSize = 11.sp, color = t.textPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
                is ChatMdBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.items.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "•",
                                    color = t.accentPrimary,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = buildInlineMdAnnotated(item, t.textPrimary, t.headerSurface),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                is ChatMdBlock.NumberedList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.items.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    color = t.accentPrimary,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = buildInlineMdAnnotated(item, t.textPrimary, t.headerSurface),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                is ChatMdBlock.Table -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .border(1.dp, t.border, RoundedCornerShape(6.dp))
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .background(t.headerSurface)
                                    .padding(vertical = 6.dp, horizontal = 8.dp)
                            ) {
                                block.headers.forEach { h ->
                                    Text(
                                        text = buildInlineMdAnnotated(h, t.textPrimary, t.headerSurface),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = t.textPrimary,
                                        modifier = Modifier
                                            .widthIn(min = 84.dp, max = 160.dp)
                                            .padding(end = 10.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = t.border)
                            block.rows.forEachIndexed { idx, row ->
                                Row(
                                    modifier = Modifier
                                        .background(if (idx % 2 == 0) t.cardSurface else t.rowStripe)
                                        .padding(vertical = 5.dp, horizontal = 8.dp)
                                ) {
                                    row.forEach { cell ->
                                        Text(
                                            text = buildInlineMdAnnotated(cell.ifBlank { "-" }, t.textPrimary, t.headerSurface),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.textSecondary,
                                            modifier = Modifier
                                                .widthIn(min = 84.dp, max = 160.dp)
                                                .padding(end = 10.dp)
                                        )
                                    }
                                }
                                if (idx < block.rows.lastIndex) {
                                    HorizontalDivider(color = t.border)
                                }
                            }
                        }
                    }
                }
                is ChatMdBlock.Paragraph -> {
                    Text(
                        text = buildInlineMdAnnotated(block.text, t.textPrimary, t.headerSurface),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
            }
        }
    }
}
