package me.rerere.rikkahub.data.render

import kotlinx.serialization.json.*

internal const val MAX_TRACERY_SOURCE_CHARS = 32768
internal val traceryAliases = setOf("tracery", "tracery-grammar", "tracery_grammar", "tracery-grammer")
internal val traceryReservedNames = setOf("__proto__", "prototype", "constructor", "hasOwnProperty", "toString", "valueOf",
    "isPrototypeOf", "propertyIsEnumerable", "toLocaleString", "__defineGetter__", "__defineSetter__", "__lookupGetter__", "__lookupSetter__")
internal fun isTracerySymbol(value: String): Boolean = Regex("[\\p{L}_][\\p{L}\\p{N}_-]{0,47}").matches(value) && value !in traceryReservedNames

/** Structural validation only. The real engine validates grammar semantics in a bounded Worker. */
internal fun compileTracerySpec(source: String): JsonObject {
    require(source.length <= MAX_TRACERY_SOURCE_CHARS) { "Tracery JSON 最多 32768 字符" }
    var depth=0; var quoted=false; var escaped=false
    for (c in source) {
        if (quoted) { if (escaped) escaped=false else if (c=='\\') escaped=true else if (c=='"') quoted=false }
        else when (c) { '"' -> quoted=true; '{','[' -> require(++depth<=12) { "Tracery JSON 嵌套超过 12 层" }; '}',']' -> depth-- }
    }
    val input=Json.parseToJsonElement(source) as? JsonObject ?: error("Tracery 需要 JSON 对象，不能填写 JavaScript")
    val wrapped=input["grammar"] is JsonObject
    if (wrapped) {
        input.keysOnly("version","title","grammar","start","seed","count")
        require(input.integer("version",0,0,1)==1) { "Tracery 包装格式需要 version:1" }
    }
    val grammar=if (wrapped) input.getValue("grammar").jsonObject else input
    require(grammar.size in 1..128) { "Tracery 需要 1–128 个符号" }
    var ruleCount=0
    val canonical=buildJsonObject {
        for ((key,value) in grammar) {
            require(isTracerySymbol(key)) { "符号 $key 需要 1–48 个字母、数字、下划线或连字符；保留名称不可用" }
            val choices=when (value) { is JsonArray -> value; is JsonPrimitive -> JsonArray(listOf(value)); else -> error("$key 需要文字或文字数组") }
            require(choices.size in 1..64) { "$key 需要 1–64 条候选规则" }
            put(key,JsonArray(choices.map { item ->
                require(++ruleCount<=512) { "Tracery 候选规则总数超过 512" }
                val text=(item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("$key 的规则必须为文字")
                require(text.length<=4096) { "$key 单条规则超过 4096 字符" }
                require(text.none { it.code<32 && it !in "\n\r\t" }) { "$key 含无效控制字符" }
                validateTraceryDelimiters(text)
                JsonPrimitive(text)
            }))
        }
    }
    val start=if (wrapped) input.text("start","origin",48) else "origin"
    require(isTracerySymbol(start)&&start in canonical) { "起始符号 $start 未定义" }
    return buildJsonObject {
        put("version",1);put("kind","tracery");put("title",if (wrapped) input.text("title","文字万花筒",120) else "文字万花筒")
        put("start",start);put("seed",if (wrapped) input.integer("seed",42,Int.MIN_VALUE,Int.MAX_VALUE) else 42)
        put("count",if (wrapped) input.integer("count",3,1,8) else 3);put("grammar",canonical)
    }
}

private fun validateTraceryDelimiters(rule: String) {
    var brackets=0;var tag=false;var escaped=false
    for (c in rule) {
        if (escaped) { escaped=false;continue }
        when (c) {
            '\\' -> escaped=true
            '[' -> require(++brackets<=12) { "Tracery 动作嵌套超过 12 层" }
            ']' -> require(--brackets>=0) { "Tracery 有多余的 ]" }
            '#' -> if (brackets==0) tag=!tag
        }
    }
    require(brackets==0&&!tag&&!escaped) { "Tracery 的 #、方括号或转义字符未闭合" }
}

internal const val TRACERY_EXAMPLE = """{"version":1,"title":"林间小故事","seed":42,"count":3,"grammar":{"origin":["#[主角:#名字#]故事#"],"名字":["小满","阿岚","星禾"],"地方":["会唱歌的森林","月光图书馆","云上的茶馆"],"故事":["#主角#来到#地方#，把一段回忆装进了#礼物#。"],"礼物":["玻璃瓶","纸船","贝壳"]}}"""

internal val traceryRendererSpec = RendererSpec("tracery","Tracery playful text","Strict Tracery JSON grammar; offline bounded text generation",
    TRACERY_EXAMPLE,traceryAliases,MAX_TRACERY_SOURCE_CHARS,
    notes="Entertainment / creative-writing aid: names, short stories and playful poems; not a linguistic parser, factual source or model reasoning engine. Uses tracery-grammar 2.8.4 (Kate Compton / v21). Bare JSON maps symbols to strings or nonempty arrays; needs origin. Or {version:1,title?,grammar:{...},start?:origin,seed?:42,count?:3}. seed is a signed 32-bit integer, count 1..8. Max 128 symbols, 64 alternatives per symbol, 512 total rules, 4096 chars/rule, 32768 source chars. Unicode letter/digit/_/- symbol names, max48, reserved JS object names rejected. Use #symbol#, #[hero:#name#]story#, [hero:value] and [hero:POP]; escaping follows Tracery. Parameter-free modifiers: capitalize,capitalizeAll,a,s,ed. No author modifiers, callback/functions, replace(parameters), URLs or scripts; HTML/Markdown output stays literal selectable text. Actual grammar errors are reported by an isolated local Worker. Bounded recursion: call stack<=32, 4096 expansions/batch, 8192 chars/result, 32768 total output, timeout6s; failure never silently truncates. Regenerate changes local seed, reset reproduces the original seed. Results are local previews, not automatically appended to conversation context. Source/preview/fullscreen/PNG use existing renderer controls.")
