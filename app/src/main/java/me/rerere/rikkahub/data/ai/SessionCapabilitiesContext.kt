package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import kotlin.uuid.Uuid

internal fun List<UIMessage>.withCurrentSessionCapabilities(
    capabilityTool: Tool?,
    currentUserMessageId: Uuid? = lastOrNull { it.role == MessageRole.USER }?.id,
): List<UIMessage> {
    require(capabilityTool == null || capabilityTool.name == SESSION_CAPABILITIES_TOOL_NAME)
    return compactCapabilityQueries(setOfNotNull(capabilityTool?.name), setOf(SESSION_CAPABILITIES_TOOL_NAME), currentUserMessageId)
}

internal fun List<UIMessage>.withCurrentCapabilityTools(
    capabilityTools: List<Tool>,
    currentUserMessageId: Uuid? = lastOrNull { it.role == MessageRole.USER }?.id,
): List<UIMessage> {
    require(capabilityTools.all { it.name in CURRENT_CAPABILITY_TOOL_NAMES })
    require(capabilityTools.map(Tool::name).distinct().size == capabilityTools.size)
    return compactCapabilityQueries(capabilityTools.map(Tool::name).toSet(), RESERVED_CAPABILITY_TOOL_NAMES + CURRENT_CAPABILITY_TOOL_NAMES, currentUserMessageId)
}

/** Prepare only the outgoing copy, including on reconnect. Never execute a query
 * implicitly. Keep explicitly obtained results in the current user turn; old
 * catalogs become small markers so a model must query for current parameters.
 * Pending calls, approvals, call IDs, opaque metadata and real task results survive. */
private fun List<UIMessage>.compactCapabilityQueries(
    available: Set<String>, queryNames: Set<String>, currentUserMessageId: Uuid?,
): List<UIMessage> {
    val userTurn = indexOfLast { it.id == currentUserMessageId && it.role == MessageRole.USER }
    var changed = false
    val result = mapIndexed { index, message ->
        val parts = message.parts.map { part ->
            val staleImageParameters = part is UIMessagePart.Tool && part.toolName == IMAGE_PARAMETERS_TOOL_NAME &&
                part.output.filterIsInstance<UIMessagePart.Text>().any { text ->
                    val payload = runCatching { Json.parseToJsonElement(text.text) as? JsonObject }.getOrNull()
                    payload != null && ("parameters" in payload || "groups" in payload) && !payload.isCurrentImageParameterResult()
                }
            if (part !is UIMessagePart.Tool || part.toolName !in queryNames || !part.isExecuted ||
                part.toolName == SKILL_TOOL_NAME && runCatching { (part.inputAsJson() as? JsonObject)?.isEmpty() != true }.getOrDefault(true) ||
                userTurn >= 0 && index > userTurn && part.toolName in available && !staleImageParameters) part
            else {
                val output = listOf(UIMessagePart.Text(buildJsonObject {
                    put("snapshot_scope", "historical_not_current")
                    put("status", if (part.toolName in available) "query_again" else "unavailable")
                    if (part.toolName in available) put("query_tool", part.toolName)
                    put("instruction", "Use current tool declarations. Call the matching discovery tool to obtain current parameters; historical availability is not authoritative.")
                }.toString()))
                if (output == part.output) part else part.copy(output = output)
            }
        }
        if (parts == message.parts) message else message.copy(parts = parts).also { changed = true }
    }
    return if (changed) result else this
}
