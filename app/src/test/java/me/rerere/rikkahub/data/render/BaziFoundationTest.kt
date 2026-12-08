package me.rerere.rikkahub.data.render

import com.tyme.eightchar.ChildLimit
import com.tyme.lunar.LunarHour
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors

class BaziFoundationTest {
    private fun input(extra:String="", time:String="2000-02-29T12:00:00") = compileEntertainmentSpec("bazi",
        """{"version":1,"localTime":"$time","timeZone":"+08:00"$extra}""")
    private fun result(extra:String="", time:String="2000-02-29T12:00:00") = BaziCalculator.calculate(input(extra,time))

    @Test fun `existing input gains bounded relations and explicit rule metadata without timelines`() {
        val r=result()
        assertEquals("bazi-fixed08-v2",r["rulesetId"]!!.jsonPrimitive.content)
        assertEquals("second",r["rules"]!!.jsonObject["inputPrecision"]!!.jsonPrimitive.content)
        assertEquals("minute",result(time="2000-02-29T12:00")["rules"]!!.jsonObject["inputPrecision"]!!.jsonPrimitive.content)
        assertFalse("onset" in r);assertFalse("minor" in r);assertFalse("monthly" in r);assertFalse("onsetComparison" in r)
        val relations=r["relations"]!!.jsonArray.map { it.jsonObject }
        assertTrue(relations.any { it["kind"]!!.jsonPrimitive.content=="branch_harm" && it["from"]!!.jsonPrimitive.int==1 && it["to"]!!.jsonPrimitive.int==2 })
        assertTrue(relations.size<=24)
        assertEquals(relations.size,relations.map { "${it["kind"]}-${it["from"]}-${it["to"]}" }.toSet().size)
        r["elements"]!!.jsonObject.values.forEach { counts ->
            assertEquals(setOf("木","火","土","金","水"),counts.jsonObject.keys)
        }
        assertEquals(4,r["elements"]!!.jsonObject["明干"]!!.jsonObject.values.sumOf { it.jsonPrimitive.int })
        assertEquals(0,r["elements"]!!.jsonObject["明干"]!!.jsonObject["水"]!!.jsonPrimitive.int)
    }

    @Test fun `Jie bounds use the same exact instant as year and month switching`() {
        val before=result(time="2024-02-04T16:27:06")
        val exact=result(time="2024-02-04T16:27:07")
        val after=result(time="2024-02-04T16:27:08")
        val b=before["termBounds"]!!.jsonObject;val e=exact["termBounds"]!!.jsonObject;val a=after["termBounds"]!!.jsonObject
        assertEquals("立春",b["nextJie"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(1,b["untilNextSeconds"]!!.jsonPrimitive.long)
        assertEquals("立春",e["previousJie"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("2024-02-04T08:27:07Z",e["previousJie"]!!.jsonObject["utc"]!!.jsonPrimitive.content)
        assertEquals(0,e["sincePreviousSeconds"]!!.jsonPrimitive.long)
        assertEquals(1,a["sincePreviousSeconds"]!!.jsonPrimitive.long)
        fun year(r:JsonObject)=r["pillars"]!!.jsonArray[0].jsonObject["value"]!!.jsonPrimitive.content
        assertEquals("癸卯",year(before));assertEquals("甲辰",year(exact));assertEquals(year(exact),year(after))
        for(time in listOf("1900-01-01T00:00:00","2100-12-31T23:59:59")) {
            val bounds=result(time=time)["termBounds"]!!.jsonObject
            assertTrue(bounds["sincePreviousSeconds"]!!.jsonPrimitive.long>=0)
            assertTrue(bounds["untilNextSeconds"]!!.jsonPrimitive.long>0)
        }
    }

    @Test fun `optional layers keep minor fortunes distinct from annual pillars and term months`() {
        val r=result(""", "gender":"man","minorCount":3,"monthlyYear":2024,"annualStart":2001,"annualCount":3,"compareOnset":true""")
        assertFalse("decades" in r)
        val minor=r["minor"]!!.jsonArray
        assertEquals(listOf(2001,2002,2003),minor.map { it.jsonObject["year"]!!.jsonPrimitive.int })
        assertEquals(listOf("戊申","己酉","庚戌"),minor.map { it.jsonObject["value"]!!.jsonPrimitive.content })
        assertNotEquals(minor[0].jsonObject["value"],r["annual"]!!.jsonArray[0].jsonObject["value"])
        val months=r["monthly"]!!.jsonArray.map { it.jsonObject }
        assertEquals(12,months.size)
        assertEquals("丙寅",months.first()["value"]!!.jsonPrimitive.content)
        assertEquals("立春",months.first()["start"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("2024-02-04T08:27:07Z",months.first()["start"]!!.jsonObject["utc"]!!.jsonPrimitive.content)
        months.zipWithNext().forEach { (a,b) -> assertEquals(a["end"],b["start"]) }
        assertTrue(months.last()["end"]!!.jsonObject["utc"]!!.jsonPrimitive.content.startsWith("2025-02"))
        val comparison=r["onsetComparison"]!!.jsonArray.map { it.jsonObject }
        assertEquals(baziOnsetMethods,comparison.map { it["id"]!!.jsonPrimitive.content })
        assertEquals(4,comparison.map { it["timeUtc08"] }.toSet().size)
        val chosen=result(""", "gender":"man","minorCount":1,"onsetMethod":"lunar_sect1"""")
        assertEquals("2001-11-08T12:00",chosen["onset"]!!.jsonObject["timeUtc08"]!!.jsonPrimitive.content)
        assertFalse("onsetComparison" in chosen)
    }

    @Test fun `new options reject invented conventions unbounded timelines and ambiguous types`() {
        for(extra in listOf(
            """, "onsetMethod":"custom"""", """, "compareOnset":"true"""", """, "compareOnset":true""",
            """, "minorCount":1""", """, "minorCount":-1""", """, "minorCount":11,"gender":"man"""",
            """, "minorCount":null""", """, "monthlyYear":"2024"""", """, "monthlyYear":2101"""
        )) assertTrue(extra,runCatching { input(extra) }.isFailure)
        val schema=entertainmentInputSchema("bazi")["properties"]!!.jsonObject
        assertEquals(baziOnsetMethods,schema["onsetMethod"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("boolean",schema["compareOnset"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test fun `all onset conventions and day boundaries restore global providers even after failure`() {
        val pillarsBefore=LunarHour.provider;val onsetBefore=ChildLimit.provider
        val cases=baziOnsetMethods.flatMap { method -> listOf("zi23","midnight").map { boundary ->
            input(""", "gender":"woman","decadeCount":1,"compareOnset":true,"onsetMethod":"$method","dayBoundary":"$boundary"""", "2023-01-22T23:30:00")
        } }
        val expected=cases.map(BaziCalculator::calculate)
        val pool=Executors.newFixedThreadPool(4)
        try {
            (0..23).map { i -> pool.submit<JsonObject> { BaziCalculator.calculate(cases[i%cases.size]) } }
                .forEachIndexed { i,f -> assertEquals(expected[i%cases.size],f.get()) }
        } finally { pool.shutdownNow() }
        val broken=JsonObject(cases.first()+("time" to buildJsonObject {put("utc08","invalid")}))
        assertTrue(runCatching { BaziCalculator.calculate(broken) }.isFailure)
        assertSame(pillarsBefore,LunarHour.provider);assertSame(onsetBefore,ChildLimit.provider)
    }
}
