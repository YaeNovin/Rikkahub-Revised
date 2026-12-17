package me.rerere.search

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageSearchParsingTest {
    @Test
    fun `Serper image search exposes direct image URL and source page`() {
        val response = Json.decodeFromString<SerperSearchService.SerperSearchResponse>("""
            {
              "images": [
                {"title":"Aurora","imageUrl":"https://cdn.example/aurora.jpg","thumbnailUrl":"https://thumb.example/a.jpg","source":"Example","domain":"example.com","link":"https://example.com/aurora"},
                {"title":"Broken","imageUrl":""}
              ]
            }
        """.trimIndent())

        val result = parseSerperSearchResponse(response, imageSearch = true)

        assertEquals(listOf("https://cdn.example/aurora.jpg"), result.images)
        assertEquals("https://example.com/aurora", result.items.single().url)
        assertEquals("Example", result.items.single().text)
        assertNull(result.answer)
    }

    @Test
    fun `Exa returns direct image links and caps output`() {
        val response = Json.decodeFromString<ExaSearchService.ExaData>("""
            {"results":[
              {"id":"1","title":"Page","url":"https://example.com/1","publishedDate":null,"author":null,"image":"https://img.example/a.jpg","extras":{"imageLinks":["https://img.example/b.jpg","https://img.example/a.jpg"]}},
              {"id":"2","title":"Page 2","url":"https://example.com/2","publishedDate":null,"author":null,"extras":{"imageLinks":["https://img.example/c.jpg","https://img.example/d.jpg","https://img.example/e.jpg"]}}
            ]}
        """.trimIndent())

        assertEquals(
            listOf(
                "https://img.example/a.jpg",
                "https://img.example/b.jpg",
                "https://img.example/c.jpg",
                "https://img.example/d.jpg",
            ),
            response.imageUrls(),
        )
    }

    @Test
    fun `Brave image search prefers the original image and retains source page`() {
        val response = BraveSearchService.BraveSearchResponse(
            type = "images",
            results = listOf(
                BraveSearchService.ImageResult(
                    title = "Mountain",
                    url = "https://example.com/mountain",
                    source = "example.com",
                    thumbnail = BraveSearchService.ImageThumbnail("https://proxy.example/thumb.jpg"),
                    properties = BraveSearchService.ImageProperties("https://cdn.example/mountain.jpg"),
                ),
            ),
        )

        val result = parseBraveSearchResponse(response, imageSearch = true)

        assertEquals(listOf("https://cdn.example/mountain.jpg"), result.images)
        assertEquals("https://example.com/mountain", result.items.single().url)
    }

    @Test
    fun `SearXNG image category exposes img_src while web mode does not`() {
        val response = SearXNGService.SearXNGResponse(
            results = listOf(
                SearXNGService.SearXNGResult(
                    url = "https://example.com/photo-page",
                    title = "Photo",
                    content = "A photo result",
                    imageSource = "https://cdn.example/photo.jpg",
                ),
            ),
        )

        val imageSearch = parseSearXNGSearchResponse(response, resultSize = 5, imageSearch = true)
        val webSearch = parseSearXNGSearchResponse(response, resultSize = 5, imageSearch = false)

        assertEquals(listOf("https://cdn.example/photo.jpg"), imageSearch.images)
        assertEquals(emptyList<String>(), webSearch.images)
        assertEquals("Photo", imageSearch.items.single().title)
    }
}
