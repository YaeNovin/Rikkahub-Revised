package me.rerere.rikkahub.data.ai.mcp

import java.net.URI
import kotlin.uuid.Uuid

/** Official hosted service. Tool names and schemas are discovered by the MCP SDK. */
const val ANYSEARCH_MCP_URL = "https://api.anysearch.com/mcp"
val ANYSEARCH_BUILTIN_ID: Uuid = Uuid.parse("b6f4d8b2-5f98-4d63-9d31-2a4a94654d0a")
fun McpServerConfig.isBuiltInAnySearch(): Boolean = id == ANYSEARCH_BUILTIN_ID

fun anySearchMcpServer(
    id: Uuid = Uuid.random(),
    name: String = "AnySearch",
    apiKey: String = "",
): McpServerConfig.StreamableHTTPServer = McpServerConfig.StreamableHTTPServer(
    id = id,
    commonOptions = McpCommonOptions(name = name),
    url = ANYSEARCH_MCP_URL,
).withAnySearchApiKey(apiKey)

fun McpServerConfig.isAnySearchMcp(): Boolean = this is McpServerConfig.StreamableHTTPServer &&
    runCatching {
        val uri = URI(url.trim())
        uri.scheme.equals("https", true) && uri.host.equals("api.anysearch.com", true) &&
            uri.port in listOf(-1, 443) && uri.rawPath.trimEnd('/') == "/mcp" &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
    }.getOrDefault(false)

fun McpServerConfig.anySearchApiKey(): String = commonOptions.headers
    .firstOrNull { it.first.equals("Authorization", true) }?.second
    ?.replaceFirst(Regex("^Bearer\\s+", RegexOption.IGNORE_CASE), "")?.trim().orEmpty()

/** Blank means anonymous: never send an empty Bearer token or duplicate auth headers. */
fun McpServerConfig.withAnySearchApiKey(apiKey: String): McpServerConfig.StreamableHTTPServer {
    require(isAnySearchMcp())
    val key = apiKey.trim()
    val headers = commonOptions.headers.filterNot {
        it.first.equals("Authorization", true) || it.first.equals("X-Anysearch-Client", true)
    } + listOf("X-Anysearch-Client" to "mcp/1.0.0") +
        if (key.isEmpty()) emptyList() else listOf("Authorization" to "Bearer $key")
    return (this as McpServerConfig.StreamableHTTPServer).copy(
        commonOptions = commonOptions.copy(headers = headers, oauth = null),
    )
}

fun McpServerConfig.hasValidAnySearchApiKey(): Boolean = !isAnySearchMcp() ||
    anySearchApiKey().none { it.isWhitespace() || it == ',' }

/** Only advertise tools actually present in this request's registered tool snapshot. */
internal fun List<McpServerConfig>.anySearchToolNames(bound: Set<Uuid>, registered: Set<String>): List<String> =
    filter { it.id in bound && it.commonOptions.enable && it.isAnySearchMcp() }.flatMap { server ->
        server.commonOptions.tools.filter { it.enable && it.name in setOf("search", "batch_search") }
            .map { "mcp__${server.commonOptions.name}__${it.name}" }
    }.filter { it in registered }

fun nextAnySearchMcpName(servers: List<McpServerConfig>): String {
    val names = servers.map { it.commonOptions.name }.toSet()
    return generateSequence(0) { it + 1 }.map { if (it == 0) "AnySearch" else "AnySearch$it" }
        .first { it !in names }
}
