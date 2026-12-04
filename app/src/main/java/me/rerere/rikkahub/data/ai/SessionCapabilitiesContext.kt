package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.SESSION_CAPABILITIES_TOOL_NAME
import me.rerere.rikkahub.data.ai.tools.CURRENT_CAPABILITY_TOOL_NAMES
import me.rerere.rikkahub.data.ai.tools.RESERVED_CAPABILITY_TOOL_NAMES
import me.rerere.rikkahub.data.ai.tools.CapabilityCategory

/** Refresh only the app's read-only capability query in the request copy.
 * Persisted history, IDs, approvals, image tasks and other tool outputs stay intact.
 * Run after message transforms, including on stream recovery, so old snapshots
 * cannot reappear when the user enables/disables a feature between turns. */
internal suspend fun List<UIMessage>.withCurrentSessionCapabilities(
    capabilityTool: Tool?,
): List<UIMessage> {
    require(capabilityTool == null || capabilityTool.name == SESSION_CAPABILITIES_TOOL_NAME)
    return refreshCapabilityQueries(listOfNotNull(capabilityTool).associateBy(Tool::name), setOf(SESSION_CAPABILITIES_TOOL_NAME))
}

internal suspend fun List<UIMessage>.withCurrentCapabilityTools(capabilityTools: List<Tool>): List<UIMessage> {
    require(capabilityTools.all { it.name in CURRENT_CAPABILITY_TOOL_NAMES })
    require(capabilityTools.map(Tool::name).distinct().size == capabilityTools.size)
    return refreshCapabilityQueries(capabilityTools.associateBy(Tool::name), RESERVED_CAPABILITY_TOOL_NAMES + CURRENT_CAPABILITY_TOOL_NAMES)
}

private suspend fun List<UIMessage>.refreshCapabilityQueries(
    tools: Map<String, Tool>,
    refreshNames: Set<String>,
): List<UIMessage> {
    if (none { message -> message.getTools().any { it.toolName in refreshNames && it.isExecuted } }) return this

    fun unavailable(reason: String) = listOf(UIMessagePart.Text(buildJsonObject {
        put("snapshot_scope", "historical_not_current")
        put("status", "unavailable")
        put("reason", reason)
        put("instruction", "Do not infer current feature availability from this historical query or earlier assistant statements. Use current tool declarations; query again if discovery is available.")
    }.toString()))

    val snapshots = mutableMapOf<Pair<String, String>, List<UIMessagePart>>()
    return map { message ->
        val parts = message.parts.map { part ->
            if (part !is UIMessagePart.Tool || part.toolName !in refreshNames || !part.isExecuted) part
            else {
                val key = part.toolName to part.input
                val capabilityTool = tools[part.toolName]
                val output = snapshots[key] ?: (if (part.toolName == SESSION_CAPABILITIES_TOOL_NAME &&
                    capabilityTool == null && tools.isNotEmpty()) {
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("snapshot_scope", "current_request")
                        put("status", "replaced_by_category_queries")
                        put("query_tools", buildJsonObject {
                            CapabilityCategory.entries.filter { it.queryTool in tools }.forEach { put(it.id, it.queryTool) }
                        })
                        put("instruction", "The aggregate query was replaced. Query the matching category for current capabilities; do not reuse old enabled flags.")
                    }.toString()))
                } else if (capabilityTool == null) {
                    unavailable("Capability discovery is not available in this request.")
                } else {
                    try {
                        capabilityTool.execute(part.inputAsJson())
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Never silently send stale enabled/disabled flags on refresh failure.
                        unavailable("The current capability snapshot could not be refreshed.")
                    }
                }).also { snapshots[key] = it }
                if (output == part.output) part else part.copy(output = output)
            }
        }
        if (parts == message.parts) message else message.copy(parts = parts)
    }
}
