package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class InlineContentMetricsTest {
    @Test fun inlineObjectsUsePerLineMetricsWithoutTrimming() {
        val original = TextStyle(fontSize = 20.sp, lineHeight = 24.sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))
        val fitted = original.withInlineContentMetrics(true)
        assertEquals(TextUnit.Unspecified, fitted.lineHeight)
        assertEquals(LineHeightStyle.Alignment.Center, fitted.lineHeightStyle!!.alignment)
        assertEquals(LineHeightStyle.Mode.Minimum, fitted.lineHeightStyle!!.mode)
        assertEquals(LineHeightStyle.Trim.None, fitted.lineHeightStyle!!.trim)
        assertSame(original, original.withInlineContentMetrics(false))
    }

    @Test fun generateProductionPagesForLineCollisionChecks() {
        val formulas = listOf(
            "\\(\\displaystyle\\int\\limits_{-\\infty}^{+\\infty}e^{-x^2}\\,dx\\)",
            "\\(\\displaystyle\\sum_{i=0}^{n}\\frac{1}{i+1}\\)",
            "\\(\\displaystyle\\prod_{k=1}^{n}k\\)",
            "\\(\\ce{N2 + 3H2 <=>[\\Delta][Fe] 2NH3}\\)",
            "<ruby>汉字<rt>hàn zì</rt></ruby>",
            "<ruby data-position=\"under\">言葉<rt>ことば</rt></ruby>",
            "<ruby>汉字<rt>hàn zì</rt></ruby> 和 \\(\\sum_{i=0}^{n}i\\) 与 \\ce{Fe^{3+}}",
        )
        val source = formulas.joinToString("\n\n") { "PREVIOUS 上一行正文 ABC  \n中间 $it 后文  \nFOLLOWING 下一行正文 XYZ" }
        val markup = academicProseHtml(buildMarkdownDocument(source).body().childNodes(), LinguisticRenderingSettings(), true)
            .replace("PREVIOUS 上一行正文 ABC", "<span class=\"probe-before\">上一行正文 ABC</span>")
            .replace("FOLLOWING 下一行正文 XYZ", "<span class=\"probe-after\">下一行正文 XYZ</span>")
        assertEquals("All mathematical and annotated chemical fixtures must actually render", 6, Jsoup.parseBodyFragment(markup).select(".prose-math").size)
        val directory = File("build/reports/inline-metrics").apply { mkdirs() }
        for (size in listOf(12f, 16f, 24f, 32f)) for ((name, colors) in listOf("light" to lightColorScheme(), "dark" to darkColorScheme())) {
            directory.resolve("metrics-$name-${size.toInt()}.html").writeText(
                buildAcademicProseMarkupPage(markup, colors, fontSize = size))
        }
    }
}
