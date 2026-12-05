package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

enum class LocalFontAvailability { READY, PLANNED, DISABLED, INVALID }

/** An immutable snapshot. Bundled defaults are verified by the build; a background
 * runtime check can remove missing/corrupt assets without blocking a text render. */
data class LocalFontRegistry(val states: Map<LocalFontStyle, LocalFontAvailability>) {
    val available: List<LocalFontStyle> get() = LocalFontStyle.entries.filter { states[it] == LocalFontAvailability.READY }
    val aliases: Map<String, String> get() = available.associate { it.id to it.id }
    fun resolve(value: String): LocalFontStyle? = available.firstOrNull { it.id == value.trim().lowercase(Locale.ROOT) }
    fun withDisabled(disabled: Set<LocalFontStyle>) = copy(states = states.mapValues { (font, state) ->
        if (font in disabled && state == LocalFontAvailability.READY) LocalFontAvailability.DISABLED else state
    })

    companion object {
        fun bundled() = LocalFontRegistry(LocalFontStyle.entries.associateWith {
            if (it.bundled) LocalFontAvailability.READY else LocalFontAvailability.PLANNED
        })
        fun verifyAssets(open: (String) -> InputStream): LocalFontRegistry = LocalFontRegistry(LocalFontStyle.entries.associateWith { font ->
            if (!font.bundled) LocalFontAvailability.PLANNED else {
                val verified = runCatching {
                    open(font.asset).use { stream ->
                        val digest = MessageDigest.getInstance("SHA-256")
                        val buffer = ByteArray(16 * 1024)
                        var size = 0L
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            size += read
                            if (size > font.bytes) return@use false
                            digest.update(buffer, 0, read)
                        }
                        size == font.bytes && digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == font.sha256
                    }
                }.getOrDefault(false)
                if (verified) LocalFontAvailability.READY else LocalFontAvailability.INVALID
            }
        })
    }
}

object LocalFontStyles {
    private val mutableRegistry = MutableStateFlow(LocalFontRegistry.bundled())
    val registryUpdates = mutableRegistry.asStateFlow()
    val registry: LocalFontRegistry get() = mutableRegistry.value
    internal fun publishVerified(registry: LocalFontRegistry) { mutableRegistry.value = registry }
    val aliases: Map<String, String> get() = registry.aliases
    fun resolve(value: String): LocalFontStyle? = registry.resolve(value)

    fun capabilities(registry: LocalFontRegistry = this.registry): JsonObject = buildJsonObject {
        put("syntax", "<span data-font=\"FONT_ID\" lang=\"LANGUAGE\">plain text only</span>")
        put("content", "Plain language text and normal punctuation only. Put Markdown formatting, links, Ruby, IPA, LaTeX, symbols, emoji and code outside font spans.")
        put("invalid_content", "preserve_content_without_local_font")
        put("glyph_policy", "For CJK fonts every glyph and variation sequence must be present in the selected original font. Otherwise cancel the entire font span; never mix silent system glyphs.")
        put("scope", "local_prose_only")
        put("changes_global_settings", false)
        put("unknown_font", "inherit_surrounding_font")
        put("external_fonts", false)
        put("fonts", buildJsonArray { registry.available.forEach { style -> add(buildJsonObject {
            put("id", style.id); put("name", style.title); put("version", style.version); put("description", style.description)
            put("availability", "installed")
            put("language_scope", style.languageScope)
            put("shaping_locale", style.shapingLocale)
            put("glyph_source", "bundled_original_font")
            put("lang_required", style.languageScope != "unrestricted")
            put("example", when (style.languageScope) {
                "zh" -> "<span data-font=\"${style.id}\" lang=\"${if (style == LocalFontStyle.WENKAI_TC) "zh-Hant" else "zh-Hans"}\">${if (style == LocalFontStyle.WENKAI_TC) "一段中文書寫。" else "一段中文书写。"}</span>"
                "ja" -> "<span data-font=\"${style.id}\" lang=\"ja\">日本語の文章。</span>"
                else -> "<span data-font=\"${style.id}\">A handwritten note</span>"
            })
            put("weights", buildJsonObject { put("min", style.weightMin); put("max", style.weightMax) })
            put("limitations", buildJsonArray { style.limitations.forEach { add(it) } })
        }) } })
    }
    const val modelGuidance = "For local prose fonts use <span data-font=\"FONT_ID\">text</span> with an installed concrete font ID from the current capability query. " +
        "Do not use body, sans, serif, mono or generic handwriting as font IDs. This changes local text only, never global settings. " +
        "Do not emit font URLs, paths or CSS. Planned, disabled or unavailable fonts are not selectable. " +
        "Font spans contain plain language text and normal punctuation only: no Markdown formatting, links, nested spans, Ruby, IPA, LaTeX, mathematical symbols, Emoji or code. Put those outside the span. " +
        "Use Chinese fonts only for Chinese with lang=\"zh-Hans\" (GB) or lang=\"zh-Hant\" (TC), and Japanese fonts only for Japanese with lang=\"ja\". " +
        "Chinese and Japanese share Han characters: explicitly declare the actual language, never guess it from Han alone. Split foreign-language passages into separate unstyled text. " +
        "The selected CJK font fixes its regional glyphs; lang cannot override the face. Do not pair GB with zh-Hant/TW/HK or TC with zh-Hans/CN/SG. " +
        "Unsupported glyphs or IVS cancel the whole CJK font span. Prefer ordinary prose characters; keep rare historic glyphs and unverified variants outside it. Do not convert source characters to similar ones. " +
        "Select whole words or phrases; do not split a combining cluster, joined syllable or bind rune across font markers. " +
        "Query get_text_capabilities or list_renderers(renderer=inline_font) for each available font's description and version."
}
