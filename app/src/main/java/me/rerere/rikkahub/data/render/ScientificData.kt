package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import java.net.URI
import java.time.OffsetDateTime

internal const val MAX_SCIENTIFIC_SOURCE_CHARS = 131072
internal val scientificRendererIds = setOf("scientific_chart", "sky_map")

/** Deliberately finite VOUnits-inspired subset, not a unit parser or a conversion engine. */
internal val scientificUnits = mapOf(
    "1" to "dimensionless", "s" to "time", "min" to "time", "h" to "time", "d" to "time",
    "rad" to "angle", "deg" to "angle", "arcmin" to "angle", "arcsec" to "angle",
    "m" to "length", "km" to "length", "nm" to "length", "um" to "length",
    "au" to "length", "pc" to "length", "Hz" to "frequency", "GHz" to "frequency",
    "K" to "temperature", "Jy" to "spectral_flux_density", "mJy" to "spectral_flux_density",
    "mag" to "magnitude", "m/s" to "velocity", "km/s" to "velocity", "W/m**2" to "flux",
)

internal fun parseScientificData(source: String): JsonObject {
    require(source.length <= MAX_SCIENTIFIC_SOURCE_CHARS) { "科学数据超过 131072 字符，请拆分" }
    var depth = 0; var quoted = false; var escaped = false
    source.forEach { c ->
        if (quoted) {
            if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
        } else when (c) {
            '"' -> quoted = true
            '{', '[' -> require(++depth <= 24) { "科学数据嵌套超过 24 层" }
            '}', ']' -> depth--
        }
    }
    return Json.parseToJsonElement(source) as? JsonObject ?: error("科学数据需要 JSON 对象")
}

internal fun JsonObject.scienceText(key: String, limit: Int = 160): String = text(key, limit = limit).also {
    require(it.isNotBlank()) { "$key 必须提供非空文字" }
    require(it.none { c -> c.code < 32 && c !in "\n\t" }) { "$key 含无效控制字符" }
}

internal fun JsonObject.scienceNumber(key: String, min: Double = -1e30, max: Double = 1e30): Double {
    require(key in this) { "缺少数值 $key" }
    return num(key, 0.0, min, max)
}

internal fun JsonObject.scienceObject(key: String): JsonObject = this[key] as? JsonObject ?: error("$key 需要对象")
internal fun JsonObject.scienceId(key: String): String = scienceText(key, 48).also {
    require(Regex("[A-Za-z0-9][A-Za-z0-9_.:-]{0,47}").matches(it)) { "$key 需要稳定的字母数字 ID" }
}

internal fun compileScientificSources(input: JsonObject): JsonArray {
    val ids = mutableSetOf<String>()
    return JsonArray(input.items("sources", 8, true).map { source ->
        source.keysOnly("id", "citation", "uri", "license")
        val id = source.scienceId("id")
        require(ids.add(id)) { "来源 ID 重复" }
        buildJsonObject {
            put("id", id); put("citation", source.scienceText("citation", 400))
            if ("license" in source) put("license", source.scienceText("license", 120))
            if ("uri" in source) {
                val uri = source.scienceText("uri", 1000)
                val parsed = runCatching { URI(uri) }.getOrNull()
                require(parsed?.scheme in setOf("https", "http") && !parsed?.host.isNullOrBlank() && parsed?.userInfo == null) { "来源 uri 只接受无账号的 HTTP(S) 地址；显示时不会联网" }
                put("uri", uri)
            }
        }
    })
}

internal fun compileScientificOrigin(origin: JsonObject, sources: JsonArray): JsonObject {
    origin.keysOnly("kind", "sourceId", "method")
    val kind = origin.scienceText("kind", 24)
    require(kind in setOf("observed", "derived", "simulated", "illustrative")) { "kind 仅支持 observed/derived/simulated/illustrative" }
    val sourceId = origin.scienceId("sourceId")
    require(sources.any { it.jsonObject["id"]?.jsonPrimitive?.content == sourceId }) { "sourceId 未在 sources 中定义" }
    return buildJsonObject {
        put("kind", kind); put("sourceId", sourceId)
        if ("method" in origin) put("method", origin.scienceText("method", 400))
        require(kind != "derived" || "method" in origin) { "derived 数据需要说明 method" }
    }
}

internal fun compileScientificPrecision(value: JsonObject): JsonObject {
    value.keysOnly("statement", "significantDigits", "angularArcsec")
    return buildJsonObject {
        put("statement", value.scienceText("statement", 400))
        if ("significantDigits" in value) put("significantDigits", value.integer("significantDigits", 6, 1, 15))
        if ("angularArcsec" in value) put("angularArcsec", value.scienceNumber("angularArcsec", 0.0, 648000.0))
    }
}

/** No implicit UTC/TT/TDB conversion. ISO input is UTC with an explicit offset; numeric times keep their scale. */
internal fun compileScientificTime(time: JsonObject, axis: Boolean = false): JsonObject {
    time.keysOnly("format", "scale", "referencePosition", *if (axis) emptyArray() else arrayOf("value"))
    val format = time.scienceText("format", 16)
    val scale = time.scienceText("scale", 8)
    val position = time.scienceText("referencePosition", 20)
    require(scale in setOf("UTC", "UT1", "TAI", "TT", "TDB")) { "不支持该时间标度" }
    require(position in setOf("TOPOCENTER", "GEOCENTER", "BARYCENTER", "HELIOCENTER")) { "需要明确时间参考位置" }
    require(format in if (axis) setOf("JD", "MJD") else setOf("JD", "MJD", "ISO8601")) { "数值时间轴支持 JD/MJD；观测时刻另支持 ISO8601" }
    return buildJsonObject {
        put("format", format); put("scale", scale); put("referencePosition", position)
        if (!axis) {
            if (format == "ISO8601") {
                require(scale == "UTC") { "ISO8601 观测时刻仅支持 UTC，其他标度请用 JD/MJD" }
                val value = time.scienceText("value", 48)
                require(Regex("\\d{4}-\\d{2}-\\d{2}T.*(?:Z|[+-]\\d{2}:\\d{2})").matches(value) &&
                    runCatching { OffsetDateTime.parse(value) }.isSuccess) { "观测时刻需要含 Z 或时区偏移的有效 ISO8601；闰秒请使用显式数值时间" }
                put("value", value)
            } else put("value", time.scienceNumber("value", if (format == "JD") 0.0 else -2400000.5, 1e8))
        }
    }
}

/** Reference frame, position epoch and equinox are different concepts. Coordinates are displayed, never transformed. */
internal fun compileScientificCoordinates(value: JsonObject): JsonObject {
    val system = value.scienceText("system", 24)
    return when (system) {
        "equatorial" -> {
            value.keysOnly("system", "frame", "epoch", "equinox", "longitudeUnit", "referencePosition")
            val frame = value.scienceText("frame", 12)
            require(frame in setOf("ICRS", "FK5")) { "赤道坐标仅支持明确标记的 ICRS 或 FK5" }
            val epoch = value.scienceText("epoch", 16)
            require(Regex("J\\d{4}(?:\\.\\d{1,6})?").matches(epoch)) { "epoch 使用 Julian epoch，如 J2000.0；它不是观测时刻" }
            val unit = value.scienceText("longitudeUnit", 8)
            require(unit in setOf("deg", "h")) { "赤经单位需要 deg 或 h（24 h = 360 deg）" }
            val position = value.scienceText("referencePosition", 20)
            require(position in setOf("BARYCENTER", "GEOCENTER")) { "赤道点图需要明确 BARYCENTER/GEOCENTER；站心位置请使用完整地平坐标" }
            if (frame == "ICRS") require("equinox" !in value) { "ICRS 不使用 equinox；不要把它标成 FK5/J2000" }
            else require(value.scienceText("equinox", 16) == "J2000.0") { "本阶段 FK5 仅展示 J2000.0 分点的数据" }
            buildJsonObject {
                put("system", system); put("frame", frame); put("epoch", epoch); put("longitudeUnit", unit); put("referencePosition", position)
                if (frame == "FK5") put("equinox", "J2000.0")
            }
        }
        "horizontal" -> {
            value.keysOnly("system", "frame", "longitudeUnit", "observer", "time", "refraction")
            require(value.scienceText("frame") == "topocentric" && value.scienceText("longitudeUnit") == "deg") { "地平坐标需要 topocentric 与 deg；方位角北为 0°、向东增加" }
            val observer = value.scienceObject("observer")
            observer.keysOnly("latitudeDeg", "longitudeDeg", "elevationM")
            val refraction = value.scienceText("refraction", 16)
            require(refraction in setOf("none", "included")) { "refraction 需要 none 或 included；应用不会施加折射修正" }
            buildJsonObject {
                put("system", system); put("frame", "topocentric"); put("longitudeUnit", "deg"); put("refraction", refraction)
                put("observer", buildJsonObject {
                    put("latitudeDeg", observer.scienceNumber("latitudeDeg", -90.0, 90.0))
                    put("longitudeDeg", observer.scienceNumber("longitudeDeg", -180.0, 180.0))
                    put("elevationM", observer.scienceNumber("elevationM", -500.0, 100000.0))
                })
                put("time", compileScientificTime(value.scienceObject("time")))
            }
        }
        else -> error("本阶段只接受 equatorial / horizontal；不自动推断或转换参考架")
    }
}

internal fun compileScientificAxis(axis: JsonObject): JsonObject {
    axis.keysOnly("label", "quantity", "unit", "scale", "reverse", "time", "band")
    val unit = axis.scienceText("unit", 24)
    require(unit in scientificUnits) { "不支持的单位 $unit；使用目录中单位子集，不自动换算" }
    require(axis.scienceText("quantity", 80) == scientificUnits.getValue(unit)) { "quantity 与单位维度不匹配" }
    require((unit == "mag") == ("band" in axis)) { "星等轴需要明确 band；其他轴不使用 band" }
    val scale = axis.text("scale", "linear", 12)
    require(scale in setOf("linear", "log")) { "scale 需要 linear 或 log" }
    return buildJsonObject {
        put("label", axis.scienceText("label", 80)); put("quantity", axis.scienceText("quantity", 80))
        put("unit", unit); put("dimension", scientificUnits.getValue(unit)); put("scale", scale); put("reverse", axis.flag("reverse", false))
        if (unit == "mag") put("band", axis.scienceText("band", 48))
        if ("time" in axis) {
            require(unit == "d" && scale == "linear") { "JD/MJD 时间轴必须为 d 和 linear" }
            put("time", compileScientificTime(axis.scienceObject("time"), axis = true))
        }
    }
}

internal fun compileScientificUncertainty(error: JsonObject): JsonObject {
    error.keysOnly("minus", "plus", "kind", "confidence")
    val kind = error.scienceText("kind", 16)
    require(kind in setOf("standard", "interval")) { "误差 kind 需要 standard（1σ）或 interval" }
    require((kind == "interval") == ("confidence" in error)) { "interval 必须声明 confidence；standard 固定为 1σ，不填置信概率" }
    return buildJsonObject {
        put("minus", error.scienceNumber("minus", 0.0)); put("plus", error.scienceNumber("plus", 0.0)); put("kind", kind)
        if (kind == "interval") {
            val confidence = error.scienceNumber("confidence", 0.0, 1.0)
            require(confidence > 0 && confidence < 1) { "confidence 必须大于 0 且小于 1" }
            put("confidence", confidence)
        }
    }
}
