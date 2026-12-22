package me.rerere.rikkahub.ui.components.richtext

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextLoadingPolicyTest {
    @Test
    fun `graphical fences reserve preview height while parsing`() {
        assertEquals(
            240,
            markdownLoadingPlaceholderHeightDp("""```mermaid\nflowchart LR\nA --> B\n```"""),
        )
        assertEquals(
            240,
            markdownLoadingPlaceholderHeightDp("""```chart\n{}\n```"""),
        )
    }

    @Test
    fun `ordinary markdown uses a bounded lightweight placeholder`() {
        assertEquals(20, markdownLoadingPlaceholderHeightDp("one line"))
        assertEquals(120, markdownLoadingPlaceholderHeightDp((1..20).joinToString("\n")))
    }

    @Test
    fun `graphical markdown is parsed less frequently while streaming`() {
        assertEquals(
            GRAPHICAL_STREAMING_MARKDOWN_PARSE_INTERVAL_MS,
            streamingMarkdownParseIntervalMs("""```mermaid\nflowchart LR\nA --> B\n```"""),
        )
        assertEquals(
            GRAPHICAL_STREAMING_MARKDOWN_PARSE_INTERVAL_MS,
            streamingMarkdownParseIntervalMs("<svg viewBox=\"0 0 10 10\"></svg>"),
        )
        assertEquals(
            STREAMING_MARKDOWN_PARSE_INTERVAL_MS,
            streamingMarkdownParseIntervalMs("ordinary **streaming** markdown"),
        )
    }

    @Test
    fun `long markdown caps cumulative reparsing while preserving short output cadence`() {
        assertEquals(STREAMING_MARKDOWN_PARSE_INTERVAL_MS, streamingMarkdownParseIntervalMs("**short**"))
        assertEquals(
            STREAMING_MARKDOWN_PARSE_MAX_INTERVAL_MS,
            streamingMarkdownParseIntervalMs("```mermaid\nA --> B\n```".repeat(600)),
        )
        assertEquals(
            STREAMING_MARKDOWN_PARSE_MAX_INTERVAL_MS,
            streamingMarkdownParseIntervalMs("**rich text** " + "text ".repeat(12_000)),
        )

        // At 35 tokens/s a growing long output emits many intermediate snapshots,
        // but only the most recent snapshot is parsed at the bounded interval.
        val tokenIntervalMs = 1_000L / 35L
        val outputDurationMs = 3_000L
        val parseIntervalMs = streamingMarkdownParseIntervalMs("**rich text** " + "text ".repeat(12_000))
        val scheduledParses = (tokenIntervalMs..outputDurationMs step tokenIntervalMs)
            .count { it % parseIntervalMs < tokenIntervalMs }
        assertTrue("scheduled=$scheduledParses", scheduledParses <= 3)
    }

    @Test
    fun `rich text work is deferred during a gesture and resumes after it settles`() {
        assertTrue(shouldRunRichTextWork(isScrollInProgress = false))
        assertFalse(shouldRunRichTextWork(isScrollInProgress = true))
        assertFalse(
            shouldReportRichTextLayoutLoading(
                hasParsedContent = true,
                parsedContentMatches = false,
                isScrollInProgress = true,
                parseFailed = false,
            )
        )
        assertTrue(
            shouldReportRichTextLayoutLoading(
                hasParsedContent = true,
                parsedContentMatches = false,
                isScrollInProgress = false,
                parseFailed = false,
            )
        )
        assertTrue(
            shouldReportRichTextLayoutLoading(
                hasParsedContent = false,
                parsedContentMatches = false,
                isScrollInProgress = true,
                parseFailed = false,
            )
        )
    }

    @Test
    fun `export-shaped long rich text streamed at 35 tokens per second pauses parsing during scroll and flushes after tool call`() = runBlocking {
        val exportSample = """
            # AI 交互式渲染系统

            **推荐指数：★★★★★｜发展潜力非常高**

            这是适合在聊天中展示和继续编辑的功能方向，包含 Markdown、GFM 表格、链接和分层列表。

            | 功能领域 | 现有基础 | 后续发展空间 |
            |---|---|---|
            | 消息渲染 | 数十类专业渲染能力 | 交互式应用、动态可视化 |
            | 长期记忆 | 记忆提取、向量检索、会话隔离 | 知识图谱、记忆演化 |
            | 模型接入 | 多供应商、协议适配 | 多模型协同、自动路由 |

            ## 交互式内容

            AI 可以生成图表和长篇说明；用户应当能够在流式输出时继续阅读上方上下文。

            - 实时预览
            - 局部修改
            - 历史版本管理
            - 版本差异对比
            - 一键导出文件

            | 卡片类型 | 交互功能 |
            |---|---|
            | 天气卡片 | 切换日期、查看趋势 |
            | 任务卡片 | 勾选、设置提醒 |
            | GitHub 卡片 | 查看版本、更新记录 |

            ~~~mermaid
            flowchart LR
              User --> Chat
              Chat -->|tool call| Search
              Search -->|tool result| Chat
            ~~~
        """.trimIndent().plus("\n\n").repeat(2)
        val chunks = exportSample.chunked(6)
        val tokenIntervalMs = 1_000L / 35L
        var elapsedMs = 0L
        var nextParseAtMs = 0L
        var streamed = ""
        var parseCount = 0
        var deferredSnapshotsDuringScroll = 0
        var toolCall: UIMessagePart.Tool? = null
        val scrollStart = chunks.size / 3
        val scrollEnd = chunks.size * 2 / 3

        chunks.forEachIndexed { index, token ->
            streamed += token
            if (index == chunks.size / 2) {
                toolCall = UIMessagePart.Tool(
                    toolCallId = "qa-search-1",
                    toolName = "search_web",
                    input = "{\"query\":\"render performance\"}",
                )
            }
            if (index == chunks.size * 3 / 4) {
                toolCall = requireNotNull(toolCall).copy(
                    output = listOf(UIMessagePart.Text("Search completed with three sources.")),
                )
            }

            val scrolling = index in scrollStart until scrollEnd
            if (shouldRunRichTextWork(scrolling) && elapsedMs >= nextParseAtMs) {
                preloadNativeMarkdownFragment(streamed)
                parseCount++
                nextParseAtMs = elapsedMs + streamingMarkdownParseIntervalMs(streamed)
            } else if (scrolling && elapsedMs >= nextParseAtMs) {
                deferredSnapshotsDuringScroll++
            }
            elapsedMs += tokenIntervalMs
            delay(tokenIntervalMs)
        }

        preloadNativeMarkdownFragment(streamed)
        assertTrue("The 35 token/s run should parse streaming snapshots", parseCount > 0)
        assertTrue("The scrolling interval should defer intermediate Markdown snapshots", deferredSnapshotsDuringScroll > 0)
        assertTrue(isMarkdownContentPreloaded(streamed))
        assertTrue(requireNotNull(toolCall).isExecuted)
        assertEquals("qa-search-1", toolCall?.toolCallId)
    }

    @Test
    fun `preloading a table also prepares its markdown cells`() = runBlocking {
        val table = """
            | Warmup header | Second header |
            | --- | --- |
            | Warmup cell alpha | Warmup cell beta |
        """.trimIndent()

        preloadMarkdownContents(listOf(table), maxTotalChars = 16 * 1024)

        assertTrue(isMarkdownContentPreloaded(table))
        assertTrue(isMarkdownContentPreloaded("Warmup header"))
        assertTrue(isMarkdownContentPreloaded("Warmup cell alpha"))
    }
}
