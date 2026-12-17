package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.Tool
import me.rerere.ai.core.InputSchema
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.JsonInstantPretty
import me.rerere.rikkahub.utils.toLocalString
import me.rerere.search.SearchService
import me.rerere.search.SearchServiceOptions
import me.rerere.search.SearchResult
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.uuid.Uuid

internal const val SEARCH_WEB_TOOL_NAME = "search_web"
private const val SEARCH_WEB_CITATIONS = "rikkahub_search_web_citations"

internal data class SearchWebCitation(val id: String, val url: String, val title: String)

private const val MAX_SEARCH_IMAGE_ATTACHMENTS = 4
private const val MAX_SEARCH_IMAGE_URL_LENGTH = 8 * 1024
private const val INCLUDE_SEARCH_IMAGES_ARGUMENT = "include_images"

/**
 * Keep image search results useful to a vision capable model without turning every
 * web result into an unbounded media download. The provider request encoder decides
 * whether a model can accept these parts; text-only models receive the JSON URLs.
 */
internal fun SearchResult.searchImageParts(maxCount: Int = MAX_SEARCH_IMAGE_ATTACHMENTS): List<UIMessagePart.Image> = images.asSequence()
    .map(String::trim)
    .filter { it.length in 1..MAX_SEARCH_IMAGE_URL_LENGTH }
    .mapNotNull { value ->
        val url = value.toHttpUrlOrNull() ?: return@mapNotNull null
        if (url.scheme != "https" || url.host.isBlank() || url.username.isNotEmpty() || url.password.isNotEmpty()) return@mapNotNull null
        val host = url.host.lowercase()
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal") ||
            host.contains(':') || host.matches(Regex("\\d{1,3}(?:\\.\\d{1,3}){3}")) ||
            host.endsWith(".test") || host.endsWith(".invalid")) return@mapNotNull null
        url.toString()
    }
    .distinct()
    .take(maxCount.coerceIn(0, MAX_SEARCH_IMAGE_URLS))
    .map { url ->
        UIMessagePart.Image(
            url = url,
            metadata = buildJsonObject {
                put("source", SEARCH_WEB_TOOL_NAME)
                put("remote", true)
            },
        )
    }
    .toList()

internal fun String.safeSearchImageUrlOrNull(): String? =
    SearchResult(items = emptyList(), images = listOf(this)).searchImageParts(maxCount = 1).firstOrNull()?.url

private fun SearchResult.normalizedForModel(includeImages: Boolean): SearchResult {
    val safeLimit = if (includeImages) MAX_SEARCH_IMAGE_ATTACHMENTS else MAX_SEARCH_IMAGE_URLS
    val imageUrls = searchImageParts(maxCount = safeLimit).map { it.url }
    return copy(images = imageUrls)
}

private const val MAX_SEARCH_IMAGE_URLS = 8

private fun searchWebCitationItems(output: List<UIMessagePart>): JsonArray? {
    val text = output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
    val result = runCatching { JsonInstant.parseToJsonElement(text) as? JsonObject }.getOrNull()
    return result?.get("items") as? JsonArray
}

private fun JsonArray.searchWebCitations(): List<SearchWebCitation> = mapNotNull { entry ->
    val item = entry as? JsonObject ?: return@mapNotNull null
    val id = (item["id"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) ?: return@mapNotNull null
    val url = (item["url"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) ?: return@mapNotNull null
    val title = (item["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    SearchWebCitation(id, url, title)
}

internal fun UIMessagePart.Tool.withSearchWebCitationMetadata(fullOutput: List<UIMessagePart>): UIMessagePart.Tool {
    val citations = searchWebCitationItems(fullOutput)?.searchWebCitations().orEmpty()
    if (citations.isEmpty()) return this
    val items = JsonArray(citations.map {
        JsonObject(mapOf("id" to JsonPrimitive(it.id), "url" to JsonPrimitive(it.url), "title" to JsonPrimitive(it.title)))
    })
    return copy(metadata = JsonObject(metadata.orEmpty() + (SEARCH_WEB_CITATIONS to items)))
}

internal fun UIMessagePart.Tool.searchWebCitations(): List<SearchWebCitation> {
    if (toolName != SEARCH_WEB_TOOL_NAME || !isExecuted) return emptyList()
    val items = metadata?.get(SEARCH_WEB_CITATIONS) as? JsonArray ?: searchWebCitationItems(output)
    return items?.searchWebCitations().orEmpty()
}

/** Include historical JSON-only results as well as multimodal search outputs. */
internal fun UIMessagePart.Tool.searchWebImageUrls(): Set<String> {
    if (toolName != SEARCH_WEB_TOOL_NAME) return emptySet()
    val candidates = output.flatMap { part ->
        when (part) {
            is UIMessagePart.Image -> listOf(part.url)
            is UIMessagePart.Text -> runCatching {
                (JsonInstantPretty.parseToJsonElement(part.text) as? JsonObject)?.get("images")
                    ?.let { it as? JsonArray }?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .orEmpty()
            }.getOrDefault(emptyList())
            else -> emptyList()
        }
    }
    return SearchResult(items = emptyList(), images = candidates).searchImageParts(MAX_SEARCH_IMAGE_URLS)
        .mapTo(linkedSetOf()) { it.url }
}

fun createSearchTools(settings: Settings): Set<Tool> {
    return buildSet {
        add(
            Tool(
                name = SEARCH_WEB_TOOL_NAME,
                description = """
                    Search the web for up-to-date or specific information.
                    Use this when the user asks for the latest news, current facts, or needs verification.
                    Generate focused keywords and run multiple searches if needed.
                    For time-sensitive queries, use the date supplied by the user or the time tool.

                    Response format:
                    - items[].id (short id), title, url, text
                    - images[]: image URLs related to the query (may be empty)

                    Citations:
                    - After using results, add `[citation,domain](id)` after the sentence.
                    - Multiple citations are allowed.
                    - For several sources, emit separate citation links with their exact result ids; never wrap citation markers in code.
                    - If no results are cited, omit citations.

                    Images:
                    - For visual research, call search_web with include_images=true; use search_type="images" when the selected provider offers it.
                    - The app will attach up to four validated HTTPS image results as actual image input for vision-capable models.
                    - When images help the user understand the answer, embed relevant ones using Markdown: `![](url)`.
                    - Embed 2 to 4 images, and only use urls from `images[]` (never fabricate or alter urls).
                    - Usually place the images at the very beginning of your reply; skip them entirely if none are relevant.

                    Example:
                    The capital of France is Paris. [citation,example.com](abc123)
                    The population is about 2.1 million. [citation,example.com](abc123) [citation,example2.com](def456)
                    """.trimIndent(),
                parameters = {
                    val options = settings.searchServices.getOrElse(
                        index = settings.searchServiceSelected,
                        defaultValue = { SearchServiceOptions.DEFAULT })
                    val service = SearchService.getService(options)
                    val schema = service.parameters(options)
                    if (schema is InputSchema.Obj) {
                        schema.copy(properties = JsonObject(schema.properties + mapOf(
                            INCLUDE_SEARCH_IMAGES_ARGUMENT to buildJsonObject {
                                put("type", "boolean")
                                put("description", "Attach up to four HTTPS image results to this tool response so a vision-capable model can inspect the actual images. Only enable for visual research.")
                            }
                        )))
                    } else schema
                },
                execute = {
                    val options = settings.searchServices.getOrElse(
                        index = settings.searchServiceSelected,
                        defaultValue = { SearchServiceOptions.DEFAULT })
                    val service = SearchService.getService(options)
                    val args = it.jsonObject
                    val includeImages = args[INCLUDE_SEARCH_IMAGES_ARGUMENT]
                        ?.jsonPrimitive?.booleanOrNull == true
                    val serviceParams = JsonObject(args - INCLUDE_SEARCH_IMAGES_ARGUMENT).let { params ->
                        if (options is SearchServiceOptions.TavilyOptions || options is SearchServiceOptions.ExaOptions) {
                            JsonObject(params + (INCLUDE_SEARCH_IMAGES_ARGUMENT to JsonPrimitive(includeImages)))
                        } else params
                    }
                    val result = service.search(
                        params = serviceParams,
                        commonOptions = settings.searchCommonOptions,
                        serviceOptions = options,
                    )
                    val normalized = result.getOrThrow().normalizedForModel(includeImages)
                    val results =
                        JsonInstantPretty.encodeToJsonElement(normalized).jsonObject.let { json ->
                            val map = json.toMutableMap()
                            map["items"] =
                                JsonArray(map["items"]!!.jsonArray.mapIndexed { index, item ->
                                    JsonObject(item.jsonObject.toMutableMap().apply {
                                        put("id", JsonPrimitive(searchCitationId((item.jsonObject["url"] as? JsonPrimitive)?.contentOrNull.orEmpty(), index)))
                                        put("index", JsonPrimitive(index + 1))
                                    })
                                })
                            JsonObject(map)
                        }
                    listOf(UIMessagePart.Text(results.toString())) +
                        if (includeImages) normalized.searchImageParts() else emptyList()
                }
            )
        )

        val options = settings.searchServices.getOrElse(
            index = settings.searchServiceSelected,
            defaultValue = { SearchServiceOptions.DEFAULT })
        val service = SearchService.getService(options)
        if (service.scrapingParameters(options) != null) {
            add(
                Tool(
                    name = "scrape_web",
                    description = """
                        Scrape a URL for detailed page content.
                        Use this when the user requests content from a specific page or when search snippets are insufficient.
                        Avoid using it for common questions unless the user asks.
                        """.trimIndent(),
                    parameters = {
                        val options = settings.searchServices.getOrElse(
                            index = settings.searchServiceSelected,
                            defaultValue = { SearchServiceOptions.DEFAULT })
                        val service = SearchService.getService(options)
                        service.scrapingParameters(options)
                    },
                    execute = {
                        val options = settings.searchServices.getOrElse(
                            index = settings.searchServiceSelected,
                            defaultValue = { SearchServiceOptions.DEFAULT })
                        val service = SearchService.getService(options)
                        val result = service.scrape(
                            params = it.jsonObject,
                            commonOptions = settings.searchCommonOptions,
                            serviceOptions = options,
                        )
                        val payload = JsonInstantPretty.encodeToJsonElement(result.getOrThrow()).jsonObject
                        listOf(UIMessagePart.Text(payload.toString()))
                    }
                ))
        }
    }
}

/** Stable for the same ordered result; never rewrites already persisted search results. */
internal fun searchCitationId(url: String, index: Int): String = java.security.MessageDigest.getInstance("SHA-256")
    .digest("$url\n$index".toByteArray(Charsets.UTF_8)).take(6).joinToString("") { "%02x".format(it) }
