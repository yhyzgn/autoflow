package dev.neo.autoflow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun parsesBilingualReleaseNotesWithoutRawMarkers() {
        val sample = """
            # 默行 `v0.1.1`

            > **发布渠道 / Channel**：正式稳定版

            ---

            ### 中文亮点

            - **首个开源基线版本**：支持 **Android 8.0+** 与 `RemoteInput` 配对。
            - 详情请访问 [Release 页面](https://github.com/yhyzgn/autoflow/releases/tag/v0.1.1)。
            - 已完成项包含 `autoflow_release_arm64` 文件名不应被斜体破坏。
        """.trimIndent()

        val blocks = MarkdownParser.parse(sample)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertEquals(1, (blocks[0] as MarkdownBlock.Heading).level)
        assertTrue(blocks[1] is MarkdownBlock.Blockquote)
        assertEquals(MarkdownBlock.Divider, blocks[2])
        assertTrue(blocks[3] is MarkdownBlock.Heading)
        assertEquals(3, (blocks[3] as MarkdownBlock.Heading).level)

        val firstBullet = blocks[4] as MarkdownBlock.BulletItem
        assertTrue(firstBullet.content.any { it is MarkdownInline.Bold })
        assertTrue(firstBullet.content.any { it is MarkdownInline.Code && it.code == "RemoteInput" })

        val secondBullet = blocks[5] as MarkdownBlock.BulletItem
        val link = secondBullet.content.filterIsInstance<MarkdownInline.Link>().single()
        assertEquals("https://github.com/yhyzgn/autoflow/releases/tag/v0.1.1", link.url)

        val thirdBullet = blocks[6] as MarkdownBlock.BulletItem
        assertTrue(thirdBullet.content.any { it is MarkdownInline.Code && it.code == "autoflow_release_arm64" })
        assertTrue(thirdBullet.content.none { it is MarkdownInline.Italic })
    }

    @Test
    fun parsesTablesCodeBlocksTaskListsAndOrderedLists() {
        val sample = """
            | ABI | 说明 |
            | --- | --- |
            | `arm64-v8a` | 推荐 |
            | `universal` | 全架构 |

            1. 第一步
            2. 第二步

            - [x] 已完成
            - [ ] 待完成

            ```bash
            adb install -r app.apk
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parse(sample)
        val table = blocks[0] as MarkdownBlock.Table
        assertEquals(2, table.headers.size)
        assertEquals(2, table.rows.size)
        assertEquals(MarkdownInline.Code("arm64-v8a"), table.rows[0][0].single())

        assertEquals("1", (blocks[1] as MarkdownBlock.OrderedItem).number)
        assertEquals("2", (blocks[2] as MarkdownBlock.OrderedItem).number)
        assertTrue((blocks[3] as MarkdownBlock.TaskItem).checked)
        assertTrue(!(blocks[4] as MarkdownBlock.TaskItem).checked)

        val codeBlock = blocks[5] as MarkdownBlock.CodeBlock
        assertEquals("bash", codeBlock.language)
        assertEquals("adb install -r app.apk", codeBlock.code)
    }

    @Test
    fun rejectsUnsafeLinkSchemesAndPreservesSnakeCase() {
        val inlines = MarkdownParser.parseInlines("点击 [危险](javascript:alert(1)) 以及 foo_bar_baz *斜体* ~~旧内容~~")
        assertTrue(inlines.none { it is MarkdownInline.Link })
        assertTrue(inlines.any { it is MarkdownInline.Plain && it.text.contains("foo_bar_baz") })
        assertTrue(inlines.any { it is MarkdownInline.Italic })
        assertTrue(inlines.any { it is MarkdownInline.Strike })
    }

    @Test
    fun stripsCommentsAndDetailsTagsGracefully() {
        val sample = """
            <!-- internal note -->
            <details>
            <summary>更多信息</summary>
            正文内容<br/>第二行
            </details>
        """.trimIndent()
        val blocks = MarkdownParser.parse(sample)
        assertEquals(2, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        val para = blocks[1] as MarkdownBlock.Paragraph
        assertEquals(MarkdownInline.Plain("正文内容\n第二行"), para.content.single())
    }
}
