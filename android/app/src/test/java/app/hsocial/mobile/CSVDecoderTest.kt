package app.hsocial.mobile

import app.hsocial.mobile.core.files.CSVDecoder
import org.junit.Assert.*
import org.junit.Test

class CSVDecoderTest {
    @Test fun bomMixedNewlinesEscapesAndEmptyFields() {
        val csv = "\ufeff标题,\"a,b\",\"one\"\"two\"\r\n\"跨\r\n行\",,\rX\n\nY,"
        val result = CSVDecoder.decode(csv)
        assertEquals(listOf(listOf("标题", "a,b", "one\"two"), listOf("跨\r\n行", "", ""), listOf("X"), listOf(""), listOf("Y", "")), result.rows)
        assertEquals(3, result.maxColumnCount)
        assertEquals(5, result.totalParsedRows)
        assertFalse(result.truncated)
        assertTrue(CSVDecoder.decode("\ufeff").rows.isEmpty())
        assertEquals(listOf(listOf("")), CSVDecoder.decode("\"\"").rows)
        assertEquals(listOf(listOf("open\nquote")), CSVDecoder.decode("\"open\nquote").rows)
    }
    @Test fun boundedUnicodeTsvAndExactRowLimit() {
        val result = CSVDecoder.decode("猫🚀X\tA\tB\r\nB\tC", delimiter = 9, maxColumns = 2, maxCellLength = 2)
        assertEquals(listOf(listOf("猫🚀", "A"), listOf("B", "C")), result.rows)
        assertEquals(2, result.maxColumnCount)
        assertTrue(result.truncated)
        assertEquals(listOf(listOf("")), CSVDecoder.decode("abc", maxCellLength = 0).rows)
        assertTrue(CSVDecoder.decode("abc", maxRows = 0).rows.isEmpty())
        assertFalse(CSVDecoder.decode("a\r\nb\r\n", maxRows = 2).truncated)
        assertEquals(listOf("e\u0301", "🚀"), CSVDecoder.decode("e\u0301x;🚀", ';', maxCellLength = 2).rows.single())
    }
    @Test fun stopsBeforeLargeTail() {
        val result = CSVDecoder.decode("a,b\r\n".repeat(500) + "Z".repeat(8 * 1024 * 1024))
        assertEquals(500, result.totalParsedRows)
        assertTrue(result.truncated)
        assertEquals(listOf("a", "b"), result.rows.last())
    }
}
