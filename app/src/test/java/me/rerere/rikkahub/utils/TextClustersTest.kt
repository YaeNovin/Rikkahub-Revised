package me.rerere.rikkahub.utils

import org.junit.Assert.*
import org.junit.Test

class TextClustersTest {
    @Test fun `truncation retains old UTF16 budget without cutting shaping clusters`() {
        for (cluster in listOf("𛀆", "𠮷", "e\u0301", "𛀆\u3099", "辻\uDB40\uDD00", "👩🏽‍💻", "🇨🇳", "1️⃣", "ᚷ\u200dᚨ", "क्ष", "क्\u200dष")) {
            val source = "A${cluster}Z"
            for (cut in 1 until 1 + cluster.length) assertEquals("$cluster at $cut", "A", source.takeTextClusters(cut))
            assertEquals("A$cluster", source.takeTextClusters(1 + cluster.length))
            assertEquals(source, source.takeTextClusters(source.length))
            assertEquals(listOf(0 until 1, 1 until 1 + cluster.length, 1 + cluster.length until source.length), source.textClusterRanges())
        }
    }

    @Test fun `zero and whitespace do not change source normalization or offsets`() {
        assertEquals("", "𠮷".takeTextClusters(1))
        assertEquals("", "text".takeTextClusters(0))
        assertEquals("A\r\n", "A\r\nB".takeTextClusters(3))
        assertEquals("A", "A\r\nB".takeTextClusters(2))
        val original = "e\u0301 辻\uDB40\uDD00"
        assertSame(original, original.takeTextClusters(99))
    }
}
