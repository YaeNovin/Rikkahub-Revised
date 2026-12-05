package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.util.TimeZone
import java.util.zip.GZIPInputStream

class BundledTimeZonesTest {
    private fun choices(local:String,zone:String)=BundledTimeZones.validOffsets(LocalDateTime.parse(local),zone).map {it.id}
    @Test fun `pinned IANA timezone data agrees with independent reader oracle for all zones`() {
        val data=GZIPInputStream(javaClass.getResourceAsStream("/timezones/oracle.json.gz")!!).bufferedReader().use {it.readText()}
        val oracle=Json.parseToJsonElement(data).jsonObject
        assertEquals(BundledTimeZones.version,oracle["version"]!!.jsonPrimitive.content)
        val seen=mutableSetOf<String>()
        oracle["cases"]!!.jsonArray.forEach {row ->
            val c=row.jsonArray;val zone=c[0].jsonPrimitive.content;seen+=zone
            val instant=Instant.ofEpochSecond(c[1].jsonPrimitive.long);val expected=ZoneOffset.ofTotalSeconds(c[2].jsonPrimitive.int)
            assertEquals("$zone $instant",expected,BundledTimeZones.offsetAt(instant,zone))
            val local=LocalDateTime.parse(c[3].jsonPrimitive.content)
            if(local.year in 1900..2100) {
                assertTrue("$zone $local $expected",expected in BundledTimeZones.validOffsets(local,zone))
                assertEquals(instant,BundledTimeZones.resolve(local,zone,expected).instant)
            }
        }
        assertEquals(BundledTimeZones.availableZoneIds(),seen)
    }
    @Test fun `political changes use bundled rules instead of old JDK rules`() {
        val t=BundledTimeZones.resolve(LocalDateTime.parse("2026-12-05T12:00"),"America/Havana")
        assertEquals("2026-12-05T16:00:00Z",t.instant.toString())
        assertEquals("2026f",t.dataVersion);assertEquals("bundled-iana",t.source)
        assertEquals(listOf("-07:00"),choices("2026-12-05T12:00","America/Vancouver"))
        assertEquals(listOf("-06:00"),choices("2026-12-05T12:00","America/Edmonton"))
        assertEquals(listOf("-05:00"),choices("2026-12-05T12:00","America/Winnipeg"))
    }
    @Test fun `gaps folds half hour jumps and a skipped date have exact offsets`() {
        assertTrue(choices("2026-03-08T02:30","America/New_York").isEmpty())
        assertEquals(listOf("-04:00","-05:00"),choices("2026-11-01T01:30","America/New_York"))
        assertEquals(listOf("+11:00","+10:30"),choices("2026-04-05T01:45","Australia/Lord_Howe"))
        assertTrue(choices("2026-10-04T02:15","Australia/Lord_Howe").isEmpty())
        assertTrue(choices("2011-12-30T12:00","Pacific/Apia").isEmpty())
        assertEquals(listOf("+05:45"),choices("2026-12-05T12:00","Asia/Kathmandu"))
        assertEquals(listOf("+05:41:16"),choices("1900-01-01T12:00","Asia/Kathmandu"))
        assertTrue(choices("1991-04-14T02:30","Asia/Shanghai").isEmpty())
        assertEquals(listOf("+09:00","+08:00"),choices("1991-09-15T01:30","Asia/Shanghai"))
    }
    @Test fun `matching offsets are required for repeated times without changing process defaults`() {
        val before=TimeZone.getDefault()
        try {for(default in listOf("UTC","Asia/Shanghai","America/New_York")) {
            TimeZone.setDefault(TimeZone.getTimeZone(default))
            val local=LocalDateTime.parse("2026-11-01T01:30")
            assertTrue(runCatching {BundledTimeZones.resolve(local,"America/New_York")}.isFailure)
            assertEquals("2026-11-01T05:30:00Z",BundledTimeZones.resolve(local,"America/New_York",ZoneOffset.ofHours(-4)).instant.toString())
            assertEquals("2026-11-01T06:30:00Z",BundledTimeZones.resolve(local,"America/New_York",ZoneOffset.ofHours(-5)).instant.toString())
            assertTrue(runCatching {BundledTimeZones.resolve(local,"America/New_York",ZoneOffset.ofHours(8))}.isFailure)
        }}finally{TimeZone.setDefault(before)}
    }
    @Test fun `explicit fixed offsets and historical aliases stay deterministic`() {
        val local=LocalDateTime.parse("2026-12-05T12:00")
        assertEquals("2026-12-05T06:15:00Z",BundledTimeZones.resolve(local,"UTC+05:45").instant.toString())
        assertEquals("explicit-fixed-offset",BundledTimeZones.resolve(local,"+08:00").source)
        assertEquals(BundledTimeZones.resolve(local,"Asia/Kathmandu").instant,BundledTimeZones.resolve(local,"Asia/Katmandu").instant)
        assertTrue(runCatching {BundledTimeZones.resolve(local,"Invalid/Region")}.isFailure)
        assertTrue(runCatching {BundledTimeZones.resolve(local,"CST")}.isFailure)
        assertTrue(runCatching {BundledTimeZones.resolve(LocalDateTime.parse("2102-01-01T00:00"),"Asia/Shanghai")}.isFailure)
    }
    @Test fun `model source and render metadata use the same pinned UTC conversion`() {
        val spec=compileEntertainmentSpec("bazi","""{"version":1,"localTime":"2026-12-05T12:00","timeZone":"America/Havana"}""")
        val time=spec["time"]!!.jsonObject
        assertEquals("2026-12-05T16:00:00Z",time["utc"]!!.jsonPrimitive.content)
        assertEquals("2026-12-06T00:00",time["utc08"]!!.jsonPrimitive.content)
        assertEquals("2026f",time["tzdb"]!!.jsonPrimitive.content)
    }
}
