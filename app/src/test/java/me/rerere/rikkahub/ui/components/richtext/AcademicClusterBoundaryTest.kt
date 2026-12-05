package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class AcademicClusterBoundaryTest {
    private fun clean(source: String) = Jsoup.parseBodyFragment(academicProseHtml(
        Jsoup.parseBodyFragment(source).body().childNodes(), LinguisticRenderingSettings(), true))

    @Test fun `note witness and gap budgets drop incomplete clusters while preserving original note source`() {
        for (cluster in listOf("𛀆", "e\u0301", "辻\uDB40\uDD00", "👩🏽‍💻", "ᚷ\u200dᚨ")) {
            val number = "n".repeat(39) + cluster + "end"
            val note = clean("<note n='$number'>Body</note>")
            assertEquals("〔${"n".repeat(39)}〕", note.selectFirst("summary")!!.text())
            val original = String(Base64.getDecoder().decode(note.selectFirst("details")!!.attr("data-rikka-note-source")))
            assertTrue(original.contains(number))
            val gap = clean("<gap extent='${"x".repeat(23)}${cluster}end'/>")
            assertEquals("〔缺文${"x".repeat(23)}〕", gap.text())
            val source = "<app><lem>${"l".repeat(239)}${cluster}end</lem><rdg wit='${"w".repeat(239)}${cluster}end'>Other</rdg></app>"
            val html = clean(source)
            assertTrue(html.selectFirst(".reading")!!.text().startsWith("w".repeat(239)))
            assertFalse(html.selectFirst(".reading")!!.text().contains(cluster))
            val encoded = Base64.getEncoder().encodeToString(source.toByteArray())
            assertEquals("l".repeat(239), academicNotePreview(encoded, LinguisticRenderingSettings(), true)!!.title)
        }
    }
}
