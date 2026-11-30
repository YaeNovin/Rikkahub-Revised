package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class TracerySpecTest {
    private fun rejected(source: String) = assertTrue(source.take(100),runCatching { compileTracerySpec(source) }.isFailure)

    @Test fun `bare and wrapped grammars preserve Unicode actions and fixed seed`() {
        val wrapped=compileTracerySpec(TRACERY_EXAMPLE)
        assertEquals(42,wrapped["seed"]!!.jsonPrimitive.int)
        assertTrue(wrapped["grammar"]!!.jsonObject["origin"]!!.jsonArray[0].jsonPrimitive.content.contains("[主角:#名字#]"))
        val bare=compileTracerySpec("""{"origin":"#词#","词":["风","月"]}""")
        assertEquals("#词#",bare["grammar"]!!.jsonObject["origin"]!!.jsonArray.single().jsonPrimitive.content)
        assertEquals(3,bare["count"]!!.jsonPrimitive.int)
    }

    @Test fun `missing starts callbacks objects and prototype names cannot become grammars`() {
        for (source in listOf("function(){return 'story'}","[]","{}","""{"origin":1}""","""{"origin":[]}""",
            """{"origin":{"callback":"run"}}""","""{"origin":"x","constructor":"bad"}""",
            """{"origin":"x","hasOwnProperty":"bad"}""","""{"other":"missing origin"}""",
            """{"version":1,"grammar":{"origin":"ok"},"script":"evil"}""")) rejected(source)
    }

    @Test fun `count seed and source budgets are enforced before any worker starts`() {
        for (source in listOf(TRACERY_EXAMPLE.replace("\"count\":3","\"count\":9"),TRACERY_EXAMPLE.replace("\"seed\":42","\"seed\":2147483648"),
            TRACERY_EXAMPLE.replace("\"seed\":42","\"seed\":\"42\""),TRACERY_EXAMPLE+" ".repeat(MAX_TRACERY_SOURCE_CHARS),
            """{"origin":"${"x".repeat(4097)}"}""")) rejected(source)
        val rules=buildJsonObject { put("origin",buildJsonArray { repeat(65) { add("x") } }) }
        rejected(rules.toString())
    }

    @Test fun `delimiters and nested action budgets reject incomplete streamed source`() {
        for (text in listOf("#unclosed","[x:y", "]extra", "[".repeat(13)+"]".repeat(13)))
            rejected(buildJsonObject { put("origin",text) }.toString())
        val escaped=compileTracerySpec(buildJsonObject { put("origin","\\#literal\\# 和 \\[文字\\]") }.toString())
        assertTrue(escaped["grammar"]!!.jsonObject["origin"]!!.jsonArray.single().jsonPrimitive.content.contains("\\#literal"))
        // Productive recursion is a runtime decision; it must be bounded in the actual engine.
        assertNotNull(compileTracerySpec("""{"origin":["结束","#origin#"]}"""))
    }

    @Test fun `custom start and minimum signed seed retain their exact values`() {
        val source="""{"version":1,"start":"诗","seed":-2147483648,"count":1,"grammar":{"诗":"春风"}}"""
        val data=compileTracerySpec(source)
        assertEquals(Int.MIN_VALUE,data["seed"]!!.jsonPrimitive.int)
        assertEquals("诗",data["start"]!!.jsonPrimitive.content)
    }

    @Test fun `actual vendor source metadata and full original license match packaged hashes`() {
        val root=File("src/main/assets/html/renderers/tracery-v1")
        val manifest=Json.parseToJsonElement(root.resolve("manifest.json").readText()).jsonObject
        assertEquals("tracery-grammar",manifest["package"]!!.jsonPrimitive.content)
        assertEquals("2.8.4",manifest["version"]!!.jsonPrimitive.content)
        for (entry in manifest["files"]!!.jsonArray.map { it.jsonObject }) {
            val file=root.resolve(entry["path"]!!.jsonPrimitive.content)
            val digest=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            assertEquals(file.path,entry["sha256"]!!.jsonPrimitive.content,digest)
        }
        assertTrue(root.resolve("galaxykate-Apache-2.0.txt").readText().contains("Apache License"))
    }
}
