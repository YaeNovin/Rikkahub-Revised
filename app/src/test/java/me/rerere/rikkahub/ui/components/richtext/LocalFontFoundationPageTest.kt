package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import org.junit.Test
import java.io.File

class LocalFontFoundationPageTest {
    @Test fun produceFontAndObjectMixingFixtures() {
        val source = """
            普通正文第一行。普通箭头 → 不应该变成整段公式。

            <span data-font="caveat">Handwritten Café, ffi flourishes and wrapping words.</span>

            第二段 <span data-font="caveat">A **bold** [link](https://example.test/font) with é</span> 正文。

            公式 ${'$'}\sum_{i=1}^{n} i${'$'}、${'$'}\int_0^1 x^2 dx${'$'} 与 <ruby>漢字<rt>かんじ</rt></ruby> 同行，下一行仍是正文。

            <span data-font="caveat">Do not override `code 𝓐` or <ruby>漢<rt>かん</rt></ruby> or /t͡ʃ/.</span>

            <span data-font="lxgw-wenkai-gb">简体候选仍未安装</span>；<span data-font="lxgw-wenkai-tc">繁體候選仍未安裝</span>。

            真眞 為爲 緒緖 臺台 裏裡 ｌＬ；𠮷 é 辻󠄀 葛󠄀 ᚷ‍ᚨ。

            Cross cluster: <span data-font="caveat">e</span>́；<span data-font="caveat">辻</span>󠄀；ᚷ<span data-font="caveat">‍ᚨ</span>。

            | Type | Contents |
            | --- | --- |
            | Font | <span data-font="caveat">Flourishes, wrapping words and Café.</span> |

            > <span data-font="caveat">Quoted handwritten words with a [link](https://example.test/quote).</span>

            ```html
            <span data-font="caveat">literal source</span>
            ```
        """.trimIndent()
        val dir = File("build/reports/font-foundation").apply { mkdirs() }
        for (dark in listOf(false, true)) {
            val colors = if (dark) darkColorScheme() else lightColorScheme()
            val name = if (dark) "dark" else "light"
            // Compose owns code/table/quote containers. The academic page receives
            // inline paragraphs; the whole-message preview tests the full GFM.
            dir.resolve("$name.html").writeText(buildAcademicProsePage(buildMarkdownDocument(source).body().children().filter { it.normalName() == "p" },
                LinguisticRenderingSettings(), true, colors))
            dir.resolve("preview-$name.html").writeText(buildMarkdownPreviewHtml(File("src/main/assets/html/mark.html").readText(), source, colors))
        }
    }
}
