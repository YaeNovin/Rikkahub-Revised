package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*

/** Shared by tools and explicit fences. The original source remains unchanged. */
internal fun compileScientificSpec(id: String, source: String): JsonObject {
    require(id in scientificRendererIds) { "未知科学渲染器" }
    val input = parseScientificData(source)
    input.keysOnly("version", "title", "sources", "origin", "precision", *when (id) {
        "scientific_chart" -> arrayOf("xAxis", "yAxis", "series", "coordinates", "observationTime")
        else -> arrayOf("coordinates", "projection", "center", "stars", "lines", "magnitudeBand", "engine", "basemap", "layers", "basemapMagnitudeLimit")
    })
    require(input.integer("version", 0, 0, 1) == 1) { "需要科学数据 version:1" }
    val sources = compileScientificSources(input)
    val origin = compileScientificOrigin(input.scienceObject("origin"), sources)
    val precision = compileScientificPrecision(input.scienceObject("precision"))
    val payload = if (id == "scientific_chart") compileScienceChart(input, sources, origin) else compileSkyMap(input)
    return buildJsonObject {
        put("version", 1); put("kind", id); put("title", input.scienceText("title", 120))
        put("sources", sources); put("origin", origin); put("precision", precision)
        put("offline", true); put("referenceTransformsApplied", false)
        payload.forEach { (key, value) -> put(key, value) }
    }
}

private fun compileScienceChart(input: JsonObject, sources: JsonArray, origin: JsonObject): JsonObject {
    val x = compileScientificAxis(input.scienceObject("xAxis"))
    val y = compileScientificAxis(input.scienceObject("yAxis"))
    var count = 0
    val series = input.items("series", 8, true).map { series ->
        series.keysOnly("id", "label", "mode", "origin", "points")
        val mode = series.text("mode", "scatter", 12)
        require(mode in setOf("line", "scatter")) { "series.mode 需要 line/scatter" }
        val points = series.items("points", 1500, true).map { point ->
            require(++count <= 1500) { "所有序列合计最多 1500 点；请显式选择数据，不会自动降采样" }
            point.keysOnly("x", "y", "xError", "yError", "limit", "label")
            val px = point.scienceNumber("x")
            require("y" in point) { "缺失数据必须显式使用 y:null" }
            val py = if (point["y"] == JsonNull) null else point.scienceNumber("y")
            if (x["scale"]?.jsonPrimitive?.content == "log") require(px > 0) { "对数轴只接受正值" }
            if (y["scale"]?.jsonPrimitive?.content == "log" && py != null) require(py > 0) { "对数轴只接受正值" }
            val limit = point.text("limit", "none", 12)
            require(limit in setOf("none", "upper", "lower")) { "limit 需要 none/upper/lower，方向按数值定义" }
            require(py != null || limit == "none" && "xError" !in point && "yError" !in point) { "缺失值不能带误差或上下限" }
            require(limit == "none" || "yError" !in point) { "上下限不是对称测量值，不同时使用 yError" }
            buildJsonObject {
                put("x", px); put("y", py?.let(::JsonPrimitive) ?: JsonNull); put("limit", limit)
                if ("label" in point) put("label", point.scienceText("label", 100))
                for ((key, axis, center) in listOf(Triple("xError", x, px), Triple("yError", y, py))) {
                    if (key in point) {
                        val error = compileScientificUncertainty(point.scienceObject(key))
                        val actualCenter = requireNotNull(center)
                        val low = actualCenter - error.getValue("minus").jsonPrimitive.double
                        val high = actualCenter + error.getValue("plus").jsonPrimitive.double
                        require(low.isFinite() && high.isFinite() && (axis["scale"]?.jsonPrimitive?.content != "log" || low > 0)) { "误差端点超出数值或对数轴范围" }
                        put(key, error)
                    }
                }
            }
        }
        if (mode == "line") require(points.zipWithNext().all { (a, b) -> a.getValue("x").jsonPrimitive.double < b.getValue("x").jsonPrimitive.double }) { "line 的 x 必须严格递增；原始顺序不自动排序" }
        buildJsonObject {
            put("id", series.scienceId("id")); put("label", series.scienceText("label", 100)); put("mode", mode)
            put("origin", if ("origin" in series) compileScientificOrigin(series.scienceObject("origin"), sources) else origin)
            put("points", JsonArray(points))
        }
    }
    require(series.map { it.getValue("id") }.distinct().size == series.size) { "series ID 重复" }
    require(series.any { s -> s.getValue("points").jsonArray.any { it.jsonObject["y"] != JsonNull } }) { "图表至少需要一个有效 y 值" }
    return buildJsonObject {
        put("xAxis", x); put("yAxis", y); put("series", JsonArray(series)); put("pointCount", count)
        if ("coordinates" in input) put("coordinates", compileScientificCoordinates(input.scienceObject("coordinates")))
        if ("observationTime" in input) put("observationTime", compileScientificTime(input.scienceObject("observationTime")))
    }
}

private fun compileSkyMap(input: JsonObject): JsonObject {
    val coordinates = compileScientificCoordinates(input.scienceObject("coordinates"))
    val horizontal = coordinates.getValue("system").jsonPrimitive.content == "horizontal"
    val hours = coordinates.getValue("longitudeUnit").jsonPrimitive.content == "h"
    val projection = input.scienceText("projection", 24)
    require(projection in setOf("equirectangular", "orthographic", "mercator")) { "projection 需要 equirectangular/orthographic/mercator" }
    val center = input.scienceObject("center")
    center.keysOnly("longitude", "latitude")
    val longitude = center.scienceNumber("longitude", 0.0, if (hours) 24.0 else 360.0)
    val latitude = center.scienceNumber("latitude", -90.0, 90.0)
    val offline = compileOfflineSkySpec(input, coordinates, projection, latitude)
    if (projection == "equirectangular") require(latitude == 0.0) { "等距柱状全天图的中心纬度固定为 0" }
    if (horizontal) require(coordinates.getValue("time").jsonObject["referencePosition"]?.jsonPrimitive?.content == "TOPOCENTER") { "地平坐标的时间参考位置需要 TOPOCENTER" }
    val ids = mutableSetOf<String>()
    val stars = input.items("stars", 512, true).map { star ->
        star.keysOnly("id", "label", "longitude", "latitude", "magnitude", "uncertaintyArcsec")
        val id = star.scienceId("id")
        require(ids.add(id)) { "星点 ID 重复" }
        val lon = star.scienceNumber("longitude", 0.0, if (hours) 24.0 else 360.0)
        buildJsonObject {
            put("id", id); put("label", star.scienceText("label", 100))
            put("longitude", lon); put("longitudeDeg", (lon * if (hours) 15.0 else 1.0) % 360)
            put("latitude", star.scienceNumber("latitude", -90.0, 90.0))
            if ("magnitude" in star) put("magnitude", star.scienceNumber("magnitude", -30.0, 40.0))
            if ("uncertaintyArcsec" in star) put("uncertaintyArcsec", star.scienceNumber("uncertaintyArcsec", 0.0, 648000.0))
        }
    }
    val lines = input.items("lines", 256).map { line ->
        line.keysOnly("from", "to")
        val from = line.scienceId("from"); val to = line.scienceId("to")
        require(from in ids && to in ids && from != to) { "连线需要引用不同的现有星点 ID" }
        val a = stars.first { it["id"]?.jsonPrimitive?.content == from }
        val b = stars.first { it["id"]?.jsonPrimitive?.content == to }
        val radians = kotlin.math.PI / 180
        val latA = a.getValue("latitude").jsonPrimitive.double * radians
        val latB = b.getValue("latitude").jsonPrimitive.double * radians
        val delta = (a.getValue("longitudeDeg").jsonPrimitive.double - b.getValue("longitudeDeg").jsonPrimitive.double) * radians
        val dot = kotlin.math.sin(latA) * kotlin.math.sin(latB) + kotlin.math.cos(latA) * kotlin.math.cos(latB) * kotlin.math.cos(delta)
        require(dot > -0.999999999) { "对跖点之间没有唯一的大圆连线，请增加中间点" }
        buildJsonObject { put("from", from); put("to", to) }
    }
    require(stars.any { "magnitude" in it } == ("magnitudeBand" in input)) { "提供星等时必须声明 magnitudeBand；未提供星等则不填" }
    return buildJsonObject {
        put("coordinates", coordinates); put("projection", projection)
        offline.forEach { (key, value) -> put(key, value) }
        put("center", buildJsonObject { put("longitude", longitude); put("longitudeDeg", (longitude * if (hours) 15.0 else 1.0) % 360); put("latitude", latitude) })
        put("stars", JsonArray(stars)); put("lines", JsonArray(lines))
        if ("magnitudeBand" in input) put("magnitudeBand", input.scienceText("magnitudeBand", 48))
        put("orientation", if (horizontal) "azimuth_north_zero_east_increasing" else "north_up_east_left")
    }
}
