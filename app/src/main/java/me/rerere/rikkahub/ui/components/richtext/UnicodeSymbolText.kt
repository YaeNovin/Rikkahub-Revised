package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.ui.theme.SymbolFontFamilies
import me.rerere.rikkahub.utils.textClusterRanges
import me.rerere.rikkahub.utils.isClusterExtension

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
    // Ordinary prose is the hot path: do not allocate a cluster list when no
    // authored symbols (or the existing CSS cursive alias) need a font change.
    var probe = 0
    while (probe < length && symbolFontRole(Character.codePointAt(text, probe)) == null)
        probe += Character.charCount(Character.codePointAt(text, probe))
    if (probe == length && spanStyles.none { it.item.fontFamily == FontFamily.Cursive }) return this
    val blocked = getStringAnnotations(0, length).filter {
        it.tag == CHAT_LITERAL_TAG || it.tag == "androidx.compose.foundation.text.inlineContent"
    }.sortedBy { it.start }
    return AnnotatedString.Builder(this).apply {
        // A CSS cursive declaration selects the same pinned decorative font as settings.
        spanStyles.filter { it.item.fontFamily == FontFamily.Cursive }.forEach {
            addStyle(SpanStyle(fontFamily = fonts.handwriting), it.start, it.end)
        }
        var blockedIndex = 0
        for (cluster in text.textClusterRanges()) {
            val offset = cluster.first
            val end = cluster.last + 1
            while (blockedIndex < blocked.size && blocked[blockedIndex].end <= offset) blockedIndex++
            val block = blocked.getOrNull(blockedIndex)
            if (block != null && block.start < end) continue
            val cp = Character.codePointAt(text, offset)
            // Never force a font on only one half of a joiner sequence or IVS.
            // Variation selectors and authored combination marks stay with the base.
            var cursor = offset + Character.charCount(cp)
            var simpleCluster = true
            while (cursor < end) {
                val next = Character.codePointAt(text, cursor)
                if (!isClusterExtension(next) || next in 0xFE00..0xFE0F || next in 0xE0100..0xE01EF) simpleCluster = false
                cursor += Character.charCount(next)
            }
            if (!simpleCluster) continue
            val family = when (symbolFontRole(cp)) {
                SymbolFontRole.MATH -> fonts.math
                SymbolFontRole.SYMBOLS -> fonts.symbols
                null -> null
            }
            if (family != null) addStyle(SpanStyle(fontFamily = family), offset, end)
        }
    }.toAnnotatedString()
}
