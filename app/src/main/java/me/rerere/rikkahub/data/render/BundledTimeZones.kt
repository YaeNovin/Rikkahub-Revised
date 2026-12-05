package me.rerere.rikkahub.data.render

import java.io.DataInputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.*

/** Scoped civil-time rules for reproducible entertainment/scientific inputs.
 * No global ZoneRulesProvider registration, device-zone change, network lookup,
 * Java serialization or fallback to an older Android/JDK ruleset.
 */
internal object BundledTimeZones {
    const val version="2026f"
    private const val resource="/timezones/iana-2026f.bin.gz"
    private data class Rules(val initial:Int,val instants:LongArray,val offsets:IntArray) {
        val candidates=(listOf(initial)+offsets.toList()).distinct()
        fun at(epoch:Long):Int {
            val found=instants.binarySearch(epoch)
            val index=if(found>=0) found else -found-2
            return if(index<0) initial else offsets[index]
        }
    }
    private data class Database(val start:Long,val end:Long,val rules:List<Rules>,val zones:Map<String,Int>)
    private val database by lazy {
        val manifest=Json.parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/timezones/manifest.json")) {
            "Bundled timezone manifest is missing"
        }.bufferedReader(Charsets.UTF_8).use {it.readText()}).jsonObject
        require(manifest.getValue("ianaVersion").jsonPrimitive.content==version)
        val bytes=checkNotNull(javaClass.getResourceAsStream(resource)) {"Bundled IANA timezone data is missing"}.use {it.readBytes()}
        val digest=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {"%02x".format(it.toInt() and 255)}
        require(digest==manifest.getValue("dataSha256").jsonPrimitive.content) {"Bundled timezone checksum mismatch"}
        DataInputStream(GZIPInputStream(bytes.inputStream())).use { input ->
            val magic=ByteArray(5).also(input::readFully)
            require(magic.contentEquals("RKTZ1".toByteArray(Charsets.US_ASCII)) && input.readUTF()==version)
            val start=input.readLong();val end=input.readLong();require(start<end)
            val count=input.readUnsignedShort();require(count in 1..1024)
            fun offset():Int=input.readInt().also {require(it in -64800..64800)}
            val rules=List(count) {
                val initial=offset();val n=input.readUnsignedShort();require(n<=2048)
                val instants=LongArray(n);val offsets=IntArray(n)
                repeat(n) { i ->
                    instants[i]=input.readLong();offsets[i]=offset()
                    require(instants[i]>start && instants[i]<end && (i==0 || instants[i]>instants[i-1]))
                }
                Rules(initial,instants,offsets)
            }
            val zoneCount=input.readUnsignedShort();require(zoneCount in 1..1024)
            val zones=buildMap {
                repeat(zoneCount) {
                    val name=input.readUTF();val index=input.readUnsignedShort()
                    require(name.length in 1..80 && index in rules.indices && !containsKey(name))
                    put(name,index)
                }
            }
            require(input.read()==-1 && zones.size==manifest.getValue("zones").jsonPrimitive.int)
            Database(start,end,rules,zones)
        }
    }

    internal data class Resolved(val zoneId:String,val offset:ZoneOffset,val instant:Instant,val source:String,val dataVersion:String)

    private fun fixed(name:String):ZoneOffset? = when {
        name in setOf("Z","UTC","GMT","UT") -> ZoneOffset.UTC
        name.startsWith('+') || name.startsWith('-') -> ZoneOffset.of(name)
        else -> listOf("UTC","GMT","UT").firstOrNull {name.startsWith(it+"+") || name.startsWith(it+"-")}
            ?.let {ZoneOffset.of(name.removePrefix(it))}
    }
    fun availableZoneIds():Set<String> = database.zones.keys
    private fun rules(name:String):Rules=database.rules[database.zones[name] ?: error("Unknown IANA time zone: $name; use an explicit region or UTC offset")]
    fun offsetAt(instant:Instant,name:String):ZoneOffset {
        fixed(name)?.let {return it}
        val data=database
        require(instant.epochSecond>=data.start && instant.epochSecond<data.end) {"Instant is outside bundled timezone coverage (1899..2101 UTC)"}
        return ZoneOffset.ofTotalSeconds(rules(name).at(instant.epochSecond))
    }
    fun validOffsets(local:LocalDateTime,name:String):List<ZoneOffset> {
        fixed(name)?.let {return listOf(it)}
        val data=database;val rule=rules(name);val wall=local.toEpochSecond(ZoneOffset.UTC)
        require(wall-64800>=data.start && wall+64800<data.end) {"Local time is outside bundled timezone coverage"}
        return rule.candidates.filter {candidate -> rule.at(wall-candidate)==candidate}
            .sortedBy {wall-it}.map(ZoneOffset::ofTotalSeconds)
    }
    fun resolve(local:LocalDateTime,name:String,supplied:ZoneOffset?=null):Resolved {
        require(local.nano==0 && local.year in 1900..2100) {"Civil date must be 1900..2100 to whole seconds"}
        val offsets=validOffsets(local,name)
        require(offsets.isNotEmpty()) {"Local time is in a timezone gap; choose a valid time"}
        require(offsets.size==1 || supplied!=null) {"Repeated local time requires an explicit offset: $offsets"}
        val offset=supplied ?: offsets.single()
        require(offset in offsets) {"Offset does not match bundled timezone rules for the selected local time"}
        val fixed=fixed(name)
        return Resolved(if(fixed!=null) fixed.id else name,offset,local.toInstant(offset),
            if(fixed!=null) "explicit-fixed-offset" else "bundled-iana",if(fixed!=null) "fixed-offset" else version)
    }
}
