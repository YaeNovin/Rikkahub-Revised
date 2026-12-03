package me.rerere.rikkahub.data.ai.mcp

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.sse.SSE
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StreamableHttpClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/** Exercises the same SDK transport as production; no external search or credentials. */
class AnySearchMcpTransportTest {
    @Test fun `anonymous preset discovers schemas and calls tools over streamable HTTP`() = verify("")
    @Test fun `optional key authenticates the initialize discovery and tool requests`() = verify("synthetic")

    private fun verify(apiKey: String) = runBlocking {
        // Production uses Android's SLF4J binding. Local JVM tests have no Logcat.
        System.setProperty("slf4j.provider", "org.slf4j.helpers.NOP_FallbackServiceProvider")
        val headers = anySearchMcpServer(apiKey = apiKey).connectionKey().headers
        val observed = CopyOnWriteArrayList<Pair<String?, String?>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/mcp") { exchange ->
            if (exchange.requestMethod != "POST") {
                exchange.sendResponseHeaders(405, -1)
                exchange.close()
            } else {
                observed += exchange.requestHeaders.getFirst("Authorization") to exchange.requestHeaders.getFirst("X-Anysearch-Client")
                val request = Json.parseToJsonElement(exchange.requestBody.bufferedReader().use { it.readText() }).jsonObject
                val id = request["id"]
                if (id == null) exchange.sendResponseHeaders(202, -1) else {
                    val result = when (request["method"]!!.jsonPrimitive.content) {
                        "initialize" -> buildJsonObject {
                            put("protocolVersion", request["params"]!!.jsonObject["protocolVersion"]!!)
                            put("capabilities", buildJsonObject { put("tools", buildJsonObject {}) })
                            put("serverInfo", buildJsonObject { put("name", "local-fixture"); put("version", "1") })
                        }
                        "tools/list" -> Json.parseToJsonElement("""{"tools":[{"name":"search","description":"fixture","inputSchema":{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}}]}""")
                        "tools/call" -> Json.parseToJsonElement("""{"content":[{"type":"text","text":"fixture-result"}],"isError":false}""")
                        else -> buildJsonObject {}
                    }
                    val bytes = buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", result) }.toString().toByteArray()
                    exchange.responseHeaders.set("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
                exchange.close()
            }
        }
        server.start()
        val http = HttpClient(OkHttp) { install(SSE) }
        val client = Client(Implementation("AnySearch", "1.0"))
        try {
            withTimeout(15_000) {
                client.connect(StreamableHttpClientTransport(
                    url = "http://127.0.0.1:${server.address.port}/mcp", client = http,
                    requestBuilder = { headers.forEach { (name, value) -> this.headers.append(name, value) } },
                ))
                val discovered = client.listTools().tools.single()
                assertEquals("search", discovered.name)
                assertEquals(listOf("query"), discovered.inputSchema.required)
                val result = client.callTool(CallToolRequest(params = CallToolRequestParams("search", buildJsonObject { put("query", "fixture") })))
                assertEquals("fixture-result", (result.content.single() as TextContent).text)
            }
            assertTrue(observed.size >= 3)
            assertTrue(observed.all { it.first == apiKey.takeIf(String::isNotEmpty)?.let { key -> "Bearer $key" } && it.second == "mcp/1.0.0" })
        } finally {
            client.close()
            http.close()
            server.stop(0)
        }
    }
}
