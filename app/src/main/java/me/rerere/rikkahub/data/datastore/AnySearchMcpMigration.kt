package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.supportsNativeWebSearch
import me.rerere.rikkahub.data.ai.mcp.anySearchMcpServer
import me.rerere.rikkahub.data.ai.mcp.nextAnySearchMcpName
import me.rerere.rikkahub.data.ai.mcp.ANYSEARCH_BUILTIN_ID
import me.rerere.rikkahub.data.ai.mcp.ANYSEARCH_MCP_URL
import me.rerere.rikkahub.data.ai.mcp.McpServerConfig
import me.rerere.rikkahub.data.ai.mcp.anySearchApiKey
import me.rerere.rikkahub.data.ai.mcp.withAnySearchApiKey
import me.rerere.rikkahub.data.ai.mcp.isAnySearchMcp
import me.rerere.search.SearchServiceOptions
import java.util.UUID
import kotlin.uuid.Uuid

/** Runs before assistant MCP ids are validated, and also on settings import/update. */
internal fun Settings.withAnySearchMcp(): Settings {
    val legacy = searchServices.filterIsInstance<SearchServiceOptions.AnySearchOptions>()
    if (legacy.isEmpty()) return withFixedAnySearch()
    val selected = searchServices.getOrNull(searchServiceSelected)
    val servers = mcpServers.toMutableList()
    val migrated = mutableMapOf<Uuid, Uuid>()
    legacy.forEach { service ->
        // Old search allowed a key pool. Preserve each key as a separate MCP configuration;
        // MCP authentication is session-scoped, so only the first one is enabled/bound.
        val keys = service.apiKey.split(Regex("[\\s,]+"))
            .filter { it.isNotBlank() }.distinct().ifEmpty { listOf("") }
        keys.forEachIndexed { index, key ->
            var salt = 0
            var id = if (index == 0) service.id else migrationId(service.id, index, salt)
            while (servers.any { it.id == id }) id = migrationId(service.id, index, ++salt)
            val server = anySearchMcpServer(id, nextAnySearchMcpName(servers), key)
            servers += server.copy(commonOptions = server.commonOptions.copy(enable = index == 0 && selected?.id == service.id))
            if (index == 0) migrated[service.id] = id
        }
    }
    val remaining = searchServices.filterNot { it is SearchServiceOptions.AnySearchOptions }
        .ifEmpty { listOf(SearchServiceOptions.DEFAULT) }
    val selectedMcp = selected?.id?.let(migrated::get)
    return copy(
        searchServices = remaining,
        searchServiceSelected = remaining.indexOfFirst { it.id == selected?.id }.coerceAtLeast(0),
        mcpServers = servers,
        // These flags formerly routed unsupported protocols through the selected REST
        // service. Clear them so unbinding MCP cannot unexpectedly invoke another vendor.
        providers = if (selectedMcp == null) providers else providers.map { provider ->
            provider.copyProvider(models = provider.models.map { model ->
                if (BuiltInTools.Search in model.tools && !model.supportsNativeWebSearch(model.findProvider(providers))) {
                    model.copy(tools = model.tools - BuiltInTools.Search)
                } else model
            })
        },
        assistants = assistants.map { assistant ->
            val model = (assistant.chatModelId ?: chatModelId).let { id ->
                providers.asSequence().flatMap { it.models.asSequence() }.find { it.id == id }
            }
            val fallbackSearch = model != null && BuiltInTools.Search in model.tools &&
                !model.supportsNativeWebSearch(model.findProvider(providers))
            if (selectedMcp != null && (assistant.enableWebSearch || fallbackSearch)) {
                assistant.copy(enableWebSearch = false, mcpServers = assistant.mcpServers + selectedMcp)
            } else assistant
        },
    ).withFixedAnySearch()
}

/** Keep existing credentials/tool snapshots and assistant bindings when pinning the built-in row. */
private fun Settings.withFixedAnySearch(): Settings {
    val existing = mcpServers.firstOrNull { it.id == ANYSEARCH_BUILTIN_ID }
        ?: mcpServers.firstOrNull { it.isAnySearchMcp() }
    val server = when (existing) {
        is McpServerConfig.StreamableHTTPServer -> existing.copy(id = ANYSEARCH_BUILTIN_ID, url = ANYSEARCH_MCP_URL)
        null -> anySearchMcpServer(id = ANYSEARCH_BUILTIN_ID).let { it.copy(commonOptions = it.commonOptions.copy(enable = false)) }
        else -> anySearchMcpServer(id = ANYSEARCH_BUILTIN_ID).copy(commonOptions = existing.commonOptions)
    }.withAnySearchApiKey(existing?.anySearchApiKey().orEmpty())
    val rest = mcpServers.filterNot { it.id == ANYSEARCH_BUILTIN_ID || it.id == existing?.id }
    val name = existing?.commonOptions?.name ?: nextAnySearchMcpName(rest)
    return copy(
        mcpServers = listOf(server.copy(commonOptions = server.commonOptions.copy(name = name))) + rest,
        assistants = assistants.map { assistant ->
            if (existing != null && existing.id != ANYSEARCH_BUILTIN_ID && existing.id in assistant.mcpServers)
                assistant.copy(mcpServers = assistant.mcpServers - existing.id + ANYSEARCH_BUILTIN_ID)
            else assistant
        },
    )
}

private fun migrationId(source: Uuid, index: Int, salt: Int): Uuid = Uuid.parse(
    UUID.nameUUIDFromBytes("anysearch-mcp:$source:$index:$salt".toByteArray(Charsets.UTF_8)).toString()
)
