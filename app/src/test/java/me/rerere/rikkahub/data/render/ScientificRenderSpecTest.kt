package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ScientificRenderSpecTest {
    private fun chart(source: String = SCIENTIFIC_CHART_EXAMPLE) = compileScientificSpec("scientific_chart", source)
    private fun sky(source: String = SKY_MAP_EXAMPLE) = compileScientificSpec("sky_map", source)
    private fun rejected(id: String, source: String) { assertTrue(source, runCatching { compileScientificSpec(id, source) }.isFailure) }

    @Test fun `examples preserve missing values asymmetric errors provenance and hours conversion`() {
        val c = chart()
        assertEquals(JsonNull, c["series"]!!.jsonArray[0].jsonObject["points"]!!.jsonArray[1].jsonObject["y"])
        assertEquals("GEOCENTER", c["xAxis"]!!.jsonObject["time"]!!.jsonObject["referencePosition"]!!.jsonPrimitive.content)
        assertEquals("magnitude", c["yAxis"]!!.jsonObject["dimension"]!!.jsonPrimitive.content)
        assertTrue(c["yAxis"]!!.jsonObject["reverse"]!!.jsonPrimitive.boolean)
        val star = sky()["stars"]!!.jsonArray.first().jsonObject
        assertEquals(23.8, star["longitude"]!!.jsonPrimitive.double, 0.0)
        assertEquals(357.0, star["longitudeDeg"]!!.jsonPrimitive.double, 1e-9)
        assertFalse(sky()["referenceTransformsApplied"]!!.jsonPrimitive.boolean)
    }

    @Test fun `unit dimensions band and numerical types cannot be guessed`() {
        for (source in listOf(
            SCIENTIFIC_CHART_EXAMPLE.replace("\"unit\":\"d\"", "\"unit\":\"K\""),
            SCIENTIFIC_CHART_EXAMPLE.replace("\"band\":\"V\",", ""),
            SCIENTIFIC_CHART_EXAMPLE.replace("60000", "\"60000\""),
            SCIENTIFIC_CHART_EXAMPLE.replace("10.2", "1e999"),
            SCIENTIFIC_CHART_EXAMPLE.replace("\"unit\":\"d\"", "\"unit\":\"day\""),
        )) rejected("scientific_chart", source)
    }

    @Test fun `references are explicit and ICRS is not FK5 or an equinox`() {
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"ICRS\"", "\"J2000\""))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"frame\":\"ICRS\"", "\"frame\":\"ICRS\",\"equinox\":\"J2000.0\""))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"frame\":\"ICRS\"", "\"frame\":\"FK5\""))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"referencePosition\":\"BARYCENTER\",", ""))
        val fk = SKY_MAP_EXAMPLE.replace("\"frame\":\"ICRS\"", "\"frame\":\"FK5\",\"equinox\":\"J2000.0\"")
        assertEquals("FK5", sky(fk)["coordinates"]!!.jsonObject["frame"]!!.jsonPrimitive.content)
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"latitude\":45", "\"latitude\":91"))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"longitude\":23.8", "\"longitude\":25"))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"longitude\":23.8,\"latitude\":10", "\"longitude\":0,\"latitude\":0")
            .replace("\"longitude\":0.2,\"latitude\":15", "\"longitude\":12,\"latitude\":0"))
    }

    @Test fun `time has an explicit scale and reference position no timezone inference`() {
        val valid = """{"format":"ISO8601","value":"2026-11-29T08:00:00+08:00","scale":"UTC","referencePosition":"TOPOCENTER"}"""
        fun compile(s: String) = compileScientificTime(Json.parseToJsonElement(s).jsonObject)
        assertEquals("2026-11-29T08:00:00+08:00", compile(valid)["value"]!!.jsonPrimitive.content)
        for (s in listOf(valid.replace("+08:00", ""),valid.replace("UTC", "TT"),valid.replace("11-29", "02-30"),valid.replace("UTC", "GMT"))) {
            assertTrue(s, runCatching { compile(s) }.isFailure)
        }
        assertEquals("TDB", compile("""{"format":"JD","value":2451545,"scale":"TDB","referencePosition":"BARYCENTER"}""")["scale"]!!.jsonPrimitive.content)
    }

    @Test fun `uncertainty intervals limits and log endpoints remain meaningful`() {
        val valid = """{"minus":0.1,"plus":0.2,"kind":"interval","confidence":0.95}"""
        assertEquals(0.95, compileScientificUncertainty(Json.parseToJsonElement(valid).jsonObject)["confidence"]!!.jsonPrimitive.double, 0.0)
        for (confidence in listOf(0.00000001, 0.99999999)) assertEquals(confidence,
            compileScientificUncertainty(Json.parseToJsonElement(valid.replace("0.95", confidence.toString())).jsonObject)["confidence"]!!.jsonPrimitive.double, 0.0)
        for (s in listOf(valid.replace("0.95", "1"),valid.replace("interval", "standard"),valid.replace("0.1", "-0.1"))) {
            assertTrue(runCatching { compileScientificUncertainty(Json.parseToJsonElement(s).jsonObject) }.isFailure)
        }
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("\"y\":10.2", "\"y\":null"))
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("\"y\":10.2", "\"y\":10.2,\"limit\":\"upper\""))
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("\"reverse\":true", "\"reverse\":true,\"scale\":\"log\"").replace("\"minus\":0.1", "\"minus\":11"))
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("60001", "59999"))
    }

    @Test fun `strict provenance and finite budgets stop unbounded source and ambiguity`() {
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("\"sourceId\":\"demo\"", "\"sourceId\":\"unknown\""))
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("illustrative", "derived"))
        rejected("scientific_chart", SCIENTIFIC_CHART_EXAMPLE.replace("\"citation\":", "\"uri\":\"javascript:alert(1)\",\"citation\":"))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"to\":\"b\"", "\"to\":\"missing\""))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"id\":\"c\"", "\"id\":\"a\""))
        rejected("sky_map", SKY_MAP_EXAMPLE.replace("\"latitude\":45", "\"magnitude\":1,\"latitude\":45"))
        rejected("sky_map", SKY_MAP_EXAMPLE + " ".repeat(MAX_SCIENTIFIC_SOURCE_CHARS))
        rejected("sky_map", "[".repeat(25) + "]".repeat(25))
        val c = parseScientificData(SCIENTIFIC_CHART_EXAMPLE)
        val points = JsonArray((0..1500).map { buildJsonObject { put("x", it);put("y", 1) } })
        val s = c["series"]!!.jsonArray[0].jsonObject
        rejected("scientific_chart", JsonObject(c + ("series" to JsonArray(listOf(JsonObject(s + ("points" to points)))))).toString())
    }
}
