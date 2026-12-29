package app.hsocial.mobile.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * 轻量 GFM 渲染（1:1 复刻 iOS MarkdownText.swift）：
 * 标题、列表、引用、代码块（带一键复制）、表格 + 橙色行内代码；
 * 流式模式下使用稳定前缀切分缓存，不污染长期缓存。
 */
sealed class MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
    data class Bullet(val items: List<String>, val ordered: Boolean) : MarkdownBlock()
    data class Quote(val text: String) : MarkdownBlock()
    data class Code(val code: String, val language: String = "") : MarkdownBlock()
    data class Table(val rows: List<List<String>>) : MarkdownBlock()
    data object Rule : MarkdownBlock()

    companion object {
        fun parse(text: String): List<MarkdownBlock> {
            val blocks = mutableListOf<MarkdownBlock>()
            val normalized = if (text.contains("\r\n")) text.replace("\r\n", "\n") else text
            val lines = normalized.split("\n")
            var i = 0
            val para = mutableListOf<String>()

            fun flushPara() {
                if (para.isNotEmpty()) {
                    blocks.add(Paragraph(para.joinToString("\n")))
                    para.clear()
                }
            }

            while (i < lines.size) {
                val line = lines[i]
                val trimmed = line.trim()
                if (trimmed.startsWith("```")) {
                    flushPara()
                    val lang = trimmed.removePrefix("```").trim()
                    val code = mutableListOf<String>()
                    i += 1
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        code.add(lines[i])
                        i += 1
                    }
                    blocks.add(Code(code.joinToString("\n"), lang))
                    i += 1
                    continue
                }
                if (trimmed.isEmpty()) {
                    flushPara()
                    i += 1
                    continue
                }
                if (trimmed == "---" || trimmed == "***") {
                    flushPara()
                    blocks.add(Rule)
                    i += 1
                    continue
                }
                val level = headingLevel(trimmed)
                if (level != null) {
                    flushPara()
                    blocks.add(Heading(level, trimmed.drop(level).trim()))
                    i += 1
                    continue
                }
                if (trimmed.startsWith("|")) {
                    flushPara()
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val cells = lines[i].trim()
                            .trim('|')
                            .split("|")
                            .map { it.trim() }
                        val isSeparator = cells.all { cell -> cell.all { it == '-' || it == ':' || it == ' ' } }
                        if (!isSeparator) rows.add(cells)
                        i += 1
                    }
                    blocks.add(Table(rows))
                    continue
                }
                if (trimmed.startsWith(">")) {
                    flushPara()
                    val quote = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quote.add(lines[i].trim().removePrefix(">").trim())
                        i += 1
                    }
                    blocks.add(Quote(quote.joinToString("\n")))
                    continue
                }
                val marker = listMarker(trimmed)
                if (marker != null) {
                    flushPara()
                    val ordered = marker.second
                    val items = mutableListOf<String>()
                    while (i < lines.size) {
                        val m = listMarker(lines[i].trim()) ?: break
                        if (m.second != ordered) break
                        items.add(m.first)
                        i += 1
                    }
                    blocks.add(Bullet(items, ordered))
                    continue
                }
                para.add(line)
                i += 1
            }
            flushPara()
            return blocks
        }

        private fun headingLevel(s: String): Int? {
            var hashes = 0
            while (hashes < s.length && s[hashes] == '#') hashes++
            if (hashes in 1..6 && s.length > hashes && s[hashes] == ' ') return hashes
            return null
        }

        private fun listMarker(s: String): Pair<String, Boolean>? {
            if (s.startsWith("- ") || s.startsWith("* ") || s.startsWith("+ ")) {
                return s.drop(2) to false
            }
            var digits = 0
            while (digits < s.length && s[digits].isDigit()) digits++
            if (digits > 0 && s.startsWith(". ", startIndex = digits)) {
                return s.drop(digits + 2) to true
            }
            return null
        }
    }
}

object MarkdownCache {
    private val lock = Any()
    private val blockCache = object : LinkedHashMap<String, List<MarkdownBlock>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MarkdownBlock>>?): Boolean = size > 256
    }

    fun clear() {
        synchronized(lock) { blockCache.clear() }
    }

    /**
     * 流式稳定前缀切分：仅在非未闭合代码围栏内取最后一个双换行 `\n\n` 之前作为稳定前缀。
     */
    fun stableStreamingSplit(text: String): Pair<String, String>? {
        if (text.toByteArray().size < 256) return null
        val normalized = if (text.contains("\r\n")) text.replace("\r\n", "\n") else text
        val lines = normalized.split("\n")
        var inFence = false
        var lastSafeLineEnd = -1
        for (idx in lines.indices) {
            val trimmed = lines[idx].trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
            } else if (!inFence && trimmed.isEmpty() && idx > 0 && idx < lines.lastIndex) {
                lastSafeLineEnd = idx
            }
        }
        if (lastSafeLineEnd <= 0) return null
        val prefix = lines.subList(0, lastSafeLineEnd).joinToString("\n")
        val tail = lines.subList(lastSafeLineEnd + 1, lines.size).joinToString("\n")
        if (prefix.isEmpty()) return null
        return prefix to tail
    }

    fun blocks(text: String, isStreaming: Boolean = false): List<MarkdownBlock> {
        if (text.isEmpty()) return emptyList()
        if (isStreaming) {
            val split = stableStreamingSplit(text)
            if (split != null) {
                val prefixBlocks = cachedBlocks(split.first)
                if (split.second.isEmpty()) return prefixBlocks
                return prefixBlocks + MarkdownBlock.parse(split.second)
            }
            return MarkdownBlock.parse(text)
        }
        return cachedBlocks(text)
    }

    private fun cachedBlocks(text: String): List<MarkdownBlock> {
        synchronized(lock) {
            blockCache[text]?.let { return it }
        }
        val parsed = MarkdownBlock.parse(text)
        synchronized(lock) {
            blockCache[text] = parsed
        }
        return parsed
    }

    /** Converts `<br>`, `<br/>`, `<br />` outside inline code spans into actual line breaks (`\n`). */
    fun normalizeBrTags(raw: String): String {
        if ('<' !in raw) return raw
        val out = StringBuilder(raw.length)
        var inCode = false
        var i = 0
        val n = raw.length
        while (i < n) {
            val ch = raw[i]
            if (ch == '`') {
                inCode = !inCode
                out.append(ch)
                i += 1
                continue
            }
            if (!inCode && ch == '<') {
                val close = raw.indexOf('>', i + 1)
                if (close > i) {
                    val tag = raw.substring(i, close + 1).trim().lowercase()
                    if (tag == "<br>" || tag == "<br/>" || tag == "<br />") {
                        out.append('\n')
                        i = close + 1
                        continue
                    }
                }
            }
            out.append(ch)
            i += 1
        }
        return out.toString()
    }

    fun parseInline(rawText: String, colors: HsocialColors, inTable: Boolean = false): AnnotatedString {
        val text = normalizeBrTags(rawText)
        if (!text.contains('*') && !text.contains('`') && !text.contains('[') && !text.contains('_') && !text.contains('~')) {
            return AnnotatedString(text)
        }
        return buildAnnotatedString {
            var i = 0
            val n = text.length
            while (i < n) {
                when {
                    // Inline code `...`
                    text[i] == '`' -> {
                        val end = text.indexOf('`', i + 1)
                        if (end > i + 1) {
                            val start = length
                            append(text.substring(i + 1, end))
                            addStyle(
                                SpanStyle(
                                    color = if (inTable) colors.ink else colors.inlineCodeText,
                                    background = if (inTable) colors.subtle else colors.inlineCodeBg,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = if (inTable) 12.sp else 13.5.sp,
                                ),
                                start,
                                length,
                            )
                            i = end + 1
                            continue
                        }
                    }
                    // Bold **...**
                    text.startsWith("**", i) -> {
                        val end = text.indexOf("**", i + 2)
                        if (end > i + 2) {
                            val start = length
                            append(parseInline(text.substring(i + 2, end), colors, inTable))
                            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
                            i = end + 2
                            continue
                        }
                    }
                    // Strikethrough ~~...~~
                    text.startsWith("~~", i) -> {
                        val end = text.indexOf("~~", i + 2)
                        if (end > i + 2) {
                            val start = length
                            append(text.substring(i + 2, end))
                            addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
                            i = end + 2
                            continue
                        }
                    }
                    // Link [label](url)
                    text[i] == '[' -> {
                        val closeBracket = text.indexOf(']', i + 1)
                        if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                            val closeParen = text.indexOf(')', closeBracket + 2)
                            if (closeParen > closeBracket + 2) {
                                val label = text.substring(i + 1, closeBracket)
                                val start = length
                                append(label)
                                addStyle(
                                    SpanStyle(
                                        color = colors.link,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                    start,
                                    length,
                                )
                                i = closeParen + 1
                                continue
                            }
                        }
                    }
                    // Italic *...*
                    text[i] == '*' && (i + 1 < n && text[i + 1] != ' ') -> {
                        val end = text.indexOf('*', i + 1)
                        if (end > i + 1) {
                            val start = length
                            append(text.substring(i + 1, end))
                            addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                            i = end + 1
                            continue
                        }
                    }
                }
                append(text[i])
                i += 1
            }
        }
    }
}

@Composable
fun MarkdownText(
    text: String,
    isStreaming: Boolean = false,
    lazy: Boolean = false,
    selectable: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text, isStreaming) { MarkdownCache.blocks(text, isStreaming) }
    if (blocks.isEmpty()) return

    val content: @Composable () -> Unit = {
        if (lazy) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                modifier = modifier.fillMaxWidth(),
            ) {
                itemsIndexed(blocks) { _, block ->
                    MarkdownBlockRow(block = block)
                }
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                modifier = modifier.fillMaxWidth(),
            ) {
                blocks.forEach { block ->
                    MarkdownBlockRow(block = block)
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

@Composable
private fun MarkdownBlockRow(block: MarkdownBlock) {
    val c = Theme.colors
    when (block) {
        is MarkdownBlock.Heading -> {
            val size = when {
                block.level <= 1 -> 18.5.sp
                block.level == 2 -> 16.5.sp
                else -> 15.5.sp
            }
            Text(
                text = remember(block.text, c.isDark) { MarkdownCache.parseInline(block.text, c) },
                fontSize = size,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        is MarkdownBlock.Paragraph -> {
            Text(
                text = remember(block.text, c.isDark) { MarkdownCache.parseInline(block.text, c) },
                fontSize = 15.5.sp,
                lineHeight = 22.sp,
                color = c.prose,
            )
        }
        is MarkdownBlock.Bullet -> {
            Column(verticalArrangement = Arrangement.spacedBy(5.5.dp)) {
                block.items.forEachIndexed { idx, item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = if (block.ordered) "${idx + 1}." else "•",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.ink3,
                        )
                        Text(
                            text = remember(item, c.isDark) { MarkdownCache.parseInline(item, c) },
                            fontSize = 15.5.sp,
                            lineHeight = 21.5.sp,
                            color = c.prose,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        is MarkdownBlock.Quote -> {
            val railColor = c.lineControl
            Text(
                text = remember(block.text, c.isDark) { MarkdownCache.parseInline(block.text, c) },
                fontSize = 14.5.sp,
                lineHeight = 20.5.sp,
                color = c.ink2,
                modifier = Modifier
                    .drawBehind {
                        drawRoundRect(
                            color = railColor,
                            topLeft = Offset(0f, 2f),
                            size = Size(2.5.dp.toPx(), size.height - 4f),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                    }
                    .padding(start = 11.dp),
            )
        }
        is MarkdownBlock.Code -> {
            val clipboard = LocalClipboardManager.current
            var copied by remember(block.code) { mutableStateOf(false) }
            LaunchedEffect(copied) {
                if (copied) {
                    delay(1400)
                    copied = false
                }
            }
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.codeBlock, shape)
                    .border(0.5.dp, c.lineSubtle, shape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 40.dp, top = 10.dp, bottom = 10.dp),
                ) {
                    Text(
                        text = block.code,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.ink,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(c.card.copy(alpha = 0.9f))
                        .border(0.5.dp, c.lineSubtle, RoundedCornerShape(7.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(block.code))
                            copied = true
                        },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "复制代码",
                        tint = if (copied) c.ok else c.ink3,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        is MarkdownBlock.Table -> {
            val displayRows = if (block.rows.size > 120) block.rows.take(120) else block.rows
            val colCount = displayRows.maxOfOrNull { it.size } ?: 0
            val colWidths = remember(displayRows) {
                (0 until colCount).map { col ->
                    var maxUnits = 0f
                    var hasLongPath = false
                    for (row in displayRows.take(40)) {
                        val clean = MarkdownCache.normalizeBrTags(row.getOrElse(col) { "" })
                        for (line in clean.split('\n')) {
                            var units = 0f
                            for (ch in line) {
                                units += if (ch.code > 0x7F) 1.9f else 1.0f
                            }
                            if (units > maxUnits) maxUnits = units
                            if ('/' in line && line.length >= 18) hasLongPath = true
                        }
                    }
                    if (!hasLongPath && maxUnits <= 26f) {
                        // Protect CJK label columns (e.g. "级别: 用户态（可操作）") from squeezing vertically
                        (maxUnits * 7.2f + 22f).coerceIn(92f, 148f).dp
                    } else {
                        (maxUnits * 6.8f + 20f).coerceIn(150f, 232f).dp
                    }
                }
            }
            val shape = RoundedCornerShape(12.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(c.card, shape)
                        .border(0.6.dp, c.line, shape)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    displayRows.forEachIndexed { r, row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .background(if (r == 0) c.subtle.copy(alpha = 0.6f) else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            for (col in 0 until colCount) {
                                val cell = row.getOrElse(col) { "—" }
                                Text(
                                    text = remember(cell, c.isDark) { MarkdownCache.parseInline(cell, c, inTable = true) },
                                    fontSize = if (r == 0) 12.sp else 12.5.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = when {
                                        r == 0 -> FontWeight.SemiBold
                                        col == 0 -> FontWeight.Medium
                                        else -> FontWeight.Normal
                                    },
                                    color = when {
                                        r == 0 -> c.ink3
                                        col == 0 -> c.ink
                                        else -> c.prose
                                    },
                                    modifier = Modifier.width(colWidths[col]),
                                )
                            }
                        }
                        if (r < displayRows.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                        }
                    }
                }
                if (block.rows.size > displayRows.size) {
                    Text(
                        text = "表格共 ${block.rows.size} 行，为保持流畅已展示前 ${displayRows.size} 行",
                        fontSize = 11.5.sp,
                        color = c.ink3,
                    )
                }
            }
        }
        MarkdownBlock.Rule -> {
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
        }
    }
}
