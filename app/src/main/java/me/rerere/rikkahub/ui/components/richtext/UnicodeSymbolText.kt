package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.ui.theme.SymbolFontFamilies

internal enum class SymbolFontRole { MATH, SYMBOLS }

/** These ranges contain authored symbols, never a conversion of ordinary letters. */
internal fun symbolFontRole(codePoint: Int): SymbolFontRole? = if (isEmojiLeadingCodePoint(codePoint)) null else when (codePoint) {
    // The pinned Symbols2 font does not contain common arrows (e.g. U+2192).
    // Math contains them; selecting that font is glyph fallback, not formula parsing.
    in 0x1D400..0x1D7FF, in 0x2100..0x23FF, in 0x27C0..0x27FF, in 0x2900..0x2AFF -> SymbolFontRole.MATH
    in 0x2400..0x259F, in 0x2700..0x27BF, in 0x2800..0x28FF, in 0x2B00..0x2BFF,
    in 0x1F100..0x1F1AD, in 0x1F780..0x1F8FF, in 0x1FB00..0x1FBFF -> SymbolFontRole.SYMBOLS
    else -> null
}

internal fun AnnotatedString.withSymbolFontFallback(fonts: SymbolFontFamilies): AnnotatedString {
    val blocked = getStringAnnotations(0, length).filter {
        it.tag == CHAT_LITERAL_TAG || it.tag == "androidx.compose.foundation.text.inlineContent"
    }.sortedBy { it.start }
    return AnnotatedString.Builder(this).apply {
        // A CSS cursive declaration selects the same pinned decorative font as settings.
        spanStyles.filter { it.item.fontFamily == FontFamily.Cursive }.forEach {
            addStyle(SpanStyle(fontFamily = fonts.handwriting), it.start, it.end)
        }
        var offset = 0
        var blockedIndex = 0
        while (offset < length) {
            while (blockedIndex < blocked.size && blocked[blockedIndex].end <= offset) blockedIndex++
            val block = blocked.getOrNull(blockedIndex)
            if (block != null && offset >= block.start) { offset = block.end; continue }
            val cp = Character.codePointAt(text, offset)
            val end = offset + Character.charCount(cp)
            val family = when (symbolFontRole(cp)) {
                SymbolFontRole.MATH -> fonts.math
                SymbolFontRole.SYMBOLS -> fonts.symbols
                null -> null
            }
            if (family != null) addStyle(SpanStyle(fontFamily = family), offset, end)
            offset = end
        }
    }.toAnnotatedString()
}
