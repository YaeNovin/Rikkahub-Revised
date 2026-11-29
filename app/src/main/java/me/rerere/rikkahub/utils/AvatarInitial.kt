package me.rerere.rikkahub.utils

import android.icu.text.BreakIterator
import androidx.emoji2.text.EmojiCompat
import java.util.Locale

/** Keep surrogate pairs, combining marks and known ZWJ/flag sequences intact. */
internal fun avatarInitial(text: String): String {
    if (text.isEmpty()) return ""
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
    var end = iterator.next().takeIf { it != BreakIterator.DONE } ?: text.length
    if (EmojiCompat.isConfigured()) {
        val compat = EmojiCompat.get()
        if (compat.loadState == EmojiCompat.LOAD_STATE_SUCCEEDED) {
            val emojiEnd = compat.getEmojiEnd(text, 0)
            if (emojiEnd > end) end = emojiEnd
        }
    }
    return text.substring(0, end).uppercase(Locale.ROOT)
}
