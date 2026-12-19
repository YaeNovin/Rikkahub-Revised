package me.rerere.rikkahub.data.render

import java.util.Locale

data class RegionalFontPreferences(
    // Custom regional faces are opt-in. An empty ID means use the platform
    // font and also makes absent fields in old persisted settings safe.
    val simplifiedChinese: String = "",
    val traditionalChinese: String = "",
    val japanese: String = "",
)

data class RegionalFontRange(val start: Int, val end: Int, val fontId: String)

/** Detect Japanese sentences by kana; use the app locale to disambiguate Han-only text. */
fun regionalFontRanges(
    text: String,
    appLanguageTag: String,
    preferences: RegionalFontPreferences,
    declaredLanguage: String? = null,
): List<RegionalFontRange> {
    if (text.isEmpty()) return emptyList()
    val boundaries = buildList {
        var start = 0
        text.forEachIndexed { index, char ->
            if (char in "。！？.!?\n\r") {
                add(start until index + 1)
                start = index + 1
            }
        }
        if (start < text.length) add(start until text.length)
    }
    return boundaries.mapNotNull { range ->
        val sample = text.substring(range.first, range.last + 1)
        val fontId = regionalFontFor(sample, declaredLanguage, appLanguageTag, preferences) ?: return@mapNotNull null
        RegionalFontRange(range.first, range.last + 1, fontId)
    }
}

private fun regionalFontFor(
    text: String,
    declaredLanguage: String?,
    appLanguageTag: String,
    preferences: RegionalFontPreferences,
): String? {
    if (!containsHan(text) && !containsKana(text)) return null
    val explicit = regionalLanguage(declaredLanguage)
    // A declared non-CJK language is intentional and must suppress script guesses.
    if (!declaredLanguage.isNullOrBlank() && explicit == null) return null
    val language = explicit ?: when {
        containsKana(text) -> RegionalLanguage.JAPANESE
        containsHan(text) -> regionalLanguage(appLanguageTag)
        else -> null
    }
    return when (language) {
        RegionalLanguage.SIMPLIFIED -> preferences.simplifiedChinese
        RegionalLanguage.TRADITIONAL -> preferences.traditionalChinese
        RegionalLanguage.JAPANESE -> preferences.japanese
        null -> null
    }?.takeIf { it.isNotBlank() }
}

private enum class RegionalLanguage { SIMPLIFIED, TRADITIONAL, JAPANESE }

private fun regionalLanguage(tag: String?): RegionalLanguage? {
    if (tag.isNullOrBlank()) return null
    val locale = Locale.forLanguageTag(tag)
    return when (locale.language.lowercase(Locale.ROOT)) {
        "ja" -> RegionalLanguage.JAPANESE
        "zh" -> when {
            locale.script.equals("Hant", ignoreCase = true) || locale.country.uppercase(Locale.ROOT) in setOf("TW", "HK", "MO") ->
                RegionalLanguage.TRADITIONAL
            else -> RegionalLanguage.SIMPLIFIED
        }
        else -> null
    }
}

private fun containsHan(text: String): Boolean = text.codePoints().anyMatch {
    Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN
}

private fun containsKana(text: String): Boolean = text.codePoints().anyMatch {
    val script = Character.UnicodeScript.of(it)
    script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
}
