package app.hsocial.mobile

import app.hsocial.mobile.designsystem.MarkdownBlock
import app.hsocial.mobile.designsystem.MarkdownCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownRenderingTest {
    @Test
    fun stableStreamingSplitNeverSplitsInsideUnclosedCodeFence() {
        val longIntro = "这是一段足够长的前言内容。".repeat(20)
        val unclosed = "$longIntro\n\n```kotlin\nval a = 1\n\nval b = 2\n"
        val split = MarkdownCache.stableStreamingSplit(unclosed)
        assertNotNull(split)
        assertEquals(longIntro, split!!.first)
        assertTrue(split.second.startsWith("```kotlin"))

        val onlyFence = "```kotlin\n" + "val x = 1\n\n".repeat(30)
        assertNull(MarkdownCache.stableStreamingSplit(onlyFence))
    }

    @Test
    fun streamingBlocksMatchFullParse() {
        MarkdownCache.clear()
        val sample = buildString {
            append("# 标题一\n\n")
            append("这是一段包含 **粗体** 与 `inline_code` 的长段落。".repeat(12))
            append("\n\n- 第一条\n- 第二条\n\n")
            append("```ts\nconsole.log('ok')\n```\n\n")
            append("尾部正在流式输出中…")
        }
        val streaming = MarkdownCache.blocks(sample, isStreaming = true)
        val full = MarkdownBlock.parse(sample)
        assertEquals(full, streaming)
    }

    @Test
    fun parsesCrlfAndTables() {
        val md = "| 名称 | 状态 |\r\n| --- | --- |\r\n| Noise | 通过 |\r\n| LAN | 通过 |\r\n"
        val blocks = MarkdownBlock.parse(md)
        assertEquals(1, blocks.size)
        val table = blocks.first() as MarkdownBlock.Table
        assertEquals(3, table.rows.size)
        assertEquals(listOf("名称", "状态"), table.rows[0])
        assertEquals(listOf("Noise", "通过"), table.rows[1])
    }
}
