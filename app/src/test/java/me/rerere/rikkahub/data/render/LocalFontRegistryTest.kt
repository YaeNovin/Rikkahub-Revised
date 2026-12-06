package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class LocalFontRegistryTest {
    private val assets = File("src/main/assets")

    @Test fun `model font contracts use only concrete ids without redundant display or unselectable fields`() {
        val contract = LocalFontStyles.capabilities(LocalFontRegistry.bundled())
        assertEquals("bundled_original_font", contract["glyph_source"]!!.jsonPrimitive.content)
        contract["fonts"]!!.jsonArray.forEach { item ->
            val font = item.jsonObject
            assertFalse(font.keys.any { it in setOf("name", "weights", "availability", "glyph_source") })
            val style = LocalFontStyle.entries.single { it.id == font["id"]!!.jsonPrimitive.content }
            assertEquals(style, LocalFontRegistry.bundled().resolve(font["id"]!!.jsonPrimitive.content))
            assertEquals(style.description, font["description"]!!.jsonPrimitive.content)
            assertEquals(style.shapingLocale, font["shaping_locale"]!!.jsonPrimitive.content)
            assertEquals(style.languageScope != "unrestricted", font["lang_required"]!!.jsonPrimitive.boolean)
            assertTrue(font["limitations"]!!.jsonArray.isNotEmpty())
            assertTrue(font["example"]!!.jsonPrimitive.content.contains("data-font=\"${style.id}\""))
        }
    }

    @Test fun `generated catalog matches canonical metadata including chosen Chinese Regular files`() {
        val data = Json.parseToJsonElement(assets.resolve("html/renderers/local-fonts-manifest.json").readText()).jsonObject
        val fonts = data["fonts"]!!.jsonArray
        assertEquals(LocalFontStyle.entries.size, fonts.size)
        fonts.forEach { item ->
            val f = item.jsonObject
            val font = LocalFontStyle.entries.single { it.id == f["id"]!!.jsonPrimitive.content }
            assertEquals(font.title, f["name"]!!.jsonPrimitive.content)
            assertEquals(font.version, f["version"]!!.jsonPrimitive.content)
            assertEquals(font.description, f["description"]!!.jsonPrimitive.content)
            assertEquals(font.asset, f["asset"]!!.jsonPrimitive.content)
            assertEquals(font.sha256, f["sha256"]!!.jsonPrimitive.content)
            assertEquals(font.bytes, f["bytes"]!!.jsonPrimitive.long)
            assertEquals(font.weightMin, f["weightMin"]!!.jsonPrimitive.int)
            assertEquals(font.weightMax, f["weightMax"]!!.jsonPrimitive.int)
            assertEquals(font.bundled, f["delivery"]!!.jsonPrimitive.content == "bundled")
        }
        assertEquals("html/renderers/fonts/LXGWWenKaiGB-Regular.ttf", LocalFontStyle.WENKAI_GB.asset)
        assertEquals("html/renderers/fonts/LXGWWenKaiTC-Regular.ttf", LocalFontStyle.WENKAI_TC.asset)
        assertTrue(LocalFontStyle.WENKAI_TC.bundled)
        assertTrue(LocalFontStyle.WENKAI_TC.description.contains("distinct codepoints"))
    }

    @Test fun `planned disabled missing and corrupt fonts cannot be discovered or resolved`() {
        val opened = mutableListOf<String>()
        val registry = LocalFontRegistry.verifyAssets { path -> opened += path; assets.resolve(path).inputStream() }
        assertEquals(LocalFontStyle.entries.map { it.asset }, opened)
        assertEquals(LocalFontStyle.entries, registry.available)
        assertEquals(LocalFontStyle.WENKAI_GB, registry.resolve("lxgw-wenkai-gb"))
        assertEquals(LocalFontStyle.WENKAI_TC, registry.resolve("lxgw-wenkai-tc"))
        assertEquals(LocalFontStyle.CAVEAT, registry.resolve(" CAVEAT "))
        val bad = listOf(LocalFontRegistry.verifyAssets { throw java.io.FileNotFoundException(it) },
            LocalFontRegistry.verifyAssets { ByteArrayInputStream(ByteArray(LocalFontStyle.CAVEAT.bytes.toInt())) },
            LocalFontRegistry.verifyAssets { ByteArrayInputStream(ByteArray(LocalFontStyle.CAVEAT.bytes.toInt()+1)) },
            registry.withDisabled(LocalFontStyle.entries.toSet()))
        for (snapshot in bad) {
            assertTrue(snapshot.available.isEmpty()); assertTrue(snapshot.aliases.isEmpty()); assertNull(snapshot.resolve("caveat"))
            assertTrue(LocalFontStyles.capabilities(snapshot)["fonts"]!!.jsonArray.isEmpty())
        }
        assertEquals(registry, LocalFontRegistry.bundled())
    }
}
