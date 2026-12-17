package me.rerere.search

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

private const val TAG = "BraveSearchService"

object BraveSearchService : SearchService<SearchServiceOptions.BraveOptions> {
    override val name: String = "Brave"

    @Composable
    override fun Description() {
        val urlHandler = LocalUriHandler.current
        TextButton(
            onClick = {
                urlHandler.openUri("https://api.search.brave.com/")
            }
        ) {
            Text(stringResource(R.string.click_to_get_api_key))
        }
    }

    override fun parameters(options: SearchServiceOptions.BraveOptions): InputSchema? =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("query", buildJsonObject {
                    put("type", "string")
                    put("description", "search keyword")
                })
                put("search_type", buildJsonObject {
                    put("type", "string")
                    put("description", "Use web for pages or images for direct image search results.")
                    put("enum", buildJsonArray { add("web"); add("images") })
                })
            },
            required = listOf("query")
        )

    override fun scrapingParameters(options: SearchServiceOptions.BraveOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BraveOptions
    ): Result<SearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val query = params["query"]?.jsonPrimitive?.content ?: error("query is required")
            val imageSearch = params["search_type"]?.jsonPrimitive?.content == "images"
            val url = (if (imageSearch) "https://api.search.brave.com/res/v1/images/search"
                else "https://api.search.brave.com/res/v1/web/search")
                .toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("q", query)
                ?.addQueryParameter("count", commonOptions.resultSize.coerceIn(1, 200).toString())
                ?.build() ?: error("Brave search URL is invalid")

            val request = Request.Builder()
                .url(url)
                .addHeader("Accept", "application/json")
                .addHeader("X-Subscription-Token", serviceOptions.apiKey)
                .build()

            val response = httpClient.newCall(request).await()
            if (response.isSuccessful) {
                val responseBody = response.body.string()
                val searchResponse = json.decodeFromString<BraveSearchResponse>(responseBody)

                return@withContext Result.success(parseBraveSearchResponse(searchResponse, imageSearch))
            } else {
                error("Brave search failed with code ${response.code}: ${response.message}")
            }
        }
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.BraveOptions
    ): Result<ScrapedResult> {
        return Result.failure(Exception("Scraping is not supported for Brave"))
    }

    @Serializable
    data class BraveSearchResponse(
        val type: String? = null,
        val web: WebResults? = null,
        val results: List<ImageResult> = emptyList(),
    )

    @Serializable
    data class WebResults(
        val type: String? = null,
        val results: List<WebResult>? = null,
    )

    @Serializable
    data class WebResult(
        val type: String,
        val title: String,
        val url: String,
        val description: String? = null,
    )

    @Serializable
    data class ImageResult(
        val title: String? = null,
        val url: String? = null,
        val source: String? = null,
        val thumbnail: ImageThumbnail? = null,
        val properties: ImageProperties? = null,
    )

    @Serializable
    data class ImageThumbnail(
        val src: String? = null,
        val width: Int? = null,
        val height: Int? = null,
    )

    @Serializable
    data class ImageProperties(
        val url: String? = null,
        val placeholder: String? = null,
        val width: Int? = null,
        val height: Int? = null,
    )
}

internal fun parseBraveSearchResponse(
    response: BraveSearchService.BraveSearchResponse,
    imageSearch: Boolean,
): SearchResult {
    if (!imageSearch) {
        return SearchResult(items = response.web?.results.orEmpty().map { result ->
            SearchResultItem(result.title, result.url, result.description.orEmpty())
        })
    }

    val images = response.results.mapNotNull { result ->
        result.properties?.url?.takeIf(String::isNotBlank)
            ?: result.thumbnail?.src?.takeIf(String::isNotBlank)
    }
    return SearchResult(
        items = response.results.mapNotNull { result ->
            val pageUrl = result.url?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            SearchResultItem(
                title = result.title?.takeIf(String::isNotBlank) ?: pageUrl,
                url = pageUrl,
                text = result.source.orEmpty(),
            )
        },
        images = images,
    )
}
