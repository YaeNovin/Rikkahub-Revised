package me.rerere.rikkahub.data.ai.tools

import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.files.SkillMetadata
import org.junit.Assert.*
import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SkillsToolsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test fun `skills are listed on demand without reading their files or advertising disabled skills`() = runBlocking {
        val available = SkillMetadata("enabled", "Read fixture data", skillDir = tempFolder.newFolder("enabled"))
        val disabled = SkillMetadata("disabled", "Must not be listed", skillDir = tempFolder.newFolder("disabled"))
        val tool = createSkillTools(setOf("enabled"), listOf(available, disabled)).single()
        assertEquals("", tool.systemPrompt(me.rerere.ai.provider.Model(), emptyList()))
        val output = Json.parseToJsonElement((tool.execute(buildJsonObject {}).single() as UIMessagePart.Text).text).jsonObject
        assertEquals("enabled", output["skills"]!!.jsonArray.single().jsonObject["name"]!!.jsonPrimitive.content)
        assertFalse(output.toString().contains("disabled"))
        assertTrue(runCatching { tool.execute(buildJsonObject { put("path", "SKILL.md") }) }.isFailure)
        assertTrue(runCatching { tool.execute(buildJsonObject { put("name", "disabled") }) }.isFailure)
        assertTrue(runCatching { tool.execute(buildJsonObject { put("name", 42) }) }.isFailure)
    }

    @Test
    fun `use_skill reads metadata directory when display name differs`() = runBlocking {
        val skillDir = tempFolder.newFolder("directory-name")
        skillDir.resolve("SKILL.md").writeText(
            """
                ---
                name: Display Name
                description: Test skill
                ---
                Skill instructions
            """.trimIndent()
        )
        val tool = createSkillTools(
            enabledSkills = setOf("Display Name"),
            allSkills = listOf(
                SkillMetadata(
                    name = "Display Name",
                    description = "Test skill",
                    skillDir = skillDir,
                )
            ),
        ).single()

        val result = tool.execute(
            buildJsonObject {
                put("name", "Display Name")
            }
        )

        assertEquals("Skill instructions", (result.single() as UIMessagePart.Text).text)
    }
}
