package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import java.time.*

internal val entertainmentRendererIds = setOf("astrology", "bazi", "zodiac_daily")
internal const val MAX_ENTERTAINMENT_CHARS = 4096
internal const val BAZI_EXAMPLE = """{"version":1,"localTime":"2000-02-29T12:00:00","timeZone":"Asia/Shanghai","dayBoundary":"zi23","gender":"woman","decadeCount":8,"minorCount":3,"monthlyYear":2026,"annualStart":2026,"annualCount":5}"""
internal val baziOnsetMethods = listOf("default", "china95", "lunar_sect1", "lunar_sect2")
internal const val ASTROLOGY_EXAMPLE = """{"version":1,"localTime":"2000-02-29T12:00:00","timeZone":"Asia/Shanghai","latitude":31.23,"longitude":121.47,"houses":"whole_sign"}"""
internal const val ZODIAC_EXAMPLE = """{"version":1,"sign":"pisces","date":"2026-12-05","seed":42}"""
internal val zodiacSigns = listOf("aries","taurus","gemini","cancer","leo","virgo","libra","scorpio","sagittarius","capricorn","aquarius","pisces")
internal val entertainmentRendererSpecs = listOf(
    RendererSpec("astrology", "离线占星轮盘", "Strict JSON v1; locally calculated tropical geocentric chart", ASTROLOGY_EXAMPLE,
        maxChars = MAX_ENTERTAINMENT_CHARS, notes = "Entertainment chart. Required version:1, localTime (ISO Gregorian date+time, 1900..2100), timeZone (explicit IANA zone or UTC offset). Bundled IANA 2026f rules are used independently of the device. Optional offset resolves a repeated local time; gaps are rejected. Optional latitude -90..90 and longitude -180..180 must occur together, east positive, degrees. houses:none(default)|whole_sign|equal; houses require location. At abs(latitude)>=66 houses are omitted and disclosed. Ten geocentric apparent ecliptic-of-date positions use Astronomy Engine 2.1.19; longitude precision is display rounding, not a precision guarantee. Fixed major aspects with explicit 6-degree orb. Optional title <=80 characters. No sidereal zodiac, Placidus, predictions or author-calculated planet fields. All offline. Use calculate_entertainment for a calculated JSON result and then display its source in an astrology fence unchanged."),
    RendererSpec("bazi", "八字详细排盘", "Strict JSON v1; native Tyme 1.5.2 calculation", BAZI_EXAMPLE,
        maxChars = MAX_ENTERTAINMENT_CHARS, notes = "Entertainment/traditional calendar only. Required version:1, localTime/timeZone; optional offset resolves DST overlap. Known Gregorian birth time required; ask, never invent. All calculations use FIXED UTC+08 civil time; no solar-time correction. dayBoundary:zi23(default)|midnight controls the late-Zi DAY pillar; the hour stem retains Tyme's own rule. Four pillars, term boundaries, versioned pair relations, hidden stems, ten gods and separate five-element counts are local results, not inferred strength. Optional gender:man|woman is a traditional timeline direction input; never infer it. decadeCount:0(default)..10, minorCount:0(default)..10 (minor fortunes FROM THE ONSET YEAR), compareOnset:false(default) all require gender when used. onsetMethod:default(default)|china95|lunar_sect1|lunar_sect2; compareOnset returns all four onset times only when requested. monthlyYear:1900..2100 returns twelve term months from Lichun, not lunar months. annualStart:1900..2100 plus annualCount:1..10 returns separate annual pillars, not minor fortunes. Request only needed timeline layers. Optional title<=80. No invented pillar/energy/probability fields. Use calculate_entertainment and present unchanged source in a bazi fence."),
    RendererSpec("zodiac_daily", "每日星座趣味卡", "Strict JSON v1; deterministic offline Tracery card", ZODIAC_EXAMPLE,
        maxChars = MAX_ENTERTAINMENT_CHARS, notes = "Entertainment writing, not a forecast or factual astrology calculation. Required version:1, sign:"+zodiacSigns.joinToString("|")+", date:ISO Gregorian date 1900..2100. Optional seed:signed32(default42), title<=80. App-owned Tracery 2.8.4 grammar-v1; identical input always yields the same card, no automatic refresh/network. No birth-date guessing at zodiac boundaries. All text literal; arbitrary grammar/HTML/scripts/URLs are rejected."),
)

internal fun entertainmentInputSchema(kind:String):JsonObject=buildJsonObject {
    put("type","object");put("additionalProperties",false)
    put("required",JsonArray((if(kind=="zodiac_daily") listOf("version","sign","date") else listOf("version","localTime","timeZone")).map(::JsonPrimitive)))
    put("properties",buildJsonObject {
        fun field(name:String,type:String,description:String,options:List<String>?=null)=put(name,buildJsonObject {
            put("type",type);put("description",description);options?.let { put("enum",JsonArray(it.map(::JsonPrimitive))) }
        })
        put("version",buildJsonObject { put("type","integer");put("const",1);put("description","Required schema version 1.") })
        field("title","string","Optional plain title, 1..80 characters.")
        if(kind=="zodiac_daily") {
            field("sign","string","Required explicit sign; do not guess from a boundary date.",zodiacSigns)
            field("date","string","Required ISO Gregorian date, 1900..2100. Never silently refresh to today.")
            field("seed","integer","Optional signed32 seed; default42; same input reproduces the same app-owned Tracery grammar-v1 text.")
        }else {
            field("localTime","string","Required known ISO Gregorian local date and time to whole seconds; years1900..2100. Ask if time is unknown; no fabricated hour.")
            field("timeZone","string","Required IANA timezone or numeric UTC offset, no location inference. Bundled IANA 2026f is authoritative, independent of device/JDK timezone rules. DST gaps fail.")
            field("offset","string","Optional UTC offset such as -04:00. Required when localTime occurs twice at a DST overlap; must match zone rules.")
            if(kind=="astrology") {
                field("latitude","number","Optional degrees north -90..90; must occur with longitude. Houses require both.")
                field("longitude","number","Optional degrees east -180..180; must occur with latitude.")
                field("houses","string","Optional default none. Whole-sign or equal only; abs(latitude)>=66 explicitly falls back to no houses.",listOf("none","whole_sign","equal"))
            }else {
                field("dayBoundary","string","Optional zi23(default) or midnight: late-Zi DAY pillar uses next/current day. Hour stem retains Tyme's own rule. FIXED UTC+08; no solar time.",listOf("zi23","midnight"))
                field("gender","string","Optional traditional direction input, required if decadeCount>0, minorCount>0 or compareOnset=true. Ask, never infer.",listOf("man","woman"))
                field("decadeCount","integer","Optional default0; range0..10. Positive requires gender. Traditional nominal-age ranges, not full ages.")
                field("onsetMethod","string","Optional default default: seconds method; alternatives are separate traditional conventions, not precision rankings.",baziOnsetMethods)
                field("compareOnset","boolean","Optional false. With explicit gender, return four onset conventions; no duplicate decade timelines.")
                field("minorCount","integer","Optional default0; range0..10, requires gender. Minor fortunes start at the chosen onset YEAR, not birth and not annual year pillars.")
                field("monthlyYear","integer","Optional1900..2100. Return twelve term months of this labelled year, Lichun to next Lichun; not lunar/calendar months.")
                field("annualStart","integer","Optional Gregorian label year1900..2100; must occur with annualCount. Year pillar spans Lichun to next Lichun, not Jan1.")
                field("annualCount","integer","Optional1..10; must occur with annualStart; last year<=2100. Annual pillars are not minor fortunes.")
            }
        }
    })
}

internal fun entertainmentManifest(kinds:Set<String>, includeParameters: Boolean = true):JsonObject=buildJsonObject {
    put("tool","calculate_entertainment")
    put("description","Offline entertainment calculation and reproducible charts; no prediction, network, personal-data inference or settings changes.")
    put("libraries",buildJsonArray { entertainmentRendererSpecs.forEach { spec -> add(buildJsonObject {
        put("id",spec.id);put("description",if (includeParameters) spec.notes else "Offline ${spec.title}; select renderer=${spec.id} for input details.");put("enabled",spec.id in kinds)
        put("engine",when(spec.id){"bazi"->"Tyme1.5.2";"astrology"->"Astronomy Engine2.1.19 + AstroChart3.0.2";else->"Tracery2.8.4 / daily-grammar-v1"})
        if(spec.id in kinds) {
            if (includeParameters) { put("parameters",entertainmentInputSchema(spec.id));put("example",Json.parseToJsonElement(spec.example)) }
        } else put("status","disabled_by_user_or_unavailable")
    }) } })
    put("other",buildJsonObject { put("time_zone_data", "Bundled IANA ${BundledTimeZones.version}; civil input1900..2100; no platform fallback; gaps rejected, overlaps require matching offset."); put("source_format","Pass renderer and JSON-string source; preserve returned source unchanged in a matching Markdown fence.");put("snapshot_scope","current_request");put("personal_data","Ask for missing information. Results contain only this request; not injected globally.") })
}

internal fun compileEntertainmentSpec(kind: String, source: String): JsonObject {
    require(kind in entertainmentRendererIds && source.length <= MAX_ENTERTAINMENT_CHARS) { "Unknown renderer or source exceeds 4096 characters" }
    // A small source/depth budget precedes the JSON parser, including malicious tool inputs.
    var depth = 0; var quoted = false; var escaped = false
    source.forEach { c ->
        if (quoted) { if (escaped) escaped=false else if (c=='\\') escaped=true else if (c=='\"') quoted=false }
        else when (c) { '\"' -> quoted=true; '{','[' -> require(++depth<=4) { "JSON nesting exceeds 4" }; '}',']' -> depth-- }
    }
    val input = Json.parseToJsonElement(source) as? JsonObject ?: error("Expected JSON object")
    val common = setOf("version","title")
    val time = setOf("localTime","timeZone","offset")
    val allowed = common + when(kind) {
        "astrology" -> time + setOf("latitude","longitude","houses")
        "bazi" -> time + setOf("dayBoundary","gender","decadeCount","annualStart","annualCount","onsetMethod","compareOnset","minorCount","monthlyYear")
        else -> setOf("sign","date","seed")
    }
    require(input.keys.all { it in allowed }) { "Unknown $kind parameter" }
    fun string(key: String, default: String? = null): String = input[key]?.let {
        (it as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("$key must be text")
    } ?: default ?: error("Missing $key")
    fun integer(key: String, default: Int, min: Int, max: Int): Int = (input[key]?.let {
        (it as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: error("$key must be an integer")
    } ?: default).also { require(it in min..max) { "$key must be $min..$max" } }
    fun number(key: String, min: Double, max: Double): Double = ((input[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
        ?: error("$key must be a number")).also { require(it.isFinite() && it in min..max) { "Invalid $key" } }
    fun boolean(key: String, default: Boolean): Boolean = input[key]?.let {
        (it as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: error("$key must be a boolean")
    } ?: default
    require(integer("version",0,1,1)==1)
    val title=string("title", when(kind) { "bazi" -> "八字排盘"; "astrology" -> "占星轮盘"; else -> "每日星座" })
    require(title.length in 1..80 && title.none { it.code<32 }) { "Invalid title" }
    return buildJsonObject {
        put("version",1); put("kind",kind); put("title",title)
        if (kind=="zodiac_daily") {
            val sign=string("sign"); require(sign in zodiacSigns) { "Unknown zodiac sign" }
            val date=LocalDate.parse(string("date")); require(date.year in 1900..2100)
            put("sign",sign); put("date",date.toString()); put("seed",integer("seed",42,Int.MIN_VALUE,Int.MAX_VALUE))
        } else {
            val localText=string("localTime")
            val local=LocalDateTime.parse(localText); require(local.year in 1900..2100 && local.nano==0) { "Year must be 1900..2100, whole seconds" }
            val zoneName=string("timeZone"); require(zoneName.length<=80)
            val supplied=input["offset"]?.let { ZoneOffset.of(string("offset")) }
            val resolved=BundledTimeZones.resolve(local,zoneName,supplied)
            val offset=resolved.offset;val instant=resolved.instant
            val fixed=LocalDateTime.ofInstant(instant,ZoneOffset.ofHours(8))
            require(fixed.year in 1900..2100) { "Normalized date is outside the supported range" }
            put("time",buildJsonObject {
                put("localTime",local.toString()); put("timeZone",resolved.zoneId); put("offset",offset.id); put("utc",instant.toString())
                put("utc08",fixed.toString()); put("tzdb",resolved.dataVersion);put("timeSource",resolved.source)
                put("inputPrecision",if(localText.substringAfter('T').count { it==':' }>=2) "second" else "minute")
            })
            if (kind=="astrology") {
                val houses=string("houses","none"); require(houses in setOf("none","whole_sign","equal")) { "Unsupported house system" }
                val hasLocation=input.containsKey("latitude") || input.containsKey("longitude")
                require(hasLocation || houses=="none") { "Houses require latitude and longitude" }
                if (hasLocation) { put("latitude",number("latitude",-90.0,90.0)); put("longitude",number("longitude",-180.0,180.0)) }
                put("houses",houses)
            } else {
                val boundary=string("dayBoundary","zi23"); require(boundary in setOf("zi23","midnight"))
                val gender=input["gender"]?.let { string("gender").also { require(it in setOf("man","woman")) } }
                val count=integer("decadeCount",0,0,10)
                val minor=integer("minorCount",0,0,10)
                val compare=boolean("compareOnset",false)
                val method=string("onsetMethod","default");require(method in baziOnsetMethods) { "Unknown onset method" }
                require((count==0 && minor==0 && !compare) || gender!=null) { "Timeline requires traditional direction input gender; do not infer it" }
                require(input.containsKey("annualStart")==input.containsKey("annualCount")) { "annualStart and annualCount must occur together" }
                put("dayBoundary",boundary); gender?.let { put("gender",it) }; put("decadeCount",count)
                put("minorCount",minor);put("onsetMethod",method);put("compareOnset",compare)
                if(input.containsKey("monthlyYear")) put("monthlyYear",integer("monthlyYear",2000,1900,2100))
                if (input.containsKey("annualStart")) {
                    val year=integer("annualStart",2000,1900,2100); val years=integer("annualCount",1,1,10)
                    require(year+years-1<=2100); put("annualStart",year); put("annualCount",years)
                }
            }
        }
    }
}
