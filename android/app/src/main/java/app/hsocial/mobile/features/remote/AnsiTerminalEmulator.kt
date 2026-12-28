package app.hsocial.mobile.features.remote

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

/**
 * 轻量级 VT100 / ANSI 终端仿真器（供 RemoteTerminalScreen 实时渲染远端 PTY 输出）：
 * 支持 SGR 16/256/RGB 配色、清屏、光标定位/回退、回车覆盖（进度条）、括号粘贴模式（DECSET 2004）
 * 与应用光标键模式（DECCKM ?1h/?1l）。
 */
class AnsiTerminalEmulator(
    private val maxScrollback: Int = 2000,
) {
    private data class StyledChar(
        val ch: Char,
        val fg: Color?,
        val bg: Color?,
        val bold: Boolean,
    )

    private val lines = ArrayList<MutableList<StyledChar>>()
    private var curRow = 0
    private var curCol = 0

    private var currentFg: Color? = null
    private var currentBg: Color? = null
    private var currentBold: Boolean = false

    var bracketedPasteMode: Boolean = false
        private set
    var applicationCursorMode: Boolean = false
        private set

    private enum class ParseState { Normal, Esc, Csi, Osc, OscEsc }
    private var state = ParseState.Normal
    private val csiBuf = StringBuilder()

    init {
        lines.add(mutableListOf())
    }

    @Synchronized
    fun reset() {
        lines.clear()
        lines.add(mutableListOf())
        curRow = 0
        curCol = 0
        currentFg = null
        currentBg = null
        currentBold = false
        bracketedPasteMode = false
        applicationCursorMode = false
        state = ParseState.Normal
        csiBuf.setLength(0)
    }

    @Synchronized
    fun feed(text: String) {
        for (ch in text) {
            when (state) {
                ParseState.Normal -> handleNormal(ch)
                ParseState.Esc -> handleEsc(ch)
                ParseState.Csi -> handleCsi(ch)
                ParseState.Osc -> {
                    when (ch) {
                        '\u0007' -> state = ParseState.Normal
                        '\u001B' -> state = ParseState.OscEsc
                    }
                }
                ParseState.OscEsc -> {
                    state = if (ch == '\\') ParseState.Normal else ParseState.Osc
                }
            }
        }
    }

    private fun handleNormal(ch: Char) {
        when (ch) {
            '\u001B' -> state = ParseState.Esc
            '\r' -> curCol = 0
            '\n' -> newLine()
            '\b' -> if (curCol > 0) curCol--
            '\t' -> {
                val nextStop = ((curCol / 8) + 1) * 8
                while (curCol < nextStop) putChar(' ')
            }
            '\u0007' -> Unit
            else -> if (ch.code >= 0x20) putChar(ch)
        }
    }

    private fun handleEsc(ch: Char) {
        when (ch) {
            '[' -> {
                csiBuf.setLength(0)
                state = ParseState.Csi
            }
            ']' -> state = ParseState.Osc
            'c' -> {
                reset()
                state = ParseState.Normal
            }
            else -> state = ParseState.Normal
        }
    }

    private fun handleCsi(ch: Char) {
        if (ch.code in 0x40..0x7E) {
            val raw = csiBuf.toString()
            state = ParseState.Normal
            executeCsi(raw, ch)
        } else {
            csiBuf.append(ch)
            if (csiBuf.length > 64) state = ParseState.Normal
        }
    }

    private fun executeCsi(raw: String, finalChar: Char) {
        if (raw.startsWith("?")) {
            val code = raw.drop(1).toIntOrNull()
            when (finalChar) {
                'h' -> when (code) {
                    2004 -> bracketedPasteMode = true
                    1 -> applicationCursorMode = true
                }
                'l' -> when (code) {
                    2004 -> bracketedPasteMode = false
                    1 -> applicationCursorMode = false
                }
            }
            return
        }
        val params = if (raw.isEmpty()) emptyList() else raw.split(";").map { it.toIntOrNull() ?: 0 }
        when (finalChar) {
            'm' -> applySgr(if (params.isEmpty()) listOf(0) else params)
            'K' -> {
                val line = ensureRow(curRow)
                when (params.firstOrNull() ?: 0) {
                    0 -> while (line.size > curCol) line.removeAt(line.lastIndex)
                    1 -> for (i in 0 until minOf(curCol, line.size)) line[i] = StyledChar(' ', null, null, false)
                    2 -> line.clear()
                }
            }
            'J' -> {
                when (params.firstOrNull() ?: 0) {
                    2, 3 -> {
                        lines.clear()
                        lines.add(mutableListOf())
                        curRow = 0
                        curCol = 0
                    }
                    0 -> {
                        val line = ensureRow(curRow)
                        while (line.size > curCol) line.removeAt(line.lastIndex)
                        while (lines.size > curRow + 1) lines.removeAt(lines.lastIndex)
                    }
                }
            }
            'H', 'f' -> {
                val r = maxOf(1, params.getOrNull(0) ?: 1) - 1
                val c = maxOf(1, params.getOrNull(1) ?: 1) - 1
                curRow = minOf(r, maxOf(0, lines.lastIndex))
                curCol = c
            }
            'A' -> curRow = maxOf(0, curRow - maxOf(1, params.firstOrNull() ?: 1))
            'B' -> curRow = minOf(lines.lastIndex, curRow + maxOf(1, params.firstOrNull() ?: 1))
            'C' -> curCol += maxOf(1, params.firstOrNull() ?: 1)
            'D' -> curCol = maxOf(0, curCol - maxOf(1, params.firstOrNull() ?: 1))
            'G' -> curCol = maxOf(0, (params.firstOrNull() ?: 1) - 1)
        }
    }

    private fun applySgr(params: List<Int>) {
        var i = 0
        while (i < params.size) {
            when (val p = params[i]) {
                0 -> {
                    currentFg = null
                    currentBg = null
                    currentBold = false
                }
                1 -> currentBold = true
                22 -> currentBold = false
                in 30..37 -> currentFg = ANSI_STANDARD[p - 30]
                39 -> currentFg = null
                in 40..47 -> currentBg = ANSI_STANDARD[p - 40]
                49 -> currentBg = null
                in 90..97 -> currentFg = ANSI_BRIGHT[p - 90]
                in 100..107 -> currentBg = ANSI_BRIGHT[p - 100]
                38, 48 -> {
                    val isFg = p == 38
                    val mode = params.getOrNull(i + 1)
                    if (mode == 5 && i + 2 < params.size) {
                        val col = ansi256(params[i + 2])
                        if (isFg) currentFg = col else currentBg = col
                        i += 2
                    } else if (mode == 2 && i + 4 < params.size) {
                        val col = Color(
                            params[i + 2].coerceIn(0, 255),
                            params[i + 3].coerceIn(0, 255),
                            params[i + 4].coerceIn(0, 255),
                        )
                        if (isFg) currentFg = col else currentBg = col
                        i += 4
                    }
                }
            }
            i++
        }
    }

    private fun ensureRow(row: Int): MutableList<StyledChar> {
        while (lines.size <= row) lines.add(mutableListOf())
        return lines[row]
    }

    private fun newLine() {
        curRow++
        curCol = 0
        ensureRow(curRow)
        if (lines.size > maxScrollback) {
            val drop = lines.size - maxScrollback
            lines.subList(0, drop).clear()
            curRow = maxOf(0, curRow - drop)
        }
    }

    private fun putChar(ch: Char) {
        val line = ensureRow(curRow)
        while (line.size < curCol) {
            line.add(StyledChar(' ', null, null, false))
        }
        val cell = StyledChar(ch, currentFg, currentBg, currentBold)
        if (curCol < line.size) {
            line[curCol] = cell
        } else {
            line.add(cell)
        }
        curCol++
    }

    @Synchronized
    fun snapshotLines(): List<AnnotatedString> = lines.map { line ->
        buildAnnotatedString {
            var runStart = 0
            var runFg: Color? = null
            var runBg: Color? = null
            var runBold = false

            fun flushRun(end: Int) {
                if (end > runStart && (runFg != null || runBg != null || runBold)) {
                    addStyle(
                        SpanStyle(
                            color = runFg ?: Color.Unspecified,
                            background = runBg ?: Color.Unspecified,
                            fontWeight = if (runBold) FontWeight.Bold else null,
                        ),
                        runStart,
                        end,
                    )
                }
            }

            line.forEachIndexed { idx, cell ->
                if (idx == 0) {
                    runFg = cell.fg
                    runBg = cell.bg
                    runBold = cell.bold
                } else if (cell.fg != runFg || cell.bg != runBg || cell.bold != runBold) {
                    flushRun(length)
                    runStart = length
                    runFg = cell.fg
                    runBg = cell.bg
                    runBold = cell.bold
                }
                append(cell.ch)
            }
            flushRun(length)
        }
    }

    companion object {
        private val ANSI_STANDARD = listOf(
            Color(0xFF2E3440),
            Color(0xFFE5605A),
            Color(0xFF3FBF86),
            Color(0xFFD9B463),
            Color(0xFF5B9AFF),
            Color(0xFFA78DF0),
            Color(0xFF56C2D6),
            Color(0xFFE2E2E5),
        )

        private val ANSI_BRIGHT = listOf(
            Color(0xFF77777A),
            Color(0xFFFF7A73),
            Color(0xFF63D99F),
            Color(0xFFF5D17A),
            Color(0xFF82B4FF),
            Color(0xFFC2AEFF),
            Color(0xFF7CE0F2),
            Color(0xFFFFFFFF),
        )

        private fun ansi256(code: Int): Color = when (code) {
            in 0..7 -> ANSI_STANDARD[code]
            in 8..15 -> ANSI_BRIGHT[code - 8]
            in 16..231 -> {
                val c = code - 16
                val r = (c / 36) * 51
                val g = ((c % 36) / 6) * 51
                val b = (c % 6) * 51
                Color(r, g, b)
            }
            in 232..255 -> {
                val gray = 8 + (code - 232) * 10
                Color(gray, gray, gray)
            }
            else -> Color(0xFFE2E2E5)
        }
    }
}
