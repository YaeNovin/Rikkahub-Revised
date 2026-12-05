package me.rerere.rikkahub.data.render

import java.text.Normalizer
import java.util.Locale

/** A physical face owns its shaping locale. The author cannot select another
 * region's glyphs via lang, the enclosing paragraph, or the phone's locale. */
object LocalFontGlyphPolicy {
    private val chinese = Regex("zh(?:-(hans|hant))?(?:-([a-z]{2}|[0-9]{3}))?")
    private val japanese = Regex("ja(?:-jpan)?(?:-[a-z]{2}|-[0-9]{3})?")

    fun languageMatches(font: LocalFontStyle, language: String?): Boolean {
        if (font.languageScope == "unrestricted") return true
        val tag = language.orEmpty().lowercase(Locale.ROOT)
        if (font.languageScope == "ja") return japanese.matches(tag)
        val match = chinese.matchEntire(tag) ?: return false
        val script = match.groupValues[1]
        val regional = when (match.groupValues[2]) {
            "cn", "sg" -> "hans"
            "tw", "hk", "mo" -> "hant"
            else -> ""
        }
        val expected = if (font.shapingLocale == "zh-Hans") "hans" else "hant"
        return (script.isEmpty() || script == expected) && (regional.isEmpty() || regional == expected)
    }

    /** All-or-nothing admission prevents silent system-font islands within a
     * local face. No transliteration, simplified/traditional conversion, or
     * compatibility normalization is performed. Caveat keeps its old policy. */
    fun covers(font: LocalFontStyle, text: String): Boolean {
        if (font.languageScope == "unrestricted") return true
        val data = LocalFontCoverageData.forFont(font) ?: return false
        var at = 0
        while (at < text.length) {
            val cp = text.codePointAt(at)
            at += Character.charCount(cp)
            val next = if (at < text.length) text.codePointAt(at) else -1
            if (next in 0xe0100..0xe01ef || next in 0xfe00..0xfe0f) {
                if (!data.hasVariation(cp, next)) return false
                at += Character.charCount(next)
                continue
            }
            // The existing display-only Klee repair uses exactly these verified
            // canonical kana pairs. Source text and selection offsets stay NFD.
            if (font == LocalFontStyle.KLEE_ONE && next in 0x3099..0x309a &&
                (cp in 0x3041..0x3096 || cp in 0x30a1..0x30fa || cp == 0x309d || cp == 0x30fd)) {
                val pair = String(Character.toChars(cp)) + next.toChar()
                val nfc = Normalizer.normalize(pair, Normalizer.Form.NFC)
                if (nfc.length != 1 || !data.hasCodePoint(nfc[0].code)) return false
                at += Character.charCount(next)
                continue
            }
            if (cp !in listOf(9, 10, 13) && !data.hasCodePoint(cp)) return false
        }
        return true
    }
}

internal class LocalFontCoverage(encoded: String, private val variations: Set<Long>) {
    private val intervals = encoded.split(',').flatMap { range ->
        val ends = range.split('-')
        listOf(ends[0].toInt(16), ends.last().toInt(16))
    }.toIntArray()

    fun hasCodePoint(cp: Int): Boolean {
        var low = 0; var high = intervals.size / 2 - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cp < intervals[mid * 2]) high = mid - 1
            else if (cp > intervals[mid * 2 + 1]) low = mid + 1
            else return true
        }
        return false
    }

    fun hasVariation(base: Int, selector: Int) = ((base.toLong() shl 21) or selector.toLong()) in variations
}
