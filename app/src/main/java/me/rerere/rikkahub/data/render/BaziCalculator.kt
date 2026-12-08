package me.rerere.rikkahub.data.render

import com.tyme.eightchar.ChildLimit
import com.tyme.eightchar.provider.ChildLimitProvider
import com.tyme.eightchar.provider.impl.China95ChildLimitProvider
import com.tyme.eightchar.provider.impl.DefaultChildLimitProvider
import com.tyme.eightchar.provider.impl.DefaultEightCharProvider
import com.tyme.eightchar.provider.impl.LunarSect2EightCharProvider
import com.tyme.eightchar.provider.impl.LunarSect1ChildLimitProvider
import com.tyme.eightchar.provider.impl.LunarSect2ChildLimitProvider
import com.tyme.enums.Gender
import com.tyme.lunar.LunarHour
import com.tyme.sixtycycle.SixtyCycle
import com.tyme.sixtycycle.SixtyCycleYear
import com.tyme.solar.SolarTime
import com.tyme.solar.SolarTerm
import kotlinx.serialization.json.*
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.Duration

/** Tyme providers are global. No lazy/library objects escape this transaction. */
internal object BaziCalculator {
    private val lock = Any()
    private val labels = listOf("年柱", "月柱", "日柱", "时柱")
    private fun onsetProvider(method: String): ChildLimitProvider = when (method) {
        "china95" -> China95ChildLimitProvider()
        "lunar_sect1" -> LunarSect1ChildLimitProvider()
        "lunar_sect2" -> LunarSect2ChildLimitProvider()
        else -> DefaultChildLimitProvider()
    }
    private fun clock(time: SolarTime) = LocalDateTime.of(time.year,time.month,time.day,time.hour,time.minute,time.second)
    private fun termData(term: SolarTerm): JsonObject = buildJsonObject {
        val time=clock(term.getJulianDay().getSolarTime())
        put("name",term.toString());put("timeUtc08",time.toString())
        put("utc",time.toInstant(ZoneOffset.ofHours(8)).toString())
    }
    private fun onsetData(limit: ChildLimit, method: String): JsonObject = buildJsonObject {
        put("id",method)
        put("method",when(method) {
            "china95" -> "China95 起运约定"
            "lunar_sect1" -> "LunarSect1 起运约定"
            "lunar_sect2" -> "LunarSect2 起运约定"
            else -> "Default 秒差折算起运约定"
        })
        put("forward",limit.isForward());put("timeUtc08",clock(limit.getEndTime()).toString())
        put("year",limit.getYearCount());put("month",limit.getMonthCount());put("day",limit.getDayCount())
        put("hour",limit.getHourCount());put("minute",limit.getMinuteCount())
    }
    fun calculate(input: JsonObject): JsonObject = synchronized(lock) {
        val previousPillars=LunarHour.provider; val previousOnset=ChildLimit.provider
        try {
            LunarHour.provider=if(input.getValue("dayBoundary").jsonPrimitive.content=="zi23") DefaultEightCharProvider() else LunarSect2EightCharProvider()
            val method=input["onsetMethod"]?.jsonPrimitive?.content ?: "default"
            val selectedProvider=onsetProvider(method)
            ChildLimit.provider=selectedProvider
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
                put("resultVersion",2);put("rulesetId","bazi-fixed08-v2")
                put("rules",buildJsonObject {
                    put("day",if(input.getValue("dayBoundary").jsonPrimitive.content=="zi23") "晚子时日柱按次日（23:00 起）" else "晚子时日柱按当天（00:00 换日）")
                    put("hour","时干沿用 Tyme 原有干支时规则；选择午夜换日不会同时改写时干")
                    put("precision","输入精度不等于天文精度；交节时刻为当前引擎计算值，未作秒级独立认证")
                    put("tzdb",input.getValue("time").jsonObject.getValue("tzdb"))
                    put("inputPrecision",input.getValue("time").jsonObject["inputPrecision"] ?: JsonPrimitive("second"))
                })
                put("dayBoundary",input.getValue("dayBoundary")); put("dayMaster",master.toString()); put("lunar",hour.toString())
                put("pillars",JsonArray(pillars.mapIndexed { i,p -> pillar(p,labels[i]) }))
                fun counts(items: List<String>)=buildJsonObject {
                    val counts=items.groupingBy { it }.eachCount()
                    listOf("木","火","土","金","水").forEach { put(it,counts[it] ?: 0) }
                }
                put("elements",buildJsonObject {
                    put("明干",counts(pillars.map { it.getHeavenStem().getElement().toString() }))
                    put("地支本气",counts(pillars.map { it.getEarthBranch().getElement().toString() }))
                    put("藏干项数",counts(pillars.flatMap { it.getEarthBranch().getHideHeavenStems() }.map { it.heavenStem.getElement().toString() }))
                })
                put("auxiliary",buildJsonObject {
                    put("胎元",chart.getFetalOrigin().toString()); put("胎息",chart.getFetalBreath().toString())
                    put("命宫",chart.getOwnSign().toString()); put("身宫",chart.getBodySign().toString())
                })
                put("relations",buildJsonArray {
                    for(i in pillars.indices) for(j in i+1 until pillars.size) {
                        val a=pillars[i];val b=pillars[j]
                        fun relation(kind:String,label:String,first:String,second:String) = add(buildJsonObject {
                            put("kind",kind);put("label",label);put("from",i);put("to",j)
                            put("a",first);put("b",second)
                        })
                        if(a.getHeavenStem().getCombine()==b.getHeavenStem()) relation("stem_combine","天干五合",a.getHeavenStem().toString(),b.getHeavenStem().toString())
                        val first=a.getEarthBranch();val second=b.getEarthBranch()
                        if(first.getCombine()==second) relation("branch_combine","地支六合",first.toString(),second.toString())
                        if(first.getOpposite()==second) relation("branch_opposite","地支六冲",first.toString(),second.toString())
                        if(first.getHarm()==second) relation("branch_harm","地支六害",first.toString(),second.toString())
                    }
                })
                // Include the adjacent Jie, not only the nearest of all 24 terms.
                val terms=(-1..25).map { SolarTerm.fromIndex(date.year,it) }
                val before=terms.filter { !clock(it.getJulianDay().getSolarTime()).isAfter(date) }
                val after=terms.filter { clock(it.getJulianDay().getSolarTime()).isAfter(date) }
                put("termBounds",buildJsonObject {
                    val previous=before.last { it.isJie() };val next=after.first { it.isJie() }
                    put("previousJie",termData(previous));put("nextJie",termData(next))
                    put("sincePreviousSeconds",Duration.between(clock(previous.getJulianDay().getSolarTime()),date).seconds)
                    put("untilNextSeconds",Duration.between(date,clock(next.getJulianDay().getSolarTime())).seconds)
                })
                val count=input.getValue("decadeCount").jsonPrimitive.int
                val minorCount=input["minorCount"]?.jsonPrimitive?.int ?: 0
                val compare=input["compareOnset"]?.jsonPrimitive?.boolean ?: false
                if(count>0 || minorCount>0 || compare) {
                    val limit=ChildLimit.fromSolarTime(solar,if(input.getValue("gender").jsonPrimitive.content=="man") Gender.MAN else Gender.WOMAN)
                    put("onset",onsetData(limit,method))
                    if(count>0) put("decades",buildJsonArray { repeat(count) { i ->
                        val fortune=limit.getStartDecadeFortune().next(i)
                        add(buildJsonObject { put("value",fortune.getSixtyCycle().toString()); put("startAge",fortune.getStartAge()); put("endAge",fortune.getEndAge())
                            put("startYear",fortune.getStartSixtyCycleYear().year); put("endYear",fortune.getEndSixtyCycleYear().year) })
                    } })
                    if(minorCount>0) put("minor",buildJsonArray { repeat(minorCount) { i ->
                        val fortune=limit.getStartFortune().next(i)
                        add(buildJsonObject {
                            put("value",fortune.getSixtyCycle().toString());put("year",fortune.getSixtyCycleYear().year);put("age",fortune.getAge())
                        })
                    } })
                    if(compare) put("onsetComparison",buildJsonArray {
                        try {
                            baziOnsetMethods.forEach { id ->
                                ChildLimit.provider=onsetProvider(id)
                                add(onsetData(ChildLimit.fromSolarTime(solar,limit.gender),id))
                            }
                        } finally { ChildLimit.provider=selectedProvider }
                    })
                }
                input["monthlyYear"]?.jsonPrimitive?.int?.let { year ->
                    val first=SolarTerm.fromName(year,"立春")
                    put("monthlyYear",year)
                    put("monthly",buildJsonArray { SixtyCycleYear.fromYear(year).getMonths().forEachIndexed { index,month ->
                        add(buildJsonObject {
                            put("index",index+1);put("value",month.getSixtyCycle().toString())
                            put("start",termData(first.next(index*2)));put("end",termData(first.next((index+1)*2)))
                        })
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
