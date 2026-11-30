package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import kotlin.math.abs

/** Only app-packaged layers are selectable. No styles, tiles, URLs, glyphs or author scripts. */
internal fun compileOfflineSkySpec(input: JsonObject, coordinates: JsonObject, projection: String, centerLatitude: Double): JsonObject {
    val equatorial = coordinates.getValue("system").jsonPrimitive.content == "equatorial"
    val engine = input.text("engine", if (equatorial) "celestial" else "svg", 16)
    require(engine in setOf("svg", "celestial", "maplibre")) { "engine 需要 svg/celestial/maplibre" }
    require(engine == "svg" || equatorial) { "celestial/maplibre 仅用于赤道点图；地平坐标请使用 svg" }
    require((engine == "maplibre") == (projection == "mercator")) { "maplibre 必须显式使用 mercator；全天及极区请使用 celestial 或 svg" }
    require(projection != "mercator" || abs(centerLatitude) <= 85.05112878) { "墨卡托中心纬度不得超过 ±85.05112878°；极区请用 orthographic" }
    val catalogCompatible = equatorial && coordinates["frame"]?.jsonPrimitive?.content == "ICRS" &&
        coordinates["referencePosition"]?.jsonPrimitive?.content == "BARYCENTER" &&
        coordinates["epoch"]?.jsonPrimitive?.content?.removePrefix("J")?.toDoubleOrNull() == 2000.0
    val basemap = input.text("basemap", if (catalogCompatible) "stars6" else "none", 16)
    require(basemap in setOf("none", "stars6")) { "basemap 仅支持随包 stars6 或 none；不接受外部底图" }
    require(basemap == "none" || catalogCompatible) { "stars6 是 J2000 赤道参考底图，仅叠加 ICRS/BARYCENTER/J2000 数据；其他参考架请使用 none" }
    val layers = if ("layers" in input) input.scienceObject("layers") else JsonObject(emptyMap())
    layers.keysOnly("constellations", "milkyWay", "graticule")
    val constellations = layers.flag("constellations", basemap != "none")
    val milkyWay = layers.flag("milkyWay", basemap != "none")
    require(basemap != "none" || !constellations && !milkyWay) { "星座和银河图层需要 stars6 底图" }
    require(basemap != "none" || "basemapMagnitudeLimit" !in input) { "basemapMagnitudeLimit 只作用于 stars6 底图" }
    return buildJsonObject {
        put("engine", engine); put("basemap", basemap)
        put("basemapMagnitudeLimit", if ("basemapMagnitudeLimit" in input) input.scienceNumber("basemapMagnitudeLimit", 0.0, 6.0) else 6.0)
        put("layers", buildJsonObject {
            put("constellations", constellations); put("milkyWay", milkyWay); put("graticule", layers.flag("graticule", true))
        })
    }
}
