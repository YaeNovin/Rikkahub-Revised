package me.rerere.rikkahub.ui.components.richtext

import android.content.Context
import androidx.compose.material3.ColorScheme
import me.rerere.rikkahub.utils.base64Encode
import me.rerere.rikkahub.utils.toCssHex
import me.rerere.rikkahub.utils.escapeHtml
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import me.rerere.rikkahub.data.render.RegionalFontPreferences
import kotlinx.serialization.json.*
import org.jsoup.Jsoup

/**
 * Build HTML page for markdown preview with support for:
 * - Offline Markdown rendering via markdown-it
 * - LaTeX math via KaTeX
 * - Mermaid diagrams
 * - Syntax highlighting via highlight.js
 */
fun buildMarkdownPreviewHtml(context: Context, markdown: String, colorScheme: ColorScheme,
    linguistic: LinguisticRenderingSettings = LinguisticRenderingSettings(), math: Boolean = true,
    renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD,
    chatFont: me.rerere.rikkahub.data.datastore.ChatFontFamily = me.rerere.rikkahub.data.datastore.ChatFontFamily.DEFAULT,
    bundledEmoji: Boolean = true,
    regionalFonts: RegionalFontPreferences = RegionalFontPreferences(),
    appLanguageTag: String = ""): String {
    val htmlTemplate = context.assets.open("html/mark.html").bufferedReader().use { it.readText() }
    return buildMarkdownPreviewHtml(htmlTemplate, markdown, colorScheme, linguistic, math, renderMode, chatFont, bundledEmoji, regionalFonts, appLanguageTag)
}

internal fun buildMarkdownPreviewHtml(htmlTemplate: String, markdown: String, colorScheme: ColorScheme,
    linguistic: LinguisticRenderingSettings = LinguisticRenderingSettings(), math: Boolean = true,
    renderMode: MarkdownRenderMode = MarkdownRenderMode.STANDARD,
    chatFont: me.rerere.rikkahub.data.datastore.ChatFontFamily = me.rerere.rikkahub.data.datastore.ChatFontFamily.DEFAULT,
    bundledEmoji: Boolean = true,
    regionalFonts: RegionalFontPreferences = RegionalFontPreferences(),
    appLanguageTag: String = ""): String {
    val inlineProse = promoteAcademicInlineCode(markdown)
    val protected = normalizeTypographyBlocks(protectAcademicProse(protectProseLiteralHtml(inlineProse)))
    val source = if (renderMode == MarkdownRenderMode.USER_MESSAGE) preserveUserMessageSource(protected) else protected
    val prepared = decorateInlineIpa(prepareProseMath(source))
    val prefix = "RIKKAACADEMIC" + java.util.UUID.randomUUID().toString().replace("-", "")
    val fragments = linkedMapOf<String, String>()
    val encoded = academicSourcePattern.replace(prepared) { match ->
        val token = prefix + fragments.size + "END"
        fragments[token] = academicProseHtml(Jsoup.parseBodyFragment(match.value).body().childNodes(), linguistic, math,
            regionalFonts = regionalFonts, appLanguageTag = appLanguageTag)
        if (match.groupValues[1] == "div") "\n\n$token\n\n" else token
    }
    val payload = buildJsonObject { fragments.forEach { (token, html) -> put(token, html) } }.toString().toJavaScriptStringLiteral()
    return htmlTemplate
        .replace("{{LOCAL_FONT_ALIASES_JSON}}", buildJsonObject {
            me.rerere.rikkahub.data.render.LocalFontStyles.aliases.forEach { (alias, id) -> put(alias, id) }
        }.toString().toJavaScriptStringLiteral())
        .replace("{{CHAT_FONT_FAMILY}}", chatFont.toProseCssFont())
        .replace("{{BUNDLED_EMOJI}}", bundledEmoji.toString())
        .replace("{{USER_MESSAGE_MODE}}", (renderMode == MarkdownRenderMode.USER_MESSAGE).toString())
        .replace("{{ACADEMIC_FRAGMENTS_JSON}}", payload)
        .replace("{{BACKGROUND_COLOR}}", colorScheme.background.toCssHex())
        .replace("{{ON_BACKGROUND_COLOR}}", colorScheme.onBackground.toCssHex())
        .replace("{{SURFACE_COLOR}}", colorScheme.surface.toCssHex())
        .replace("{{ON_SURFACE_COLOR}}", colorScheme.onSurface.toCssHex())
        .replace("{{SURFACE_VARIANT_COLOR}}", colorScheme.surfaceVariant.toCssHex())
        .replace("{{ON_SURFACE_VARIANT_COLOR}}", colorScheme.onSurfaceVariant.toCssHex())
        .replace("{{PRIMARY_COLOR}}", colorScheme.primary.toCssHex())
        .replace("{{OUTLINE_COLOR}}", colorScheme.outline.toCssHex())
        .replace("{{OUTLINE_VARIANT_COLOR}}", colorScheme.outlineVariant.toCssHex())
        .replace("{{MARKDOWN_BASE64}}", normalizeMarkdownProseLinks(encoded, linkEmails = false).base64Encode())
        .replace("{{MARKDOWN_FALLBACK}}", markdown.escapeHtml())
}

internal fun me.rerere.rikkahub.data.datastore.ChatFontFamily.toProseCssFont(): String = when (this) {
    me.rerere.rikkahub.data.datastore.ChatFontFamily.SERIF -> "serif,RikkaEmoji"
    me.rerere.rikkahub.data.datastore.ChatFontFamily.MONOSPACE -> "monospace,RikkaEmoji"
    me.rerere.rikkahub.data.datastore.ChatFontFamily.HANDWRITING -> "RikkaCaveat,system-ui,RikkaEmoji,sans-serif"
    else -> "system-ui,RikkaEmoji,sans-serif"
}
