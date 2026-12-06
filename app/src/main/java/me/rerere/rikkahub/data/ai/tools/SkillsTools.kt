package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.files.SkillFrontmatterParser
import me.rerere.rikkahub.data.files.SkillMetadata
import me.rerere.rikkahub.data.files.SkillPaths

internal const val SKILL_TOOL_NAME = "use_skill"

fun createSkillTools(
    enabledSkills: Set<String>,
    allSkills: List<SkillMetadata>,
): List<Tool> {
    val available = allSkills.filter { it.name in enabledSkills }
    if (available.isEmpty()) return emptyList()

    return listOf(
        Tool(
            name = SKILL_TOOL_NAME,
            description = "Discover enabled skills by omitting name, or load one by name for specialized instructions. Optional path reads a linked supporting file within that skill. Does not enable skills or execute scripts.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("name", buildJsonObject {
                            put("type", "string")
                            put("description", "Optional name from the enabled-skill catalog; omit name to list names and descriptions.")
                        })
                        put("path", buildJsonObject {
                            put("type", "string")
                            put(
                                "description",
                                "Optional relative path to a file inside the skill directory. Omit to read the default SKILL.md instructions. Only use paths extracted from Markdown links in the SKILL.md content. Do NOT guess or infer paths."
                            )
                        })
                    }
                )
            },
            execute = {
                val fields = it as? JsonObject ?: error("Expected a JSON object")
                require(fields.keys.all { key -> key in setOf("name", "path") }) { "Unknown skill parameter" }
                fun text(key: String): String? = fields[key]?.let { value ->
                    require(value is JsonPrimitive && value.isString) { "$key must be text" }
                    value.content
                }
                val name = text("name")
                val path = text("path")
                if (name == null) {
                    require(path == null) { "path requires a skill name" }
                    return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                        put("snapshot_scope", "current_request")
                        put("skills", buildJsonArray { available.forEach { skill -> add(buildJsonObject {
                            put("name", skill.name); put("description", skill.description)
                        }) } })
                    }.toString()))
                }
                val skill = available.firstOrNull { skill -> skill.name == name }
                    ?: error("Skill '$name' is not available. Available skills: ${available.joinToString { it.name }}")
                val content = if (path.isNullOrBlank()) {
                    require(skill.skillFile.exists()) { "Skill '$name' not found" }
                    SkillFrontmatterParser.extractBody(skill.skillFile.readText())
                } else {
                    val target = SkillPaths.resolveSkillFile(skill.skillDir, path)
                        ?: error("Path '$path' is outside the skill directory")
                    require(target.exists()) { "File '$path' not found in skill '$name'" }
                    target.readText()
                }
                listOf(UIMessagePart.Text(content))
            }
        )
    )
}
