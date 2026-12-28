package app.hsocial.mobile.core.files

data class CSVDecodeResult(
    val rows: List<List<String>>, val maxColumnCount: Int, val totalParsedRows: Int, val truncated: Boolean,
)

object CSVDecoder {
    fun decode(text: String, delimiter: Char, maxRows: Int = 500, maxColumns: Int = 64, maxCellLength: Int = 4096) =
        decode(text, delimiter.code, maxRows, maxColumns, maxCellLength)

    fun decode(input: String, delimiter: Int = 44, maxRows: Int = 500, maxColumns: Int = 64,
               maxCellLength: Int = 4096): CSVDecodeResult {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var width = 0
        var length = 0
        var quoted = false
        var afterQuote = false
        var afterCR = false
        var started = false
        var truncated = false
        fun append(scalar: Int) {
            if (row.size >= maxColumns || length >= maxCellLength) truncated = true
            else { cell.appendCodePoint(scalar); length++ }
        }
        fun finishCell() {
            if (row.size < maxColumns) row.add(cell.toString()) else truncated = true
            cell.clear()
            length = 0
            started = false
            afterQuote = false
        }
        fun finishRow() {
            finishCell()
            width = maxOf(width, row.size)
            rows.add(row)
            row = mutableListOf()
        }
        // Iterate scalars without allocating UTF-8 bytes for an unparsed tail.
        var i = if (input.startsWith('\uFEFF')) 1 else 0
        while (i < input.length) {
            val c = input.codePointAt(i)
            i += Character.charCount(c)
            if (afterCR) {
                afterCR = false
                if (c == 10) continue
            }
            if (rows.size >= maxRows) { truncated = true; break }
            when {
                quoted -> if (c == 34) { quoted = false; afterQuote = true } else append(c)
                c == 34 && (!started || afterQuote) -> {
                    if (afterQuote) append(c)
                    started = true
                    quoted = true
                    afterQuote = false
                }
                c == delimiter -> finishCell()
                c == 10 || c == 13 -> { finishRow(); afterCR = c == 13 }
                else -> { started = true; afterQuote = false; append(c) }
            }
        }
        if (started || row.isNotEmpty()) finishRow()
        return CSVDecodeResult(rows, width, rows.size, truncated)
    }
}
