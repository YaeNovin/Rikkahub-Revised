package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class OfflineSkySpecTest {
    private fun compile(vararg fields: Pair<String, JsonElement>): JsonObject = compileScientificSpec("sky_map",
        JsonObject(parseScientificData(SKY_MAP_EXAMPLE) + fields).toString())
    private fun invalid(vararg fields: Pair<String, JsonElement>) = assertTrue(runCatching { compile(*fields) }.isFailure)

    @Test fun `compatible old input gains offline celestial catalogue without changing source targets`() {
        val data = compile()
        assertEquals("celestial", data["engine"]!!.jsonPrimitive.content)
        assertEquals("stars6", data["basemap"]!!.jsonPrimitive.content)
        assertEquals(3, data["stars"]!!.jsonArray.size)
        assertTrue(data["offline"]!!.jsonPrimitive.boolean)
    }

    @Test fun `a fixed catalogue is never silently overlaid on another frame epoch or observer`() {
        val original = parseScientificData(SKY_MAP_EXAMPLE)["coordinates"]!!.jsonObject
        for (change in listOf("epoch" to JsonPrimitive("J2050.0"),"referencePosition" to JsonPrimitive("GEOCENTER"))) {
            val coordinates = JsonObject(original + change)
            assertEquals("none", compile("coordinates" to coordinates)["basemap"]!!.jsonPrimitive.content)
            invalid("coordinates" to coordinates,"basemap" to JsonPrimitive("stars6"))
        }
    }

    @Test fun `mercator engine pairing and polar extent must be explicit`() {
        invalid("engine" to JsonPrimitive("maplibre"))
        invalid("projection" to JsonPrimitive("mercator"))
        val gl = compile("engine" to JsonPrimitive("maplibre"),"projection" to JsonPrimitive("mercator"))
        assertEquals("mercator", gl["projection"]!!.jsonPrimitive.content)
        invalid("engine" to JsonPrimitive("maplibre"),"projection" to JsonPrimitive("mercator"),
            "center" to buildJsonObject { put("longitude",0);put("latitude",90) })
        val polar = compile("projection" to JsonPrimitive("orthographic"),"center" to buildJsonObject { put("longitude",0);put("latitude",90) })
        assertEquals("celestial",polar["engine"]!!.jsonPrimitive.content)
    }

    @Test fun `untrusted styles tiles glyphs and arbitrary catalogue addresses are rejected`() {
        for (key in listOf("style","tileUrl","glyphs","sprite","datapath")) invalid(key to JsonPrimitive("https://external.invalid/x"))
        invalid("basemap" to JsonPrimitive("https://external.invalid/catalog.json"))
        invalid("engine" to JsonPrimitive("https://external.invalid/renderer.js"))
        invalid("layers" to buildJsonObject { put("tileUrl","https://external.invalid/") })
    }

    @Test fun `layer switches and magnitude limits only filter the background`() {
        val data=compile("basemapMagnitudeLimit" to JsonPrimitive(3),"layers" to buildJsonObject { put("milkyWay",false) })
        assertEquals(3,data["stars"]!!.jsonArray.size)
        assertFalse(data["layers"]!!.jsonObject["milkyWay"]!!.jsonPrimitive.boolean)
        invalid("basemapMagnitudeLimit" to JsonPrimitive(6.1))
        invalid("basemap" to JsonPrimitive("none"),"layers" to buildJsonObject { put("milkyWay",true) })
        assertEquals("none",compile("basemap" to JsonPrimitive("none"))["basemap"]!!.jsonPrimitive.content)
    }

    @Test fun `packaged code data and full notices match pinned asset inventory`() {
        val root=File("src/main/assets/html/renderers/sky-v1")
        val manifest=Json.parseToJsonElement(root.resolve("manifest.json").readText()).jsonObject
        assertFalse(manifest["runtimeNetwork"]!!.jsonPrimitive.boolean)
        assertEquals("0.7.35",manifest["packages"]!!.jsonObject["d3-celestial"]!!.jsonObject["version"]!!.jsonPrimitive.content)
        assertEquals("6.4.1",manifest["packages"]!!.jsonObject["maplibre-gl"]!!.jsonObject["version"]!!.jsonPrimitive.content)
        for (entry in manifest["files"]!!.jsonArray.map { it.jsonObject }) {
            val file=root.resolve(entry["path"]!!.jsonPrimitive.content)
            val digest=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            assertEquals(file.path,entry["sha256"]!!.jsonPrimitive.content,digest)
        }
        val stars=Json.parseToJsonElement(root.resolve("data/stars.6.json").readText()).jsonObject["features"]!!.jsonArray
        assertTrue(stars.size>4000)
        assertTrue(root.resolve("licenses/maplibre-gl-6.4.1-LICENSE.txt").readText().contains("Redistribution"))
        assertTrue(root.resolve("licenses/d3-3.5.17-BSD-3-Clause.txt").readText().contains("Michael Bostock"))
    }
}
