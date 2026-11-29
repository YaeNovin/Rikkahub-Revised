package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SymbolTypographyPageTest {
    @Test fun pinnedFontsAndLicensesMatchTheirReviewedHashes() {
        val folder = File("src/main/assets/html/renderers/fonts")
        val manifest = Json.parseToJsonElement(folder.resolve("symbol-fonts-manifest.json").readText()).jsonObject
        assertEquals("18.0", manifest.getValue("emojiVersion").jsonPrimitive.content)
        assertEquals("1.7.0", manifest.getValue("emoji2Version").jsonPrimitive.content)
        manifest.getValue("files").jsonArray.forEach { item ->
            val entry = item.jsonObject
            val name = entry.getValue("file").jsonPrimitive.content
            val file = when (name) {
                "emoji-test.txt" -> null // source of the generated, qualified catalog
                "unicode-license.txt" -> File("src/main/assets/emoji/UNICODE-LICENSE.txt")
                "Caveat[wght].ttf" -> folder.resolve("Caveat.ttf")
                else -> folder.resolve(name)
            }
            if (file != null) assertEquals(name, entry.getValue("sha256").jsonPrimitive.content,
                MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) })
        }
    }

    @Test fun produceRealNativeAndPreviewPagesForBothThemesAndTypographyChoices() {
        val source = "艺术性 Unicode：𝓐 𝒜 𝔄 𝔸 𝕬 ℬ ℱ ℌ ℝ 𝙰。\n\n" +
            "Emoji：🫫 🫹 🫹🏽 🦋 😀 👩🏽‍💻 👨‍👩‍👧‍👦 🇨🇳 1️⃣ ☀️ ❤︎ ❤️。\n\n" +
            "Handwriting: Beautiful art, Café, Ελληνικά, Кириллица. 中文保留系统回退。\n\n" +
            "<ruby>漢<rt>かん</rt></ruby> /t͡ʃ/ ${'$'}\\mathcal{ABC}+\\mathfrak{xyz}${'$'}。\n\n" +
            "`𝓐 🫫 source`\n\n```text\n𝓐 🫫 code\n```"
        val dir = File("build/reports/symbol-typography").apply { mkdirs() }
        for (dark in listOf(false, true)) for (font in listOf(ChatFontFamily.DEFAULT, ChatFontFamily.HANDWRITING)) for (emoji in listOf(false, true)) {
            val name = "${if (dark) "dark" else "light"}-${font.name.lowercase()}-${if (emoji) "bundled" else "system"}"
            val colors = if (dark) darkColorScheme() else lightColorScheme()
            // Production sends academic prose nodes to this renderer; fenced blocks have
            // their own native renderer. The whole-message preview below tests real fences.
            val prose = buildMarkdownDocument(source.substringBefore("```text")).body().childNodes()
            dir.resolve("$name.html").writeText(buildAcademicProsePage(prose,
                LinguisticRenderingSettings(), true, colors, chatFont = font, bundledEmoji = emoji))
            dir.resolve("preview-$name.html").writeText(buildMarkdownPreviewHtml(File("src/main/assets/html/mark.html").readText(),
                source, colors, chatFont = font, bundledEmoji = emoji))
        }
    }
}
