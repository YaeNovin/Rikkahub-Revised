package me.rerere.rikkahub.data.ai.tools

import android.content.Context
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.render.*

internal const val CALCULATE_ENTERTAINMENT_TOOL_NAME="calculate_entertainment"
internal class EntertainmentRuntime(private val context: Context) {
    companion object { private val dispatcher=Dispatchers.Default.limitedParallelism(1) }
    suspend fun calculate(input: JsonObject): JsonObject = withContext(dispatcher) {
        if(input.getValue("kind").jsonPrimitive.content=="bazi") BaziCalculator.calculate(input) else QuickJSContext.create().use { engine ->
            engine.setMemoryLimit(32*1024*1024); engine.setMaxStackSize(1024*1024)
            fun load(path:String)=context.assets.open("html/renderers/"+path).bufferedReader().use { it.readText() }
            engine.evaluate("var window=globalThis;var self=globalThis;")
            if(input.getValue("kind").jsonPrimitive.content=="astrology") engine.evaluate(load("entertainment-v1/astronomy-2.1.19.min.js"))
            else engine.evaluate("(function(){var module={exports:{}};"+load("tracery-v1/tracery-grammar-2.8.4.js")+";globalThis.tracery=module.exports;})()")
            engine.evaluate(load("entertainment-v1/calculate.js"))
            val result=engine.evaluate("JSON.stringify(RikkaEntertainment.calculate(JSON.parse(${JsonPrimitive(input.toString())})))") as? String ?: error("Invalid calculator result")
            Json.parseToJsonElement(result).jsonObject
        }
    }
}

internal fun List<Tool>.withEntertainmentTool(enabled: Boolean, kinds: Set<String>, calculate: suspend (JsonObject)->JsonObject): List<Tool> =
    filterNot { it.name==CALCULATE_ENTERTAINMENT_TOOL_NAME } + if(!enabled || kinds.isEmpty()) emptyList() else listOf(Tool(
        name=CALCULATE_ENTERTAINMENT_TOOL_NAME,
        description="Calculate an offline entertainment chart or seeded daily inspiration with validated time/rules. Query get_entertainment_capabilities or list_renderers for each JSON schema. Does not predict outcomes, fetch a location, infer a birth time, change settings or store personal data. Use the returned source unchanged in the matching Markdown fence to display the chart.",
        parameters={InputSchema.Obj(buildJsonObject {
            put("renderer",buildJsonObject { put("type","string");put("enum",JsonArray(kinds.sorted().map(::JsonPrimitive)));put("description","Enabled calculator: astrology (tropical planets/houses), bazi (traditional pillars/timeline), zodiac_daily (playful writing).") })
            put("source",buildJsonObject { put("type","string");put("description","Strict JSON source for this renderer. Call list_renderers for required time, zone, rule and optional fields. No code fences; max4096 characters. Ask for missing birth information instead of inventing it.") })
        },required=listOf("renderer","source"))},
        execute={input ->
            val payload=try {
                val fields=input as? JsonObject ?: error("Expected object")
                require(fields.keys==setOf("renderer","source")) { "Expected renderer and source only" }
                fun text(key:String)=(fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("$key must be text")
                val kind=text("renderer");require(kind in kinds) { "Calculator disabled or unknown" };val source=text("source")
                val canonical=compileEntertainmentSpec(kind,source)
                buildJsonObject { put("status","calculated");put("renderer",kind);put("source",source);put("input",canonical);put("result",calculate(canonical));put("offline",true) }
            }catch(error:CancellationException){throw error}catch(error:Exception){buildJsonObject { put("status","error");put("error",error.message?:"Calculation failed") }}
            listOf(UIMessagePart.Text(payload.toString()))
        }
    ))
