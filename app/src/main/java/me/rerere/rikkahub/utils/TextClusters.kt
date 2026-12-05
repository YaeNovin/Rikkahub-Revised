package me.rerere.rikkahub.utils

import java.util.regex.Pattern

private val graphemes = Pattern.compile("\\X")

/** UTF-16 offsets, like Compose annotations. Never normalizes or rewrites source.
 * Keep joiner/virama sequences together even on older system Unicode tables.
 * This is a conservative shaping boundary, not a claimed fixed UAX29 version. */
internal fun String.textClusterRanges(): List<IntRange> {
    if (isEmpty()) return emptyList()
    val matcher = graphemes.matcher(this)
    val result = ArrayList<IntRange>()
    while (matcher.find()) {
        val start = matcher.start()
        val previous = result.lastOrNull()
        val before = if (start > 0) codePointBefore(start) else -1
        val next = codePointAt(start)
        val join = previous != null && (before == 0x200D || next == 0x200D || isClusterExtension(next) ||
            isShapingLinker(before))
        if (join) result[result.lastIndex] = previous!!.first until matcher.end()
        else result += start until matcher.end()
    }
    return result
}

internal fun isClusterExtension(cp: Int): Boolean {
    val type = Character.getType(cp)
    return type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
        type == Character.ENCLOSING_MARK.toInt() || cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF ||
        cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F
}

private fun isShapingLinker(cp: Int) = cp in shapingLinkers
private val shapingLinkers = setOf(0x094D, 0x09CD, 0x0A4D, 0x0ACD, 0x0B4D, 0x0BCD,
    0x0C4D, 0x0CCD, 0x0D3B, 0x0D3C, 0x0D4D, 0x0DCA, 0x0F84, 0x1039, 0x1714, 0x1734, 0x17D2,
    0x1A60, 0x1B44, 0x1BAA, 0x1BAB, 0xA806, 0xA82C, 0xA8C4, 0xA953, 0xA9C0, 0xAAF6, 0xABED,
    0x10A3F, 0x11046, 0x1107F, 0x110B9, 0x11133, 0x11134, 0x111C0, 0x11235, 0x112EA, 0x1134D,
    0x11442, 0x114C2, 0x115BF, 0x1163F, 0x116B6, 0x1172B, 0x11839, 0x1193D, 0x119E0, 0x11A34,
    0x11A47, 0x11A99, 0x11C3F, 0x11D44, 0x11D45, 0x11D97)

/** Retain the old UTF-16 size budget, rounding down to a complete shaping cluster. */
internal fun String.takeTextClusters(maxUtf16: Int): String {
    require(maxUtf16 >= 0)
    if (length <= maxUtf16) return this
    val end = textClusterRanges().lastOrNull { it.last < maxUtf16 }?.let { it.last + 1 } ?: 0
    return substring(0, end)
}
