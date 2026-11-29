package me.rerere.rikkahub.utils

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class EmojiUtilsTest {
    private fun emoji(vararg codes: String) = Emoji(codes.joinToString(), EmojiUtils.codeToEmoji(codes.toList()), codes.toList())

    @Test fun pinnedCatalogRetainsQualifiedSequencesAndAllCodePoints() {
        val catalog = EmojiUtils.parseEmojiJson(File("src/main/assets/emoji/categories.with.modifiers.min.json").readText())
        assertEquals("18.0.0", catalog.version)
        val entries = catalog.categories.flatMap { it.subCategories }.flatMap { it.emojis }
        assertTrue(entries.size > 3790)
        assertEquals(entries.size, entries.map { it.emoji }.distinct().size)
        entries.forEach { assertEquals(it.emoji, EmojiUtils.codeToEmoji(it.code)) }
        assertTrue(entries.any { it.code == listOf("1FAEB") })
        assertTrue(entries.any { "200D" in it.code })
        assertSame(catalog.getAllEmojiVariants(), catalog.getAllEmojiVariants())
    }

    @Test fun groupingMatchesSkinToneFamiliesAcrossVariationSelectorsWithoutLosingComponents() {
        val base = emoji("261D", "FE0F")
        val toned = emoji("261D", "1F3FD")
        assertTrue(EmojiUtils.areEmojiVariants(base, toned))
        val component = emoji("1F3FB")
        val component2 = emoji("1F3FF")
        val groups = EmojiUtils.groupEmojisByVariants(listOf(toned, base, toned, component, component2))
        assertEquals(3, groups.size)
        assertEquals(listOf(base, toned), groups[base])
        assertEquals(listOf(component), groups[component])
    }

    @Test fun groupingPreservesGenderAndSortsBothPeoplesTones() {
        val woman = emoji("1F469", "200D", "1F4BB")
        val man = emoji("1F468", "200D", "1F4BB")
        assertFalse(EmojiUtils.areEmojiVariants(woman, man))
        val a = emoji("1FAF1", "1F3FB", "200D", "1FAF2", "1F3FF")
        val b = emoji("1FAF1", "1F3FB", "200D", "1FAF2", "1F3FC")
        val groups = EmojiUtils.groupEmojisByVariants(listOf(a, b, woman, man))
        assertEquals(listOf(b, a), groups.values.first())
    }
}
