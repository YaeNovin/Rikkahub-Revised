package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import me.rerere.rikkahub.ui.theme.chatQuoteSeed
import me.rerere.rikkahub.ui.theme.currentTextPaletteSeed
import me.rerere.rikkahub.ui.theme.withEmojiStyle
import me.rerere.rikkahub.ui.components.ui.LocalExportContext
import me.rerere.rikkahub.data.render.LocalFontStyles
import me.rerere.rikkahub.data.render.RegionalFontPreferences

internal fun AnnotatedString.linkTargetAt(offset: Int): LinkTarget? {
    if (offset !in text.indices) return null
    val link = getLinkAnnotations(offset, offset + 1).firstOrNull { it.item is LinkAnnotation.Url }
    if (link != null) return LinkTarget((link.item as LinkAnnotation.Url).url, text.substring(link.start, link.end))
    val legacy = getStringAnnotations("URL", offset, offset + 1).firstOrNull() ?: return null
    return LinkTarget(legacy.item, text.substring(legacy.start, legacy.end))
}

private fun TextLayoutResult.linkAt(position: Offset): LinkTarget? {
    val offset = getOffsetForPosition(position)
    val text = layoutInput.text
    fun targetAt(index: Int) = text.linkTargetAt(index)?.takeIf { getBoundingBox(index).contains(position) }
    return targetAt(offset) ?: targetAt(offset - 1)
}

/** Android's line-height span caches the first line's metrics, including in Minimum
 * mode. Let each line measure its own inline objects instead of reusing that cap. */
internal fun TextStyle.withInlineContentMetrics(hasInlineContent: Boolean): TextStyle =
    if (!hasInlineContent) this else copy(lineHeight = TextUnit.Unspecified, lineHeightStyle = LineHeightStyle(
        alignment = lineHeightStyle?.alignment ?: LineHeightStyle.Alignment.Proportional,
        trim = LineHeightStyle.Trim.None,
        mode = LineHeightStyle.Mode.Minimum,
    ))

/** Handle touches within a link's glyphs and leave surrounding prose to native text selection. */
@Composable
fun LinkText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    style: TextStyle = LocalTextStyle.current,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
) {
    val symbolFonts = me.rerere.rikkahub.ui.theme.rememberSymbolFonts()
    val display = me.rerere.rikkahub.ui.context.LocalSettings.current.displaySetting
    val prose = LocalChatProseDecorationsEnabled.current
    val appLocales = LocalConfiguration.current.locales
    val appLanguageTag = if (appLocales.isEmpty) "" else appLocales[0].toLanguageTag()
    val regionalPreferences = remember(display.regionalFontZhHans, display.regionalFontZhHant, display.regionalFontJapanese) {
        RegionalFontPreferences(display.regionalFontZhHans, display.regionalFontZhHant, display.regionalFontJapanese)
    }
    val additionalFonts = remember(regionalPreferences) {
        listOf(regionalPreferences.simplifiedChinese, regionalPreferences.traditionalChinese, regionalPreferences.japanese)
            .mapNotNull(LocalFontStyles::resolve).toSet()
    }
    val localFonts = me.rerere.rikkahub.ui.theme.rememberLocalFontFamilies(text, additionalFonts)
    val regionalFontText = remember(text, localFonts, prose, appLanguageTag, regionalPreferences) {
        if (prose) text.withRegionalFontStyles(localFonts, appLanguageTag, regionalPreferences) else text
    }
    val localFontText = remember(regionalFontText, localFonts, prose) {
        if (prose) regionalFontText.withLocalFontStyles(localFonts) else regionalFontText
    }
    val ink = rememberLocalFontInk(localFontText, if (fontWeight == null) style else style.copy(fontWeight = fontWeight), localFonts)
    val density = LocalDensity.current
    val fontPadding = if (ink.leftPx > 0 || ink.rightPx > 0) with(density) {
        Modifier.padding(start = ink.leftPx.toDp(), end = ink.rightPx.toDp())
    } else Modifier
    val symbolText = remember(localFontText, symbolFonts, prose) { if (prose) localFontText.withSymbolFontFallback(symbolFonts) else localFontText }
    val emojiStyle = style.withEmojiStyle(display.useBundledEmoji)
    val glyphText = me.rerere.rikkahub.ui.theme.rememberEmojiGlyphFallback(symbolText, display.useBundledEmoji)
    val requestedColor = color.takeUnless { it == Color.Unspecified }
        ?: style.color.takeUnless { it == Color.Unspecified } ?: LocalContentColor.current
    val surface = rememberReadableTextSurface(Color.Transparent, requestedColor)
    val readableText = remember(glyphText, surface.backgrounds, surface.foreground) {
        glyphText.withReadableSpans(surface.backgrounds, surface.foreground)
    }
    val options = if (LocalChatProseDecorationsEnabled.current) LocalChatInlineOptions.current else ChatInlineOptions()
    val plan = remember(text, options) { analyzeChatInline(text, options) }
    val quoteEm = with(density) { if (style.fontSize.isSpecified) style.fontSize.toPx() else 16f * this.density * fontScale }
    val quoteStyle = me.rerere.rikkahub.ui.theme.rememberPositionedQuoteStyle(plan.quotes.isNotEmpty() && !LocalExportContext.current,quoteEm)
    val styled = if (plan.quotes.isEmpty()) readableText else {
        val paletteSeed = currentTextPaletteSeed()
        val themeAccent = MaterialTheme.colorScheme.primary
        val quoteSeed = remember(paletteSeed, surface.foreground, themeAccent) {
            chatQuoteSeed(paletteSeed, surface.foreground, themeAccent)
        }
        remember(readableText, plan.quotes, surface.backgrounds, quoteSeed, fontWeight, style.fontWeight, quoteStyle.brush) {
            readableText.withChatQuoteHighlights(plan.quotes, surface.backgrounds, quoteSeed, fontWeight ?: style.fontWeight, quoteStyle.brush)
        }
    }
    val inlineStyle = style.copy(color = surface.foreground, fontWeight = fontWeight ?: style.fontWeight)
    val kana = rememberJapaneseKanaContent(styled, inlineContent, inlineStyle)
    val decorated = rememberHexInlineContent(kana.text, plan.hexSwatches, kana.inlineContent, inlineStyle)
    val showActions by rememberUpdatedState(LocalLinkActionHandler.current)
    val candidateScope by rememberUpdatedState(LocalCandidateLinkScope.current)
    val uriHandler by rememberUpdatedState(LocalUriHandler.current)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val hasLinks = remember(decorated.text) {
        val value = decorated.text
        value.getLinkAnnotations(0, value.length).isNotEmpty() || value.getStringAnnotations("URL", 0, value.length).isNotEmpty()
    }
    val interceptLinks = hasLinks && (showActions != null || candidateScope)
    val gesture = if (interceptLinks) Modifier.pointerInput(decorated.text) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val target = layout?.linkAt(down.position) ?: return@awaitEachGesture
            down.consume()
            try {
                val up = withTimeout(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation(PointerEventPass.Initial)
                }
                if (up != null && up.id == down.id && layout?.linkAt(up.position) == target) {
                    up.consume()
                    uriHandler.openUri(target.url)
                }
            } catch (_: PointerEventTimeoutCancellationException) {
                // Finish the touch sequence before a modal sheet takes focus.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                if (!(candidateScope && target.url.startsWith(CANDIDATE_URI))) showActions?.invoke(target)
            }
        }
    } else Modifier
    val viewConfiguration = LocalViewConfiguration.current
    val linkConfiguration = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides if (interceptLinks) linkConfiguration else viewConfiguration) {
        val measuredStyle = if (ink.lineHeight.isSpecified &&
            (!emojiStyle.lineHeight.isSpecified || ink.lineHeight > emojiStyle.lineHeight)) emojiStyle.copy(lineHeight = ink.lineHeight) else emojiStyle
        Text(decorated.text, modifier.then(fontPadding).then(gesture).then(quoteStyle.modifier), color = surface.foreground, fontWeight = fontWeight,
            style = measuredStyle.withInlineContentMetrics(inlineContent.isNotEmpty()),
            softWrap = softWrap, overflow = overflow, maxLines = maxLines, inlineContent = decorated.inlineContent,
            onTextLayout = { layout = it; quoteStyle.onTextLayout(it) })
    }
}
