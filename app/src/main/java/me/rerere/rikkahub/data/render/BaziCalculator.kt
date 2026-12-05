package me.rerere.rikkahub.data.render

import com.tyme.eightchar.ChildLimit
import com.tyme.eightchar.provider.impl.DefaultChildLimitProvider
import com.tyme.eightchar.provider.impl.DefaultEightCharProvider
import com.tyme.eightchar.provider.impl.LunarSect2EightCharProvider
import com.tyme.enums.Gender
import com.tyme.lunar.LunarHour
import com.tyme.sixtycycle.SixtyCycle
import com.tyme.sixtycycle.SixtyCycleYear
import com.tyme.solar.SolarTime
import kotlinx.serialization.json.*
import java.time.LocalDateTime

/** Tyme providers are global. No lazy/library objects escape this transaction. */
internal object BaziCalculator {
    private val lock = Any()
    fun calculate(input: JsonObject): JsonObject = synchronized(lock) {
        val previousPillars=LunarHour.provider; val previousOnset=ChildLimit.provider
        try {
            LunarHour.provider=if(input.getValue("dayBoundary").jsonPrimitive.content=="zi23") DefaultEightCharProvider() else LunarSect2EightCharProvider()
            ChildLimit.provider=DefaultChildLimitProvider()
            val date=LocalDateTime.parse(input.getValue("time").jsonObject.getValue("utc08").jsonPrimitive.content)
            val solar=SolarTime.fromYmdHms(date.year,date.monthValue,date.dayOfMonth,date.hour,date.minute,date.second)
            val hour=solar.getLunarHour(); val chart=hour.getEightChar(); val master=chart.day.getHeavenStem()
            val pillars=listOf(chart.year,chart.month,chart.day,chart.hour)
            fun pillar(cycle: SixtyCycle, label: String): JsonObject = buildJsonObject {
                val stem=cycle.getHeavenStem(); val branch=cycle.getEarthBranch()
                put("label",label); put("value",cycle.toString()); put("stem",stem.toString()); put("branch",branch.toString())
                put("stemElement",stem.getElement().toString()); put("branchElement",branch.getElement().toString())
                put("stemPolarity",stem.getYinYang().toString()); put("branchPolarity",branch.getYinYang().toString())
                put("tenGod",master.getTenStar(stem).toString()); put("nayin",cycle.getSound().toString()); put("xun",cycle.getTen().toString())
                put("void",cycle.getExtraEarthBranches().joinToString(" ")); put("dayMasterTerrain",master.getTerrain(branch).toString())
                put("selfTerrain",stem.getTerrain(branch).toString())
                put("hidden",buildJsonArray { branch.getHideHeavenStems().forEach { hidden -> add(buildJsonObject {
                    put("stem",hidden.heavenStem.toString()); put("type",hidden.type.name); put("element",hidden.heavenStem.getElement().toString())
                    put("tenGod",master.getTenStar(hidden.heavenStem).toString())
                }) } })
            }
            buildJsonObject {
                put("engine","Tyme 1.5.2"); put("basis","固定 UTC+08 民用时；公历；无真太阳时修正；立春定年、节定月")
                put("dayBoundary",input.getValue("dayBoundary")); put("dayMaster",master.toString()); put("lunar",hour.toString())
                put("pillars",JsonArray(pillars.mapIndexed { i,p -> pillar(p,listOf("年柱","月柱","日柱","时柱")[i]) }))
                fun counts(items: List<String>)=buildJsonObject { items.groupingBy { it }.eachCount().forEach { (k,v)->put(k,v) } }
                put("elements",buildJsonObject {
                    put("明干",counts(pillars.map { it.getHeavenStem().getElement().toString() }))
                    put("地支本气",counts(pillars.map { it.getEarthBranch().getElement().toString() }))
                    put("藏干项数",counts(pillars.flatMap { it.getEarthBranch().getHideHeavenStems() }.map { it.heavenStem.getElement().toString() }))
                })
                put("auxiliary",buildJsonObject {
                    put("胎元",chart.getFetalOrigin().toString()); put("胎息",chart.getFetalBreath().toString())
                    put("命宫",chart.getOwnSign().toString()); put("身宫",chart.getBodySign().toString())
                })
                val count=input.getValue("decadeCount").jsonPrimitive.int
                if(count>0) {
                    val limit=ChildLimit.fromSolarTime(solar,if(input.getValue("gender").jsonPrimitive.content=="man") Gender.MAN else Gender.WOMAN)
                    put("onset",buildJsonObject {
                        put("method","DefaultChildLimitProvider；秒级折算；传统虚岁范围，不是周岁")
                        put("forward",limit.isForward()); put("timeUtc08",limit.getEndTime().toString())
                        put("year",limit.getYearCount()); put("month",limit.getMonthCount()); put("day",limit.getDayCount())
                        put("hour",limit.getHourCount()); put("minute",limit.getMinuteCount())
                    })
                    put("decades",buildJsonArray { repeat(count) { i ->
                        val fortune=limit.getStartDecadeFortune().next(i)
                        add(buildJsonObject { put("value",fortune.getSixtyCycle().toString()); put("startAge",fortune.getStartAge()); put("endAge",fortune.getEndAge())
                            put("startYear",fortune.getStartSixtyCycleYear().year); put("endYear",fortune.getEndSixtyCycleYear().year) })
                    } })
                }
                if(input.containsKey("annualStart")) put("annual",buildJsonArray {
                    repeat(input.getValue("annualCount").jsonPrimitive.int) { i ->
                        val year=input.getValue("annualStart").jsonPrimitive.int+i
                        add(buildJsonObject { put("year",year); put("value",SixtyCycleYear.fromYear(year).getSixtyCycle().toString()) })
                    }
                })
            }
        } finally { LunarHour.provider=previousPillars; ChildLimit.provider=previousOnset }
    }
}
