package me.rerere.rikkahub.data.render

/** Author-declared language plus script validation, never automatic translation
 * or a claim that Han alone identifies Chinese versus Japanese. */
object LocalFontContentPolicy {
    private val forbiddenSyntax = Regex("""[\\${'$'}`<>{}^_]|(?:https?://)|(?:\[[^\]]*]\()""", RegexOption.IGNORE_CASE)
    private val ipa = Regex("""/[^/\r\n]*[\u0250-\u02ff\u0300-\u036f][^/\r\n]*/""")

    fun accepts(font: LocalFontStyle, text: String, language: String? = null): Boolean {
        if (text.isBlank() || forbiddenSyntax.containsMatchIn(text) || ipa.containsMatchIn(text)) return false
        if (!LocalFontGlyphPolicy.languageMatches(font, language)) return false
        var letter = false
        var hasBase = false
        var at = 0
        while (at < text.length) {
            val cp = text.codePointAt(at); at += Character.charCount(cp)
            val type = Character.getType(cp)
            if (cp == 0x200d || cp == 0x20e3 || cp in 0xfe00..0xfe0f || cp in 0x1f3fb..0x1f3ff ||
                cp in 0x1d400..0x1d7ff || cp in 0x2100..0x214f ||
                cp in 0xe0020..0xe007f || type in listOf(Character.MATH_SYMBOL.toInt(), Character.CURRENCY_SYMBOL.toInt(),
                    Character.MODIFIER_SYMBOL.toInt(), Character.OTHER_SYMBOL.toInt(), Character.SURROGATE.toInt(),
                    Character.PRIVATE_USE.toInt(), Character.UNASSIGNED.toInt(), Character.FORMAT.toInt())) return false
            if (cp in 0xe0100..0xe01ef) { if (!hasBase) return false; continue }
            if (type in listOf(Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt())) {
                if (!hasBase) return false
                continue
            }
            if (Character.isLetter(cp)) {
                val script = Character.UnicodeScript.of(cp)
                val han = script == Character.UnicodeScript.HAN
                val kana = script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA ||
                    cp in 0x3031..0x3035 || cp in 0xff66..0xff9f || cp in 0x309b..0x309e || cp in 0x30fb..0x30fe
                if (font.languageScope == "zh" && !han || font.languageScope == "ja" && !han && !kana) return false
                letter = true; hasBase = true
            } else if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.isDigit(cp) ||
                type in listOf(Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
                    Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(), Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
                    Character.FINAL_QUOTE_PUNCTUATION.toInt(), Character.OTHER_PUNCTUATION.toInt())) {
                hasBase = false
            } else return false
        }
        return letter && LocalFontGlyphPolicy.covers(font, text)
    }
}
