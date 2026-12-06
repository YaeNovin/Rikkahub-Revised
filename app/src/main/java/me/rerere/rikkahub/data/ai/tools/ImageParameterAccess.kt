package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

/** Request-local schema expansion. Restoring explicit current-turn query results
 * reads local history only; it never executes a query or grants another model's fields. */
internal class ImageParameterAccess(messages: List<UIMessage> = emptyList()) {
    private val grants = mutableMapOf<String, MutableSet<String>>()

    init {
        val start = messages.indexOfLast { it.role == MessageRole.USER }
        if (start >= 0) messages.drop(start + 1).flatMap(UIMessage::getTools)
            .filter { it.toolName == IMAGE_PARAMETERS_TOOL_NAME && it.isExecuted }.forEach { tool ->
                tool.output.filterIsInstance<UIMessagePart.Text>().forEach { text ->
                    val result = runCatching { Json.parseToJsonElement(text.text) as? JsonObject }.getOrNull()
                    val id = (result?.get("configuration_id") as? JsonPrimitive)?.takeIf { it.isString }?.content
                    val fields = result?.get("parameters") as? JsonObject
                    if (id != null && fields != null && result?.isCurrentImageParameterResult() == true) allow(id, fields.keys +
                        if ((result["output_format"] as? JsonPrimitive)?.isString == true) setOf("output_format") else emptySet())
                }
            }
    }

    fun allow(configuration: String, fields: Set<String>) { grants.getOrPut(configuration, ::mutableSetOf).addAll(fields) }
    fun contains(configuration: String, field: String) = field in grants[configuration].orEmpty()
}
