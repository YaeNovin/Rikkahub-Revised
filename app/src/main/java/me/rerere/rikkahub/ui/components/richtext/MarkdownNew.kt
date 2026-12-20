package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.core.graphics.toColorInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.rikkahub.ui.components.table.DataTable
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.theme.JetbrainsMono
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.Document
import org.jsoup.nodes.TextNode

// ---- HTML generation ----

private val flavour by lazy {
    GFMFlavourDescriptor(makeHttpsAutoLinks = true, useSafeLinks = true)
}

private val parser by lazy { MarkdownParser(flavour) }
private val htmlParserLock = Any()
// Match the full-message AST cache. A retained AST must not lose its prepared
// GFM/annotation document after just 24 short messages and flash a new placeholder.
// The separate 1 MiB character budget below still bounds retained content.
private const val MARKDOWN_HTML_CACHE_ENTRIES = 48
private data class MarkdownHtmlCacheKey(val content: String, val renderMode: MarkdownRenderMode)

internal data class HtmlRenderBlock(val html: String, val node: Node)
internal data class HtmlRenderSnapshot(val document: Document, val blocks: List<HtmlRenderBlock>)

/** Reuse only exact rendered HTML, including attributes and resolved reference links.
 * Documents remain immutable after preparation; never reparent old live nodes. */
internal fun htmlRenderSnapshot(document: Document, previous: List<HtmlRenderBlock> = emptyList()): HtmlRenderSnapshot =
    HtmlRenderSnapshot(document, document.body().childNodes().mapIndexed { index, node ->
        val html = node.outerHtml()
        // A detached clone prevents an unchanged paragraph from retaining its
        // old full Document (and every previous streamed document) via parent.
        previous.getOrNull(index)?.takeIf { it.html == html } ?: HtmlRenderBlock(html,
            node.clone().also { if (it.parent() != null) it.remove() })
    })

private val markdownHtmlCache = object : LinkedHashMap<MarkdownHtmlCacheKey, HtmlRenderSnapshot>(
    MARKDOWN_HTML_CACHE_ENTRIES,
    0.75f,
    true,
) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MarkdownHtmlCacheKey, HtmlRenderSnapshot>?): Boolean =
        size > MARKDOWN_HTML_CACHE_ENTRIES
}

private fun cachedMarkdownDocument(content: String, renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD): Document? =
    cachedHtmlSnapshot(content, renderMode)?.document

private fun cachedHtmlSnapshot(content: String, renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD): HtmlRenderSnapshot? =
    synchronized(markdownHtmlCache) { markdownHtmlCache[MarkdownHtmlCacheKey(content, renderMode)] }

internal fun isMarkdownDocumentCached(content: String, renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD): Boolean =
    cachedMarkdownDocument(content, renderMode) != null

internal fun textNodeContent(
    node: TextNode,
    preserveSoftLineBreaks: Boolean,
    dropLeadingBreak: Boolean = false,
): String {
    val text = if (preserveSoftLineBreaks) node.wholeText else node.text()
    if (!preserveSoftLineBreaks || !dropLeadingBreak) return text
    return when {
        text.startsWith("\r\n") -> text.drop(2)
        text.startsWith('\n') || text.startsWith('\r') -> text.drop(1)
        else -> text
    }
}

internal fun preloadMarkdownDocument(content: String, renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD): Document {
    cachedMarkdownDocument(content, renderMode)?.let { return it }
    val document = buildMarkdownDocument(content, renderMode)
    if (renderMode == MarkdownRenderMode.STANDARD) {
        document.select("div[$CANDIDATE_SOURCE]").forEach { element ->
            candidateBlock(element)?.let { preloadNativeMarkdownFragment(prepareCandidateMarkdown(it.markdown)) }
        }
    }
    if (content.length <= 256 * 1024) synchronized(markdownHtmlCache) {
        markdownHtmlCache[MarkdownHtmlCacheKey(content, renderMode)] = htmlRenderSnapshot(document)
        var chars = markdownHtmlCache.keys.sumOf { it.content.length }
        while (chars > 1024 * 1024) {
            val oldest = markdownHtmlCache.keys.first()
            chars -= oldest.content.length
            markdownHtmlCache.remove(oldest)
        }
    }
    return document
}

internal fun buildMarkdownDocument(
    content: String,
    renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD,
): Document = synchronized(htmlParserLock) {
    val preprocessed = preprocessMarkdownContent(content, renderMode)
    val tree = parser.buildMarkdownTreeFromString(preprocessed)
    val unfencedUserBlocks = mutableListOf<String>()
    // The library writes <pre> as raw HTML but passes <code> through its tag
    // renderer. Mark that source node, then pass completion to the block wrapper.
    val html = HtmlGenerator(preprocessed, tree, flavour).generateHtml { node, tag, attributes ->
        if (tag.toString() == "a" && node.type == org.intellij.markdown.MarkdownElementTypes.INLINE_LINK &&
            node.children.any { it.type == org.intellij.markdown.MarkdownElementTypes.AUTOLINK }
        ) {
            val destination = markdownLinkDestination(node, preprocessed)
            // Retain useSafeLinks behaviour for authored schemes. The angle
            // destination fix is limited to web/mail links.
            if (destination.substringBefore(':').lowercase() in setOf("https", "http", "mailto")) {
                attributes.filterNot { it?.startsWith("href=") == true } + "href=\"${org.jsoup.nodes.Entities.escape(destination)}\""
            } else attributes
        } else if (tag.toString() == "li" && node.type == org.intellij.markdown.MarkdownElementTypes.LIST_ITEM) {
            // The generator emits no input for an empty task item, so keep its own state on the list item.
            val task = node.children.firstOrNull { it.type == GFMTokenTypes.CHECK_BOX }
            if (task == null) attributes else {
                val checked = preprocessed.substring(task.startOffset, task.endOffset).trim().equals("[x]", ignoreCase = true)
                attributes + "data-rikka-task=\"$checked\""
            }
        } else if (tag.toString() == "code" &&
            node.type == org.intellij.markdown.MarkdownElementTypes.CODE_FENCE &&
            node.children.none { it.type == org.intellij.markdown.MarkdownTokenTypes.CODE_FENCE_END }
        ) {
            attributes + "data-rikka-complete=\"false\""
        } else if (tag.toString() == "code" && renderMode == MarkdownRenderMode.USER_MESSAGE &&
            node.type == org.intellij.markdown.MarkdownElementTypes.CODE_BLOCK) {
            // Indentation is message layout, not an implicit request for a code panel.
            val index = unfencedUserBlocks.size
            unfencedUserBlocks += preprocessed.substring(node.startOffset, node.endOffset)
            attributes + "data-rikka-user-prose=\"$index\""
        } else {
            attributes
        }
    }
    Jsoup.parse(html).also { document ->
        document.select("pre > code[data-rikka-user-prose]").forEach { code ->
            val original = code.attr("data-rikka-user-prose").toIntOrNull()?.let(unfencedUserBlocks::getOrNull) ?: return@forEach
            code.parent()?.replaceWith(Element("p").text(original))
        }
        // Only the post-parse decorator may create native repository cards.
        document.select("[data-rikka-github-repository]").removeAttr("data-rikka-github-repository")
        document.select("pre > code[data-rikka-complete=false]").forEach { code ->
            code.parent()?.attr("data-rikka-complete", "false")
            code.removeAttr("data-rikka-complete")
        }
    }
}

// ---- Main composable ----

@Composable
fun MarkdownNew(
    content: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    onClickCitation: (String) -> Unit = {},
    renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD,
) {
    val display = LocalSettings.current.displaySetting
    val prose = LocalChatProseDecorationsEnabled.current
    CompositionLocalProvider(LocalChatInlineOptions provides ChatInlineOptions(
        hexSwatches = prose && display.showHexColorSwatches,
        quotedText = prose && display.highlightQuotedText,
    ),
        LocalPreserveSoftLineBreaks provides (renderMode == MarkdownRenderMode.USER_MESSAGE),
        LocalMarkdownRenderMode provides renderMode,
    ) {
        MarkdownNewBody(content, modifier, style, onClickCitation, renderMode)
    }
}

@Composable
private fun MarkdownNewBody(content: String, modifier: Modifier, style: TextStyle, onClickCitation: (String) -> Unit, renderMode: MarkdownRenderMode) {
    var snapshot by remember(renderMode) { mutableStateOf(cachedHtmlSnapshot(content, renderMode)) }
    val latestCitationHandler = rememberUpdatedState(onClickCitation)
    val citationHandler = remember { { target: String -> latestCitationHandler.value(target) } }
    val updatedContent by rememberUpdatedState(content)
    var parseFailed by remember(renderMode) { mutableStateOf(false) }
    var parseRetry by remember(renderMode) { mutableStateOf(0) }
    val streaming = LocalRichTextStreaming.current
    val scrolling = LocalRichTextScrollInProgress.current
    val repositoryCards = LocalGitHubCardsEnabled.current && !LocalRichTextStreaming.current && content.contains("github.com", ignoreCase = true)

    LaunchedEffect(renderMode, parseRetry, repositoryCards, streaming, scrolling) {
        if (!shouldRunRichTextWork(scrolling)) return@LaunchedEffect
        snapshotFlow { updatedContent }
            .distinctUntilChanged()
            .conflate()
            .collect { source ->
                parseFailed = false
                if (streaming && cachedHtmlSnapshot(source, renderMode) == null) {
                    delay(streamingMarkdownParseIntervalMs(source))
                }
                val targetContent = updatedContent
                try {
                    val previous = snapshot?.blocks.orEmpty()
                    snapshot = withContext(RichTextParsingDispatcher) {
                        val document = preloadMarkdownDocument(targetContent, renderMode)
                            .let { if (repositoryCards) withGitHubRepositoryCards(it) else it }
                        htmlRenderSnapshot(document, previous)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (exception: Exception) {
                    me.rerere.rikkahub.data.render.RenderDiagnostics.report("Markdown HTML", "parse", exception.javaClass.simpleName, exception)
                    parseFailed = true
                }
            }
    }

    // Mount bounded groups on successive real frames; a long response may
    // contain thousands of Text layouts. Completed blocks retain identity.
    val blocks = snapshot?.blocks.orEmpty()
    var mounted by remember { mutableStateOf(16) }
    LaunchedEffect(blocks) {
        while (mounted < blocks.size) {
            withFrameNanos { }
            mounted = (mounted + 32).coerceAtMost(blocks.size)
        }
    }
    ProvideTextStyle(style) {
        val parsedDocument = snapshot?.document
        val loading = !parseFailed && (parsedDocument == null || mounted < blocks.size)
        ReportRichTextLayoutLoading(loading)
        me.rerere.rikkahub.ui.components.ui.AwaitExportRender(loading)
        if (parseFailed) {
            Column(modifier) {
                Text("HTML 内容解析失败，可重试或查看原始消息。")
                androidx.compose.material3.TextButton(onClick = { parseRetry++ }) { Text("重试") }
            }
        } else if (parsedDocument == null) {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(markdownLoadingPlaceholderHeightDp(content).dp)
                    .padding(start = 4.dp)
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.12f)),
            )
        } else {
            Column(modifier = modifier.padding(start = 4.dp)) {
                blocks.take(mounted).forEachIndexed { index, block ->
                    key(index) {
                        HtmlBodyNode(node = block.node, onClickCitation = citationHandler, hasNextBlock = index < blocks.lastIndex)
                    }
                }
            }
        }
    }
}

// ---- Node dispatching ----

@Composable
private fun HtmlStyledElement(
    element: Element,
    content: @Composable () -> Unit,
) {
    val baseTextStyle = LocalTextStyle.current
    val density = LocalDensity.current
    val elementStyle = remember(element.attr("style"), density, baseTextStyle) {
        element.attr("style").takeIf { it.isNotBlank() }?.let {
            parseBlockTextStyle(
                style = it,
                density = density,
                baseTextStyle = baseTextStyle,
            )
        }
    }

    if (elementStyle != null) {
        ProvideTextStyle(baseTextStyle.merge(elementStyle), content)
    } else {
        content()
    }
}

@Composable
private fun HtmlBodyNode(node: Node, onClickCitation: (String) -> Unit, hasNextBlock: Boolean = false) {
    when (node) {
        is Element -> HtmlBlockElement(element = node, onClickCitation = onClickCitation, hasNextBlock = hasNextBlock)
        is TextNode -> {
            val text = textNodeContent(node, LocalPreserveSoftLineBreaks.current).trim()
            if (text.isNotEmpty()) LinkText(text = AnnotatedString(text))
        }
    }
}

@Composable
private fun HtmlBlockElement(
    element: Element,
    onClickCitation: (String) -> Unit,
    listLevel: Int = 0,
    hasNextBlock: Boolean = false,
) {
    if (element.hasAttr(ACADEMIC_SOURCE) || element.hasClass("math")) {
        AcademicProse(listOf(element), onClickCitation = onClickCitation)
        return
    }
    if (LocalGitHubCardsEnabled.current && element.gitHubCardName() != null) {
        GitHubRepositoryCard(me.rerere.rikkahub.data.github.GitHubRepositoryUrl.url(requireNotNull(element.gitHubCardName())), linkLabel = element.text())
        return
    }
    rawSvgSource(element)?.let { svg ->
        HighlightCodeBlock(svg.source, svg.language, Modifier.fillMaxWidth(), completeCodeBlock = svg.complete)
        return
    }
    when (element.tagName().lowercase()) {
        "svg" -> HighlightCodeBlock(element.outerHtml(), "svg", Modifier.fillMaxWidth())
        "p" -> HtmlParagraph(
            element = element,
            onClickCitation = onClickCitation,
            modifier = if (hasNextBlock || element.nextElementSibling() != null)
                Modifier.padding(bottom = markdownParagraphSpacing())
            else Modifier,
        )

        "h1", "h2", "h3", "h4", "h5", "h6" -> HtmlHeading(
            element = element,
            onClickCitation = onClickCitation,
        )

        "ul" -> HtmlList(
            element = element,
            ordered = false,
            onClickCitation = onClickCitation,
            level = listLevel,
        )

        "ol" -> HtmlList(
            element = element,
            ordered = true,
            onClickCitation = onClickCitation,
            level = listLevel,
        )

        "pre" -> HtmlCodeBlock(element = element)

        "blockquote" -> HtmlStyledElement(element = element) {
            HtmlBlockquote(element = element, onClickCitation = onClickCitation)
        }

        "table" -> HtmlStyledElement(element = element) {
            HtmlTable(element = element, onClickCitation = onClickCitation)
        }

        "hr" -> HorizontalDivider(
            modifier = Modifier.padding(vertical = 16.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
            thickness = 0.5.dp,
        )

        "img" -> {
            val src = element.attr("src")
            val alt = element.attr("alt")
            if (src.isNotEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ZoomableAsyncImage(
                        model = src,
                        contentDescription = alt.takeIf { it.isNotEmpty() },
                        respectIntrinsicSize = true,
                        requestedWidthDp = htmlImageDimension(element.attr("width")),
                        requestedHeightDp = htmlImageDimension(element.attr("height")),
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .heightIn(max = 280.dp),
                    )
                }
            }
        }

        "span" -> {
            // Block-level math span emitted directly into body
            if (element.hasClass("math") && element.attr("inline") != "true") {
                HtmlMathBlock(formula = element.text())
            } else {
                HtmlInlineGroup(nodes = listOf(element), onClickCitation = onClickCitation)
            }
        }

        "a" -> if (element.select("img").isNotEmpty()) {
            HtmlInlineAsComposable(element, onClickCitation)
        } else HtmlInlineGroup(nodes = listOf(element), onClickCitation = onClickCitation)

        "details" -> HtmlStyledElement(element = element) {
            HtmlDetails(element = element, onClickCitation = onClickCitation)
        }

        "progress" -> HtmlProgress(element = element)

        "div" -> HtmlStyledElement(element = element) {
            val candidates = remember(element.outerHtml()) { candidateBlock(element) }
            if (candidates != null && LocalMarkdownRenderMode.current == MarkdownRenderMode.STANDARD) {
                CandidateDetails(candidates, onClickCitation)
            } else if (LocalMarkdownRenderMode.current == MarkdownRenderMode.USER_MESSAGE) {
                MarkdownBlock(
                    content = element.html(),
                    modifier = Modifier.fillMaxWidth(),
                    onClickCitation = onClickCitation,
                    renderMode = MarkdownRenderMode.USER_MESSAGE,
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    element.childNodes().fastForEach { HtmlBodyNode(it, onClickCitation) }
                }
            }
        }

        else -> HtmlStyledElement(element = element) {
            // Generic fallback: recurse into children
            element.childNodes().forEach { HtmlBodyNode(it, onClickCitation) }
        }
    }
}

// ---- Block renderers ----

@Composable
private fun HtmlParagraph(
    element: Element,
    onClickCitation: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val baseTextStyle = LocalTextStyle.current
    val density = LocalDensity.current
    val paragraphStyle = remember(element.attr("style"), density, baseTextStyle) {
        element.attr("style").takeIf { it.isNotBlank() }?.let {
            parseBlockTextStyle(
                style = it,
                density = density,
                baseTextStyle = baseTextStyle,
            )
        }
    }

    if (paragraphStyle != null) {
        ProvideTextStyle(baseTextStyle.merge(paragraphStyle)) {
            HtmlParagraphContent(element = element, onClickCitation = onClickCitation, density = density, modifier = modifier)
        }
    } else {
        HtmlParagraphContent(element = element, onClickCitation = onClickCitation, density = density, modifier = modifier)
    }
}

@Composable
private fun HtmlParagraphContent(
    element: Element,
    onClickCitation: (String) -> Unit,
    density: Density,
    modifier: Modifier = Modifier,
) {
    val hasImages = element.select("img").isNotEmpty()
    if (!hasImages && !element.containsGitHubCard() && hasAcademicProse(element)) {
        AcademicProse(element.childNodes(), modifier, onClickCitation)
        return
    }
    if (LocalGitHubCardsEnabled.current && element.containsGitHubCard()) {
        HtmlInlineGroup(element.childNodes(), onClickCitation, modifier)
        return
    }
    // A span.math with inline != "true" is a block math element
    val hasBlockMath = element.select("span.math").any { it.attr("inline") != "true" }

    if (hasImages && !hasBlockMath) {
        HtmlInlineGroup(element.childNodes(), onClickCitation, modifier)
        return
    }

    if (hasImages || hasBlockMath) {
        // Mixed block content: render children individually in a FlowRow
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            element.childNodes().fastForEach { child ->
                HtmlInlineAsComposable(node = child, onClickCitation = onClickCitation)
            }
        }
        return
    }

    val enableLatexRendering = LocalSettings.current.displaySetting.enableLatexRendering
    val colorScheme = MaterialTheme.colorScheme
    val textStyle = LocalTextStyle.current.let { it.merge(color = it.color.takeUnless { color -> color == Color.Unspecified } ?: LocalContentColor.current) }
    val preserveSoftLineBreaks = LocalPreserveSoftLineBreaks.current

    val (annotatedString, inlineContents) = remember(
        element.outerHtml(),
        enableLatexRendering,
        colorScheme,
        density,
        textStyle,
        onClickCitation,
        preserveSoftLineBreaks,
    ) {
        val contents = mutableMapOf<String, InlineTextContent>()
        val text = buildAnnotatedString {
            appendHtmlInlineNodes(
                nodes = element.childNodes(),
                colorScheme = colorScheme,
                inlineContents = contents,
                density = density,
                style = textStyle,
                enableLatexRendering = enableLatexRendering,
                onClickCitation = onClickCitation,
                preserveSoftLineBreaks = preserveSoftLineBreaks,
            )
        }
        text to contents
    }

    LinkText(
        text = annotatedString,
        inlineContent = inlineContents,
        softWrap = true,
        overflow = TextOverflow.Visible,
        modifier = modifier.fillMaxWidth(),
        style = textStyle,
    )
}

@Composable
private fun HtmlHeading(element: Element, onClickCitation: (String) -> Unit) {
    val level = element.tagName().removePrefix("h").toIntOrNull() ?: 1
    val headingStyle = HeaderStyle.fromLevel(
        level = level,
        fontSizeRatio = LocalSettings.current.displaySetting.fontSizeRatio,
    )
    val verticalPadding = HeaderStyle.verticalPadding(level)
    ProvideTextStyle(LocalTextStyle.current.merge(headingStyle)) {
        Box(modifier = Modifier.padding(vertical = verticalPadding)) {
            HtmlParagraph(element = element, onClickCitation = onClickCitation)
        }
    }
}

@Composable
private fun HtmlList(
    element: Element,
    ordered: Boolean,
    onClickCitation: (String) -> Unit,
    level: Int,
) {
    HtmlStyledElement(element = element) {
        Column(modifier = Modifier.padding(start = (level * 8).dp, top = 4.dp, bottom = 4.dp)) {
            val bulletBase = when (level % 3) {
                0 -> "•"; 1 -> "◦"; else -> "▪"
            }
            var orderedIndex = orderedListStart(element)
            element.children().fastForEach { item ->
                if (item.tagName().lowercase() == "li") {
                    val bullet = if (ordered) "${orderedIndex++}. " else "$bulletBase "
                    HtmlListItem(
                        item = item,
                        bulletText = bullet,
                        onClickCitation = onClickCitation,
                        level = level,
                    )
                }
            }
        }
    }
}

internal fun orderedListStart(element: Element): Int =
    element.attr("start").toIntOrNull()?.coerceAtLeast(1) ?: 1

@Composable
private fun HtmlListItem(
    item: Element,
    bulletText: String,
    onClickCitation: (String) -> Unit,
    level: Int,
) {
    val isTaskItem = item.hasClass("task-list-item")
    val checkboxInput = item.children().firstNotNullOfOrNull { child ->
        when {
            child.`is`("input[type=checkbox]") -> child
            child.normalName() == "p" -> child.children().firstOrNull { it.`is`("input[type=checkbox]") }
            else -> null
        }
    }

    HtmlStyledElement(element = item) {
        Column {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                if (isTaskItem) {
                    val checked = item.attr("data-rikka-task").toBooleanStrictOrNull()
                        ?: (checkboxInput?.hasAttr("checked") == true)
                    MarkdownTaskMarker(checked)
                } else {
                    Text(
                        text = bulletText,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.alignByBaseline(),
                    )
                }

                // Item inline content (excluding nested lists and the checkbox input)
                Column(modifier = Modifier.weight(1f)) {
                    val directContentNodes = item.childNodes().filter { node ->
                        !(node is Element &&
                            (node.tagName().lowercase() in listOf("ul", "ol") ||
                                (node.tagName().lowercase() == "input" && node.attr("type") == "checkbox")))
                    }
                    // Group consecutive inline nodes and render as a single paragraph
                    val blockTags = setOf("p", "div", "pre", "table", "blockquote", "svg")
                    val groups = mutableListOf<MutableList<Node>>()
                    directContentNodes.fastForEach { node ->
                        if (node is Element && node.tagName().lowercase() in blockTags) {
                            groups.add(mutableListOf(node))
                        } else {
                            val last = groups.lastOrNull()
                            if (last != null && last.none {
                                    it is Element && it.tagName().lowercase() in blockTags
                                }) {
                                last.add(node)
                            } else {
                                groups.add(mutableListOf(node))
                            }
                        }
                    }
                    groups.fastForEach { group ->
                        val first = group.firstOrNull()
                        if (first is Element && first.tagName().lowercase() in blockTags) {
                            HtmlBlockElement(element = first, onClickCitation = onClickCitation)
                        } else {
                            HtmlInlineGroup(nodes = group, onClickCitation = onClickCitation)
                        }
                    }
                }
            }

            // Nested lists
            item.children().fastForEach { child ->
                val tag = child.tagName().lowercase()
                if (tag == "ul" || tag == "ol") {
                    HtmlList(
                        element = child,
                        ordered = tag == "ol",
                        onClickCitation = onClickCitation,
                        level = level + 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HtmlCodeBlock(element: Element) {
    val codeElement = element.selectFirst("code")
    val language = codeElement?.classNames()
        ?.find { it.startsWith("language-") }
        ?.removePrefix("language-")
        ?: "plaintext"
    val code = rawHtmlSource(element) ?: codeElement?.wholeText()?.trimEnd('\n') ?: element.wholeText().trimEnd('\n')

    HighlightCodeBlock(
        code = code,
        language = language,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        completeCodeBlock = element.attr("data-rikka-complete") != "false",
    )
}

@Composable
private fun HtmlBlockquote(element: Element, onClickCitation: (String) -> Unit) {
    val callout = remember(element.outerHtml()) { htmlCallout(element) }
    if (callout != null) {
        val richContent = richContentColors()
        val title = callout.title.lowercase().replaceFirstChar { it.uppercase() }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            color = richContent.toolbar,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, richContent.border),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                callout.body.forEach { HtmlBodyNode(it, onClickCitation) }
            }
        }
        return
    }
    ProvideTextStyle(LocalTextStyle.current.copy(fontStyle = FontStyle.Italic)) {
        val richContent = richContentColors()
        Column(
            modifier = Modifier
                .drawWithContent {
                    drawRect(color = richContent.quoteContainer, size = size)
                    drawRect(
                        color = richContent.border,
                        size = Size(3.dp.toPx(), size.height),
                    )
                    drawContent()
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            element.childNodes().fastForEach { HtmlBodyNode(it, onClickCitation) }
        }
    }
}

@Composable
private fun HtmlMathBlock(formula: String) {
    val enableLatexRendering = LocalSettings.current.displaySetting.enableLatexRendering
    if (enableLatexRendering) {
        MathBlock(
            latex = formula,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
    } else {
        Text(
            text = formula,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun HtmlTable(element: Element, onClickCitation: (String) -> Unit) {
    val headerElements = element.select("thead tr th")
    val firstBodyCells = element.select("tbody tr:first-child td")
    val columnCount = headerElements.size.takeIf { it > 0 }
        ?: firstBodyCells.size
    if (columnCount == 0) return

    val headers = List(columnCount) { col ->
        @Composable {
            if (col < headerElements.size) {
                HtmlStyledElement(element = headerElements[col]) {
                    HtmlInlineGroup(
                        nodes = headerElements[col].childNodes(),
                        onClickCitation = onClickCitation,
                    )
                }
            }
        }
    }

    val bodyRows = element.select("tbody tr")
    val rows = bodyRows.map { tr ->
        val cellElements = tr.select("td")
        List(columnCount) { col ->
            @Composable {
                if (col < cellElements.size) {
                    HtmlStyledElement(element = cellElements[col]) {
                        HtmlInlineGroup(
                            nodes = cellElements[col].childNodes(),
                            onClickCitation = onClickCitation,
                        )
                    }
                }
            }
        }
    }

    val richContent = richContentColors()
    val columnAlignments = List(columnCount) { column ->
        htmlTableCellAlignment(headerElements.getOrNull(column) ?: firstBodyCells.getOrNull(column))
    }
    DataTable(
        headers = headers,
        rows = rows,
        modifier = Modifier
            .padding(vertical = 8.dp)
            .background(richContent.container, MaterialTheme.shapes.medium)
            .border(BorderStroke(1.dp, richContent.border), MaterialTheme.shapes.medium),
        cellBorder = BorderStroke(0.5.dp, richContent.cellBorder),
        headerBackground = richContent.toolbar,
        outerBorder = null,
        shape = MaterialTheme.shapes.medium,
        columnMinWidths = List(columnCount) { 80.dp },
        columnMaxWidths = List(columnCount) { 240.dp },
        columnTextAlignments = List(columnCount) { column ->
            val header = headerElements.getOrNull(column)
            val align = header?.attr("align").orEmpty().ifBlank {
                header?.attr("style").orEmpty().substringAfter("text-align:", "").substringBefore(';').trim()
            }
            markdownTableAlignment(align)
        },
        zebraStriping = true,
        alternateRowBackground = richContent.toolbar.copy(alpha = .22f),
        columnAlignments = columnAlignments,
    )
}

private fun htmlTableCellAlignment(element: Element?): Alignment {
    val attribute = element?.attr("align").orEmpty().trim().lowercase()
    val css = element?.attr("style").orEmpty()
    val cssAlignment = Regex("(?:^|;)\\s*text-align\\s*:\\s*([a-z-]+)", RegexOption.IGNORE_CASE)
        .find(css)
        ?.groupValues
        ?.get(1)
        ?.lowercase()
    return when (cssAlignment ?: attribute) {
        "center" -> Alignment.Center
        "right", "end" -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }
}

@Composable
private fun HtmlDetails(element: Element, onClickCitation: (String) -> Unit) {
    // Delegate to the existing SimpleHtmlBlock details renderer via a mini-document
    val summaryElement = element.children().find { it.tagName().lowercase() == "summary" }
    val summaryText = summaryElement?.text() ?: "Details"

    var expanded by remember { mutableStateOf(element.hasAttr("open")) }

    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = if (expanded) "▼ " else "▶ ")
            Text(text = summaryText, fontWeight = FontWeight.Medium)
        }
        if (expanded) {
            Column(modifier = Modifier.padding(start = 16.dp)) {
                element.childNodes().fastForEach { child ->
                    if (!(child is Element && child.tagName().lowercase() == "summary")) {
                        HtmlBodyNode(child, onClickCitation)
                    }
                }
            }
        }
    }
}

@Composable
private fun HtmlProgress(element: Element) {
    val value = element.attr("value").toFloatOrNull() ?: 0f
    val max = element.attr("max").toFloatOrNull()?.takeIf { it > 0 } ?: 100f
    val progress = (value / max).coerceIn(0f, 1f)

    val style = element.attr("style")
    val widthValue = parseCssDeclarations(style)["width"] ?: element.attr("width")

    val widthModifier = when {
        widthValue.endsWith("%") -> widthValue.removeSuffix("%").toFloatOrNull()
            ?.let { Modifier.fillMaxWidth(it / 100f) } ?: Modifier.fillMaxWidth()
        widthValue.endsWith("px") -> widthValue.removeSuffix("px").toIntOrNull()
            ?.let { Modifier.width(it.dp) } ?: Modifier.fillMaxWidth()
        widthValue.isNotEmpty() -> widthValue.toIntOrNull()
            ?.let { Modifier.width(it.dp) } ?: Modifier.fillMaxWidth()
        else -> Modifier.fillMaxWidth()
    }

    androidx.compose.material3.LinearProgressIndicator(
        progress = { progress },
        modifier = widthModifier.padding(vertical = 4.dp),
    )
}

// ---- Inline group rendering (for list items with mixed inline nodes) ----

/**
 * Renders a list of inline Jsoup nodes as a single Text composable with AnnotatedString.
 * This prevents inline siblings (e.g. <strong>A</strong>和<strong>B</strong>) from being
 * rendered on separate lines.
 */
@Composable
internal fun HtmlInlineGroup(nodes: List<Node>, onClickCitation: (String) -> Unit, modifier: Modifier = Modifier) {
    val academic = LocalNativeAcademicContext.current
    if (academic == null && nodes.any { it is Element && hasAcademicProse(it) } && nodes.none { it.containsInlineImage() || it.containsGitHubCard() }) {
        AcademicProse(nodes, modifier, onClickCitation)
        return
    }
    if (LocalGitHubCardsEnabled.current && nodes.any { it.containsGitHubCard() }) {
        val runs = remember(nodes) { gitHubInlineRuns(nodes) }
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            runs.forEach { run -> when (run) {
                is GitHubInlineRun.Content -> HtmlInlineGroup(run.nodes, onClickCitation)
                is GitHubInlineRun.Card -> GitHubRepositoryCard(me.rerere.rikkahub.data.github.GitHubRepositoryUrl.url(run.fullName), linkLabel = run.label)
            } }
        }
        return
    }
    if (nodes.any { it.containsInlineImage() }) {
        val runs = remember(nodes) { htmlImageRuns(nodes) }
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            runs.forEach { run ->
                when (run) {
                    is HtmlImageRun.Text -> HtmlInlineGroup(run.nodes, onClickCitation)
                    is HtmlImageRun.Image -> ZoomableAsyncImage(
                        model = run.element.attr("src"),
                        contentDescription = run.element.attr("alt").ifBlank { null },
                        linkUrl = run.link,
                        respectIntrinsicSize = true,
                        requestedWidthDp = htmlImageDimension(run.element.attr("width")),
                        requestedHeightDp = htmlImageDimension(run.element.attr("height")),
                        modifier = Modifier.widthIn(max = 360.dp).heightIn(max = 280.dp),
                    )
                }
            }
        }
        return
    }
    val enableLatexRendering = LocalSettings.current.displaySetting.enableLatexRendering
    val colorScheme = MaterialTheme.colorScheme
    val textStyle = LocalTextStyle.current.let { it.merge(color = it.color.takeUnless { color -> color == Color.Unspecified } ?: LocalContentColor.current) }
    val density = LocalDensity.current
    val preserveSoftLineBreaks = LocalPreserveSoftLineBreaks.current

    val key = remember(nodes) { nodes.joinToString("") { if (it is Element) it.outerHtml() else it.toString() } }
    val (annotatedString, inlineContents) = remember(
        key,
        academic,
        enableLatexRendering,
        colorScheme,
        density,
        textStyle,
        onClickCitation,
        preserveSoftLineBreaks,
    ) {
        val contents = mutableMapOf<String, InlineTextContent>()
        val text = buildAnnotatedString {
            appendHtmlInlineNodes(
                nodes = nodes,
                colorScheme = colorScheme,
                inlineContents = contents,
                density = density,
                style = textStyle,
                enableLatexRendering = enableLatexRendering,
                onClickCitation = onClickCitation,
                preserveSoftLineBreaks = preserveSoftLineBreaks,
                academic = academic,
            )
        }
        text to contents
    }

    if (annotatedString.isNotEmpty()) {
        LinkText(text = annotatedString, inlineContent = inlineContents, modifier = modifier)
    }
}

// ---- Inline-as-Composable rendering (for FlowRow mixed content) ----

/**
 * Renders an individual Jsoup node as a standalone Composable.
 * Used inside FlowRow for paragraphs that mix images, math, and text.
 */
@Composable
private fun HtmlInlineAsComposable(node: Node, onClickCitation: (String) -> Unit) {
    if (node is Element && hasAcademicProse(node) && !node.containsInlineImage()) {
        AcademicProse(listOf(node), onClickCitation = onClickCitation)
        return
    }
    if (LocalGitHubCardsEnabled.current && node.containsGitHubCard()) {
        HtmlInlineGroup(listOf(node), onClickCitation)
        return
    }
    if (node.containsInlineImage()) {
        HtmlInlineGroup(listOf(node), onClickCitation)
        return
    }
    when (node) {
        is TextNode -> {
            val text = textNodeContent(node, LocalPreserveSoftLineBreaks.current)
            if (text.isNotEmpty()) LinkText(text = AnnotatedString(text))
        }

        is Element -> {
            val tag = node.tagName().lowercase()
            when {
                tag == "span" && node.hasClass("math") && node.attr("inline") != "true" -> {
                    HtmlMathBlock(formula = node.text())
                }

                tag == "br" -> {
                    // This branch is used for mixed image/math FlowRows, where the surrounding
                    // inline builder is unavailable to synthesize the break.
                    Text(text = "\n")
                }

                else -> {
                    // Render as an inline text segment
                    val colorScheme = MaterialTheme.colorScheme
                    val textStyle = LocalTextStyle.current.let { it.merge(color = it.color.takeUnless { color -> color == Color.Unspecified } ?: LocalContentColor.current) }
                    val density = LocalDensity.current
                    val enableLatexRendering = LocalSettings.current.displaySetting.enableLatexRendering
                    val preserveSoftLineBreaks = LocalPreserveSoftLineBreaks.current
                    val (annotated, inlineContents) = remember(
                        node.outerHtml(),
                        enableLatexRendering,
                        colorScheme,
                        density,
                        textStyle,
                        onClickCitation,
                        preserveSoftLineBreaks,
                    ) {
                        val contents = mutableMapOf<String, InlineTextContent>()
                        val text = buildAnnotatedString {
                            appendHtmlInlineElement(
                                element = node,
                                colorScheme = colorScheme,
                                inlineContents = contents,
                                density = density,
                                style = textStyle,
                                enableLatexRendering = enableLatexRendering,
                                onClickCitation = onClickCitation,
                                preserveSoftLineBreaks = preserveSoftLineBreaks,
                            )
                        }
                        text to contents
                    }
                    LinkText(text = annotated, inlineContent = inlineContents)
                }
            }
        }
    }
}

// ---- Inline AnnotatedString building ----

internal fun AnnotatedString.Builder.appendHtmlInlineNode(
    node: Node,
    colorScheme: androidx.compose.material3.ColorScheme,
    inlineContents: MutableMap<String, InlineTextContent>,
    density: Density,
    style: TextStyle,
    enableLatexRendering: Boolean,
    onClickCitation: (String) -> Unit,
    preserveSoftLineBreaks: Boolean,
    dropLeadingBreak: Boolean = false,
    academic: NativeAcademicContext? = null,
) {
    when (node) {
        is TextNode -> append(textNodeContent(node, preserveSoftLineBreaks, dropLeadingBreak))
        is Element -> appendHtmlInlineElement(
            element = node,
            colorScheme = colorScheme,
            inlineContents = inlineContents,
            density = density,
            style = style,
            enableLatexRendering = enableLatexRendering,
            onClickCitation = onClickCitation,
            preserveSoftLineBreaks = preserveSoftLineBreaks,
            academic = academic,
        )
    }
}

private fun AnnotatedString.Builder.appendHtmlInlineNodes(
    nodes: List<Node>,
    colorScheme: androidx.compose.material3.ColorScheme,
    inlineContents: MutableMap<String, InlineTextContent>,
    density: Density,
    style: TextStyle,
    enableLatexRendering: Boolean,
    onClickCitation: (String) -> Unit,
    preserveSoftLineBreaks: Boolean,
    academic: NativeAcademicContext? = null,
) {
    var previousWasBreak = false
    nodes.fastForEach { node ->
        appendHtmlInlineNode(
            node = node,
            colorScheme = colorScheme,
            inlineContents = inlineContents,
            density = density,
            style = style,
            enableLatexRendering = enableLatexRendering,
            onClickCitation = onClickCitation,
            preserveSoftLineBreaks = preserveSoftLineBreaks,
            dropLeadingBreak = previousWasBreak,
            academic = academic,
        )
        previousWasBreak = node is Element && node.tagName().equals("br", ignoreCase = true)
    }
}

private fun AnnotatedString.Builder.appendHtmlInlineElement(
    element: Element,
    colorScheme: androidx.compose.material3.ColorScheme,
    inlineContents: MutableMap<String, InlineTextContent>,
    density: Density,
    style: TextStyle,
    enableLatexRendering: Boolean,
    onClickCitation: (String) -> Unit,
    preserveSoftLineBreaks: Boolean,
    academic: NativeAcademicContext? = null,
) {
    val cssStyle = element.attr("style").takeIf { it.isNotBlank() }?.let {
        parseInlineSpanStyle(
            style = it,
            density = density,
            baseFontSize = style.fontSize,
        )
    }

    fun recurseChildren(el: Element, inheritedStyle: TextStyle = style) {
        appendHtmlInlineNodes(
            nodes = el.childNodes(),
            colorScheme = colorScheme,
            inlineContents = inlineContents,
            density = density,
            style = inheritedStyle,
            enableLatexRendering = enableLatexRendering,
            onClickCitation = onClickCitation,
            preserveSoftLineBreaks = preserveSoftLineBreaks,
            academic = academic,
        )
    }

    fun appendStyledChildren(spanStyle: SpanStyle) = withStyle(spanStyle) {
        recurseChildren(element, style.merge(spanStyle.asTextStyle()))
    }

    fun appendElementChildren(tagStyle: SpanStyle = SpanStyle()) {
        val elementStyle = tagStyle.merge(cssStyle ?: SpanStyle())
        if (elementStyle == SpanStyle()) {
            recurseChildren(element)
        } else {
            appendStyledChildren(elementStyle)
        }
    }

    when (element.tagName().lowercase()) {
        "ruby" -> if (academic != null) academic.appendRuby(this, element, inlineContents, density, style) else recurseChildren(element)

        "rt", "rp" -> Unit

        "b", "strong" -> appendElementChildren(SpanStyle(fontWeight = FontWeight.Bold))

        "i", "em" -> appendElementChildren(SpanStyle(fontStyle = FontStyle.Italic))

        "del", "s", "strike" -> appendElementChildren(SpanStyle(textDecoration = TextDecoration.LineThrough))

        "u" -> appendElementChildren(SpanStyle(textDecoration = TextDecoration.Underline))

        "sup" -> appendElementChildren(
            SpanStyle(fontSize = 0.75.em, baselineShift = BaselineShift.Superscript),
        )

        "sub" -> appendElementChildren(
            SpanStyle(fontSize = 0.75.em, baselineShift = BaselineShift.Subscript),
        )

        "mark" -> appendElementChildren(
            SpanStyle(
                color = colorScheme.onTertiaryContainer,
                background = colorScheme.tertiaryContainer,
            ),
        )

        "code", "samp" -> withStyle(
            SpanStyle(
                fontFamily = JetbrainsMono,
                fontSize = 0.9.em,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSecondaryContainer,
                background = colorScheme.secondaryContainer.copy(alpha = 1f),
            ).merge(cssStyle ?: SpanStyle())
        ) {
            withChatLiteral {
                append(' ')
                append(element.wholeText())
                append(' ')
            }
        }

        "kbd" -> withStyle(
            SpanStyle(
                fontFamily = JetbrainsMono,
                fontSize = 0.88.em,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSecondaryContainer,
                background = colorScheme.secondaryContainer,
            ).merge(cssStyle ?: SpanStyle())
        ) {
            withChatLiteral { append(" "); recurseChildren(element, style); append(" ") }
        }

        "a" -> {
            val href = element.attr("href")
            val text = element.text()
            val citations = markdownCitations(text, href)
            when {
                citations.isNotEmpty() -> citations.forEach { appendCitationBadge(it, inlineContents, colorScheme, onClickCitation) }

                href.isNotEmpty() -> {
                    val linkStyle = SpanStyle(
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    ).merge(cssStyle ?: SpanStyle())
                    withLink(LinkAnnotation.Url(href)) {
                        withStyle(linkStyle) {
                            recurseChildren(element, style.merge(linkStyle.asTextStyle()))
                        }
                    }
                }

                else -> appendElementChildren()
            }
        }

        "span" -> {
            if (element.hasAttr("data-font")) {
                val localFont = localFontForElement(element)
                if (localFont == null) recurseChildren(element)
                else {
                    val marker = pushStringAnnotation(LOCAL_FONT_TAG, localFont.id)
                    val language = element.localFontLanguage()?.let { pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, it) }
                    recurseChildren(element)
                    if (language != null) pop(language)
                    pop(marker)
                }
            } else if (element.hasClass("ipa")) {
                if (academic != null) academic.appendIpa(this, element, inlineContents, density, style)
                else withStyle(SpanStyle(fontFamily = FontFamily.Serif)) { withChatLiteral { append(element.wholeText()) } }
            } else if (element.hasClass("user-del")) {
                appendElementChildren(SpanStyle(textDecoration = TextDecoration.LineThrough))
            } else if (element.hasClass("prose-math") || element.hasClass("math") && element.attr("inline") == "true") {
                val formula = element.text()
                if (enableLatexRendering) {
                    val fontSizePx = with(density) { style.fontSize.toPx() }
                    val drawable = getLatexDrawable(formula, fontSizePx, style.color.toArgb(), 0)
                        ?.takeIf { it.bounds.width() > 0 && it.bounds.height() > 0 }
                    if (drawable != null) {
                        val key = "latex:${inlineContents.size}"
                        appendInlineContent(key, "[Latex]")
                        inlineContents[key] = mathInlineContent(drawable, density, fontSizePx, academic?.maximumWidth)
                    } else {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.95.em)) {
                            withChatLiteral { append(academicMathSource(element) ?: formula) }
                        }
                    }
                } else {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.95.em)) {
                        withChatLiteral { append(formula) }
                    }
                }
            } else {
                appendElementChildren()
            }
        }

        "font" -> {
            val inlineStyle = buildFontTagStyle(
                element = element,
                density = density,
                baseFontSize = style.fontSize,
            )
            if (inlineStyle != null) {
                appendStyledChildren(inlineStyle)
            } else {
                appendElementChildren()
            }
        }

        "br" -> append("\n")

        else -> appendElementChildren()
    }
}

private fun SpanStyle.asTextStyle(): TextStyle {
    return TextStyle(
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        background = background,
        textDecoration = textDecoration,
    )
}

private fun buildFontTagStyle(
    element: Element,
    density: Density,
    baseFontSize: TextUnit,
): SpanStyle? {
    val color = element.attr("color").takeIf { it.isNotBlank() }?.let(::parseColor)
    val styleAttr = element.attr("style").takeIf { it.isNotBlank() }?.let {
        parseInlineSpanStyle(
            style = it,
            density = density,
            baseFontSize = baseFontSize,
        )
    }
    val sizeAttr = element.attr("size").takeIf { it.isNotBlank() }?.let {
        parseLegacyFontSize(
            fontSize = it,
            density = density,
            baseFontSize = baseFontSize,
        )
    }

    var resolvedStyle = styleAttr ?: SpanStyle()
    color?.let { resolvedStyle = resolvedStyle.merge(SpanStyle(color = it)) }
    sizeAttr?.let { resolvedStyle = resolvedStyle.merge(SpanStyle(fontSize = it)) }

    return resolvedStyle.takeIf {
        color != null || styleAttr != null || sizeAttr != null
    }
}

private fun parseInlineSpanStyle(
    style: String,
    density: Density,
    baseFontSize: TextUnit,
): SpanStyle? {
    val properties = parseCssDeclarations(style)

    var hasStyle = false
    var spanStyle = SpanStyle()

    properties["color"]?.let { value ->
        parseColor(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(color = it))
            hasStyle = true
        }
    }

    properties["background-color"]?.let { value ->
        parseColor(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(background = it))
            hasStyle = true
        }
    }

    properties["font-weight"]?.let { value ->
        parseFontWeight(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(fontWeight = it))
            hasStyle = true
        }
    }

    properties["font-style"]?.let { value ->
        parseFontStyle(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(fontStyle = it))
            hasStyle = true
        }
    }

    properties["font-family"]?.let { value ->
        parseFontFamily(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(fontFamily = it))
            hasStyle = true
        }
    }

    properties["font-size"]?.let { value ->
        parseFontSize(
            fontSize = value,
            density = density,
            baseFontSize = baseFontSize,
        )?.let {
            spanStyle = spanStyle.merge(SpanStyle(fontSize = it))
            hasStyle = true
        }
    }

    properties["letter-spacing"]?.let { value ->
        parseSpacing(
            spacing = value,
            density = density,
            baseFontSize = baseFontSize,
        )?.let {
            spanStyle = spanStyle.merge(SpanStyle(letterSpacing = it))
            hasStyle = true
        }
    }

    properties["text-decoration"]?.let { value ->
        parseTextDecoration(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(textDecoration = it))
            hasStyle = true
        }
    }

    val backgroundValue = properties["background-color"] ?: properties["background"]
    backgroundValue?.let { value ->
        parseColor(value)?.let {
            spanStyle = spanStyle.merge(SpanStyle(background = it))
            hasStyle = true
        }
    }

    return spanStyle.takeIf { hasStyle }
}

private fun parseBlockTextStyle(
    style: String,
    density: Density,
    baseTextStyle: TextStyle,
): TextStyle? {
    val properties = parseCssDeclarations(style)

    val inlineStyle = parseInlineSpanStyle(
        style = style,
        density = density,
        baseFontSize = baseTextStyle.fontSize,
    )

    var hasStyle = inlineStyle != null
    var textStyle = TextStyle(
        color = inlineStyle?.color ?: Color.Unspecified,
        fontSize = inlineStyle?.fontSize ?: TextUnit.Unspecified,
        fontWeight = inlineStyle?.fontWeight,
        fontStyle = inlineStyle?.fontStyle,
        fontFamily = inlineStyle?.fontFamily,
        letterSpacing = inlineStyle?.letterSpacing ?: TextUnit.Unspecified,
        background = inlineStyle?.background ?: Color.Unspecified,
        textDecoration = inlineStyle?.textDecoration,
    )

    properties["line-height"]?.let { value ->
        parseLineHeight(
            lineHeight = value,
            density = density,
            baseFontSize = baseTextStyle.fontSize,
        )?.let {
            textStyle = textStyle.merge(TextStyle(lineHeight = it))
            hasStyle = true
        }
    }

    properties["text-align"]?.let { value ->
        parseTextAlign(value)?.let {
            textStyle = textStyle.merge(TextStyle(textAlign = it))
            hasStyle = true
        }
    }

    return textStyle.takeIf { hasStyle }
}

private fun parseCssDeclarations(style: String): Map<String, String> {
    return style
        .split(";")
        .mapNotNull { property ->
            val parts = property.split(":", limit = 2)
            if (parts.size == 2) parts[0].trim().lowercase() to parts[1].trim() else null
        }
        .toMap()
}

private fun parseFontSize(
    fontSize: String,
    density: Density,
    baseFontSize: TextUnit,
): TextUnit? {
    val normalized = fontSize.trim().lowercase()
    if (normalized.isEmpty()) return null

    fun scaleBase(multiplier: Float): TextUnit? {
        if (!baseFontSize.isSpecified) return null
        return when (baseFontSize.type) {
            TextUnitType.Sp -> (baseFontSize.value * multiplier).sp
            TextUnitType.Em -> (baseFontSize.value * multiplier).em
            else -> null
        }
    }

    val absoluteKeywordScale = when (normalized) {
        "xx-small" -> 0.6f
        "x-small" -> 0.75f
        "small" -> 0.89f
        "medium" -> 1f
        "large" -> 1.2f
        "x-large" -> 1.5f
        "xx-large" -> 2f
        "smaller" -> 0.833f
        "larger" -> 1.2f
        else -> null
    }
    if (absoluteKeywordScale != null) {
        return scaleBase(absoluteKeywordScale)
    }

    return when {
        normalized.endsWith("sp") -> normalized.removeSuffix("sp").trim().toFloatOrNull()?.sp
        normalized.endsWith("px") -> normalized.removeSuffix("px").trim().toFloatOrNull()?.let {
            with(density) { it.toSp() }
        }

        normalized.endsWith("em") -> normalized.removeSuffix("em").trim().toFloatOrNull()?.em
        normalized.endsWith("rem") -> normalized.removeSuffix("rem").trim().toFloatOrNull()?.let {
            if (baseFontSize.isSpecified && baseFontSize.type == TextUnitType.Sp) {
                (baseFontSize.value * it).sp
            } else {
                16.sp * it
            }
        }

        normalized.endsWith("%") -> normalized.removeSuffix("%").trim().toFloatOrNull()?.let {
            scaleBase(it / 100f)
        }

        else -> normalized.toFloatOrNull()?.let {
            with(density) { it.toSp() }
        }
    }
}

private fun parseSpacing(
    spacing: String,
    density: Density,
    baseFontSize: TextUnit,
): TextUnit? {
    val normalized = spacing.trim().lowercase()
    if (normalized.isEmpty()) return null

    return when {
        normalized.endsWith("sp") -> normalized.removeSuffix("sp").trim().toFloatOrNull()?.sp
        normalized.endsWith("px") -> normalized.removeSuffix("px").trim().toFloatOrNull()?.let {
            with(density) { it.toSp() }
        }

        normalized.endsWith("em") -> normalized.removeSuffix("em").trim().toFloatOrNull()?.em
        normalized.endsWith("rem") -> normalized.removeSuffix("rem").trim().toFloatOrNull()?.let {
            if (baseFontSize.isSpecified && baseFontSize.type == TextUnitType.Sp) {
                (baseFontSize.value * it).sp
            } else {
                16.sp * it
            }
        }

        normalized.endsWith("%") -> normalized.removeSuffix("%").trim().toFloatOrNull()?.let {
            if (!baseFontSize.isSpecified) return@let null
            when (baseFontSize.type) {
                TextUnitType.Sp -> (baseFontSize.value * it / 100f).sp
                TextUnitType.Em -> (baseFontSize.value * it / 100f).em
                else -> null
            }
        }

        else -> normalized.toFloatOrNull()?.let {
            with(density) { it.toSp() }
        }
    }
}

private fun parseLineHeight(
    lineHeight: String,
    density: Density,
    baseFontSize: TextUnit,
): TextUnit? {
    val normalized = lineHeight.trim().lowercase()
    if (normalized.isEmpty()) return null

    if (normalized.matches(Regex("[0-9]*\\.?[0-9]+"))) {
        if (!baseFontSize.isSpecified) return null
        return when (baseFontSize.type) {
            TextUnitType.Sp -> (baseFontSize.value * normalized.toFloat()).sp
            TextUnitType.Em -> (baseFontSize.value * normalized.toFloat()).em
            else -> null
        }
    }

    return parseFontSize(
        fontSize = normalized,
        density = density,
        baseFontSize = baseFontSize,
    )
}

private fun parseLegacyFontSize(
    fontSize: String,
    density: Density,
    baseFontSize: TextUnit,
): TextUnit? {
    val normalized = fontSize.trim()
    val legacyScale = when (normalized) {
        "1" -> 0.625f
        "2" -> 0.8125f
        "3" -> 1f
        "4" -> 1.125f
        "5" -> 1.5f
        "6" -> 2f
        "7" -> 3f
        else -> null
    }
    if (legacyScale != null) {
        return parseFontSize(
            fontSize = "${legacyScale * 100}%",
            density = density,
            baseFontSize = if (baseFontSize.isSpecified) baseFontSize else 16.sp,
        )
    }

    if ((normalized.startsWith("+") || normalized.startsWith("-")) && baseFontSize.isSpecified) {
        val delta = normalized.toIntOrNull() ?: return null
        val adjustedLevel = (3 + delta).coerceIn(1, 7)
        return parseLegacyFontSize(
            fontSize = adjustedLevel.toString(),
            density = density,
            baseFontSize = baseFontSize,
        )
    }

    return parseFontSize(
        fontSize = normalized,
        density = density,
        baseFontSize = baseFontSize,
    )
}

internal fun parseFontFamily(fontFamily: String): FontFamily? = fontFamily.split(',').firstNotNullOfOrNull { family ->
    when (family.trim().trim('"', '\'').lowercase()) {
        "monospace", "ui-monospace", "courier", "courier new" -> FontFamily.Monospace
        "sans-serif", "sans", "ui-sans-serif", "arial", "helvetica", "system-ui" -> FontFamily.SansSerif
        "serif", "ui-serif", "georgia", "times", "times new roman" -> FontFamily.Serif
        "cursive", "caveat" -> FontFamily.Cursive
        else -> null
    }
}

private fun parseColor(colorString: String): Color? {
    return try {
        when {
            colorString.startsWith("#") -> {
                val hex = colorString.removePrefix("#")
                when (hex.length) {
                    6 -> Color("#$hex".toColorInt())
                    3 -> {
                        val r = hex[0].toString().repeat(2)
                        val g = hex[1].toString().repeat(2)
                        val b = hex[2].toString().repeat(2)
                        Color("#$r$g$b".toColorInt())
                    }

                    else -> null
                }
            }

            colorString.startsWith("rgb(") -> {
                val rgb = colorString.removePrefix("rgb(").removeSuffix(")")
                val values = rgb.split(",").map { it.trim().toIntOrNull() }
                if (values.size == 3 && values.all { it != null && it in 0..255 }) {
                    Color(values[0]!!, values[1]!!, values[2]!!)
                } else null
            }

            colorString.startsWith("rgba(") -> {
                val rgba = colorString.removePrefix("rgba(").removeSuffix(")")
                val values = rgba.split(",").map { it.trim() }
                if (values.size == 4) {
                    val r = values[0].toIntOrNull()
                    val g = values[1].toIntOrNull()
                    val b = values[2].toIntOrNull()
                    val a = values[3].toFloatOrNull()
                    if (r != null && g != null && b != null && a != null &&
                        r in 0..255 && g in 0..255 && b in 0..255 && a in 0f..1f
                    ) {
                        Color(r, g, b, (a * 255).toInt())
                    } else null
                } else null
            }

            else -> {
                when (colorString.lowercase()) {
                    "red" -> Color.Red
                    "green" -> Color.Green
                    "blue" -> Color.Blue
                    "black" -> Color.Black
                    "white" -> Color.White
                    "gray", "grey" -> Color.Gray
                    "yellow" -> Color.Yellow
                    "cyan" -> Color.Cyan
                    "magenta" -> Color.Magenta
                    "orange" -> Color(0xFFFFA500)
                    "purple" -> Color(0xFF800080)
                    "brown" -> Color(0xFFA52A2A)
                    "pink" -> Color(0xFFFFC0CB)
                    else -> null
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

private fun parseFontWeight(weightString: String): FontWeight? {
    return when (weightString.lowercase()) {
        "normal" -> FontWeight.Normal
        "bold" -> FontWeight.Bold
        "bolder" -> FontWeight.ExtraBold
        "lighter" -> FontWeight.Light
        "100" -> FontWeight.W100
        "200" -> FontWeight.W200
        "300" -> FontWeight.W300
        "400" -> FontWeight.W400
        "500" -> FontWeight.W500
        "600" -> FontWeight.W600
        "700" -> FontWeight.W700
        "800" -> FontWeight.W800
        "900" -> FontWeight.W900
        else -> null
    }
}

private fun parseFontStyle(fontStyle: String): FontStyle? {
    return when (fontStyle.lowercase()) {
        "italic", "oblique" -> FontStyle.Italic
        "normal" -> FontStyle.Normal
        else -> null
    }
}

private fun parseTextDecoration(textDecoration: String): TextDecoration? {
    val parts = textDecoration.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (parts.isEmpty()) return null

    val decorations = buildList {
        if ("underline" in parts) add(TextDecoration.Underline)
        if ("line-through" in parts) add(TextDecoration.LineThrough)
    }

    return when (decorations.size) {
        0 -> null
        1 -> decorations.first()
        else -> TextDecoration.combine(decorations)
    }
}

private fun parseTextAlign(textAlign: String): TextAlign? {
    return when (textAlign.trim().lowercase()) {
        "left", "start" -> TextAlign.Start
        "right", "end" -> TextAlign.End
        "center" -> TextAlign.Center
        "justify" -> TextAlign.Justify
        else -> null
    }
}
