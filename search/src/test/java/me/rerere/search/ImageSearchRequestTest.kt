package me.rerere.search

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSearchRequestTest {
    @Test
    fun `image payload expansion is requested from Tavily and Exa only when opted in`() = runBlocking {
        val originalClient = SearchService.httpClient
        try {
            var requestBody: JsonObject? = null
            SearchService.httpClient = OkHttpClient.Builder().addInterceptor { chain ->
                val buffer = Buffer()
                chain.request().body!!.writeTo(buffer)
                requestBody = SearchService.json.parseToJsonElement(buffer.readUtf8()).jsonObject
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body("""{"query":"aurora","results":[],"images":[]}""".toResponseBody()).build()
            }.build()

            TavilySearchService.search(
                params("include_images" to false), SearchCommonOptions(), SearchServiceOptions.TavilyOptions(apiKey = "test"),
            )
            assertEquals(false, requestBody!!["include_images"].toString().toBoolean())

            TavilySearchService.search(
                params("include_images" to true), SearchCommonOptions(), SearchServiceOptions.TavilyOptions(apiKey = "test"),
            )
            assertEquals(true, requestBody!!["include_images"].toString().toBoolean())

            ExaSearchService.search(
                params("include_images" to false), SearchCommonOptions(), SearchServiceOptions.ExaOptions(apiKey = "test"),
            )
            assertFalse(requestBody!!["contents"]!!.jsonObject.containsKey("extras"))

            ExaSearchService.search(
                params("include_images" to true), SearchCommonOptions(), SearchServiceOptions.ExaOptions(apiKey = "test"),
            )
            val extras = requestBody!!["contents"]!!.jsonObject["extras"]!!.jsonObject
            assertTrue(extras.containsKey("imageLinks"))
        } finally {
            SearchService.httpClient = originalClient
        }
    }

    private fun params(vararg values: Pair<String, Boolean>) = buildJsonObject {
        put("query", "aurora")
        values.forEach { (key, value) -> put(key, value) }
    }
}
