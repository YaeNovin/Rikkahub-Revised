package me.rerere.search

import android.util.Log
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.search.SearchResult.SearchResultItem
import me.rerere.search.SearchService.Companion.httpClient
import me.rerere.search.SearchService.Companion.json
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.net.URLEncoder

private const val TAG = "SearXNGService"

object SearXNGService : SearchService<SearchServiceOptions.SearXNGOptions> {
    override val name: String = "SearXNG"

    @Composable
    override fun Description() {
        Text(stringResource(R.string.searxng_desc_1))
        Text(stringResource(R.string.searxng_desc_2))
    }

    override fun parameters(options: SearchServiceOptions.SearXNGOptions): InputSchema? =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("query", buildJsonObject {
                    put("type", "string")
                    put("description", "search keyword")
                })
                put("search_type", buildJsonObject {
                    put("type", "string")
                    put("description", "Use web for pages or images for image-category results.")
                    put("enum", buildJsonArray { add("web"); add("images") })
                })
            },
            required = listOf("query")
        )

    override fun scrapingParameters(options: SearchServiceOptions.SearXNGOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.SearXNGOptions
    ): Result<SearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(serviceOptions.url.isNotBlank()) {
                "SearXNG URL cannot be empty"
            }

            val query = params["query"]?.jsonPrimitive?.content ?: error("query is required")
            val imageSearch = params["search_type"]?.jsonPrimitive?.content == "images"

            // 构建查询URL
            val baseUrl = serviceOptions.url.trimEnd('/')
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val url = "$baseUrl/search?q=$encodedQuery&format=json"
                .toHttpUrl()
                .newBuilder()
                .apply {
                    if (serviceOptions.engines.isNotBlank()) {
                        addQueryParameter("engines", serviceOptions.engines)
                    }
                    if (serviceOptions.language.isNotBlank()) {
                        addQueryParameter("language", serviceOptions.language)
                    }
                    if (imageSearch) addQueryParameter("categories", "images")
                }
                .build()

            // 发送请求
            val request = Request.Builder()
                .url(url)
                .get()
                .apply {
                    // 添加HTTP Basic Auth支持
                    if (serviceOptions.username.isNotBlank() && serviceOptions.password.isNotBlank()) {
                        header("Authorization", Credentials.basic(serviceOptions.username, serviceOptions.password))
                    }
                }
                .build()

            // Network content is captured only by the private, opt-in diagnostic interceptor.

            val response = httpClient.newCall(request).await()
            if (response.isSuccessful) {
                val bodyRaw = response.body.string()
                val searchResponse = runCatching {
                    json.decodeFromString<SearXNGResponse>(bodyRaw)
                }.onFailure {
                    // Failure propagates to the structured application diagnostics.
                    // Raw network content is not written to stdout.
                    error("Failed to decode SearXNG response: ${it.message}")
                }.getOrThrow()

                return@withContext Result.success(
                    parseSearXNGSearchResponse(searchResponse, commonOptions.resultSize, imageSearch)
                )
            } else {
                val errorBody = response.body?.string()
                // Raw network content is not written to stdout.
                error("SearXNG request failed with status ${response.code}")
            }
        }
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.SearXNGOptions
    ): Result<ScrapedResult> {
        return Result.failure(Exception("Scraping is not supported for SearXNG"))
    }


    @Serializable
    data class SearXNGResponse(
        @SerialName("results")
        val results: List<SearXNGResult>,
    )

    @Serializable
    data class SearXNGResult(
        @SerialName("url")
        val url: String = "",
        @SerialName("title")
        val title: String = "",
        @SerialName("content")
        val content: String? = null,
        @SerialName("img_src")
        val imageSource: String? = null,
    )
}

internal fun parseSearXNGSearchResponse(
    response: SearXNGService.SearXNGResponse,
    resultSize: Int,
    imageSearch: Boolean,
): SearchResult {
    val results = response.results.take(resultSize.coerceAtLeast(0))
    return SearchResult(
        items = results.mapNotNull { result ->
            val url = result.url.takeIf(String::isNotBlank) ?: return@mapNotNull null
            SearchResultItem(
                title = result.title.ifBlank { url },
                url = url,
                text = result.content.orEmpty(),
            )
        },
        images = if (imageSearch) results.mapNotNull { result ->
            result.imageSource?.takeIf(String::isNotBlank)
        } else emptyList(),
    )
}
