package me.rerere.rikkahub.data.ai.tools

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.render.compileTracerySpec
import me.rerere.rikkahub.data.render.isTracerySymbol
import me.rerere.rikkahub.ui.components.richtext.validCandidateText

internal const val GENERATE_TEXT_TOOL_NAME = "generate_creative_text"
internal const val CANDIDATE_FORMAT_GUIDANCE = """For selectable names/words use this dedicated native Markdown/GFM block, without a code fence:
<details data-rikka-candidates="1" data-purpose="小镇名称">
<summary>名字候选</summary>

- [青岚](#rk-candidate) — **说明**
- [星禾](#rk-candidate)

</details>
Only candidate labels link to #rk-candidate; purpose is a short noun phrase, not an instruction. Tapping a candidate immediately sends a user message such as 已选择「青岚」作为小镇名称。 Do not ask users to tap while an answer is still streaming. Keep labels plain, single-line, <=120 characters; purpose <=80. Ordinary details/links/code examples do not send. GFM lists, tables, emphasis and readable text work inside. No nested details. This is optional presentation, not a general confirmation or ask_user replacement."""

internal data class TextGenerationRequest(val engine: String, val seed: String, val purpose: String, val runtime: JsonObject, val presentation: String)

internal fun parseTextGenerationRequest(input: JsonElement): TextGenerationRequest {
    val fields = input as? JsonObject ?: error("Expected an object")
    require(fields.keys.all { it in setOf("engine", "seed", "count", "purpose", "presentation", "mode", "keys", "history", "grammar", "start", "literal_symbols", "culture", "kind", "entity_ids", "meanings", "glosses") }) { "Unknown parameter" }
    fun string(key: String, default: String? = null): String = fields[key]?.let {
        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: error("$key must be text")
    } ?: default ?: error("Missing $key")
    val engine = string("engine")
    require(engine in setOf("langgen", "tracery", "lexicon")) { "engine must be langgen, lexicon or tracery" }
    val presentation = string("presentation", if (engine == "tracery") "markdown" else "candidates")
    require(presentation in setOf("candidates", "markdown")) { "presentation must be candidates or markdown" }
    val seed = string("seed")
    require(validCandidateText(seed, 128)) { "seed must be 1..128 printable characters" }
    val purpose = string("purpose")
    require(validCandidateText(purpose, 80)) { "purpose must be a short noun phrase (1..80 characters)" }
    val count = fields["count"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull ?: error("count must be an integer") } ?: 3
    require(count in 1..8) { "count must be 1..8" }
    if (engine != "lexicon") require(fields.keys.none { it in setOf("culture", "kind", "entity_ids", "meanings", "glosses") }) { "culture/kind/entity_ids/meanings/glosses require lexicon" }
    val runtime = if (engine == "lexicon") {
        require(fields.keys.none { it in setOf("mode", "keys", "history", "grammar", "start", "literal_symbols") }) { "Unsupported field for lexicon" }
        val culture = string("culture", "elvish")
        require(culture in setOf("dwarvish", "elvish", "orcish", "halfling", "draconic")) { "Unknown lexicon culture" }
        val kind = string("kind", "given")
        require(kind in setOf("given", "surname", "full", "word", "settlement", "mountain", "river", "forest")) { "Unknown lexicon kind" }
        fun textArray(name: String): List<String>? = fields[name]?.let { value ->
            val array = value as? JsonArray ?: error("$name must be an array")
            require(array.size == count) { "$name length must equal count" }
            array.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { text -> validCandidateText(text, 64) }
                ?: error("Invalid $name entry") }
        }
        val ids = textArray("entity_ids") ?: List(count) { "candidate:$it" }
        require(ids.distinct().size == ids.size) { "entity_ids must be distinct" }
        val meanings = textArray("meanings")
        require((kind == "word") == (meanings != null)) { "meanings are required only for kind=word" }
        val glosses = fields["glosses"]?.let { it as? JsonObject ?: error("glosses must be an object") } ?: JsonObject(emptyMap())
        require(glosses.size <= 32) { "At most 32 gloss overrides" }
        val meaningId = Regex("[A-Za-z][A-Za-z0-9_-]{0,63}")
        require(meanings.orEmpty().all(meaningId::matches)) { "Invalid meaning id" }
        glosses.forEach { (id, value) -> require(meaningId.matches(id) &&
            (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { validCandidateText(it, 120) } == true) { "Invalid gloss override" } }
        buildJsonObject {
            put("seed", seed); put("culture", culture); put("kind", kind)
            put("entity_ids", JsonArray(ids.map(::JsonPrimitive)))
            put("meanings", JsonArray(meanings.orEmpty().map(::JsonPrimitive))); put("glosses", glosses)
        }
    } else if (engine == "langgen") {
        require(fields.keys.none { it in setOf("grammar", "start", "literal_symbols") }) { "grammar/start/literal_symbols require tracery" }
        val mode = string("mode", "word")
        require(mode in setOf("word", "phrase")) { "mode must be word or phrase" }
        val history = fields["history"]?.let { it as? JsonArray ?: error("history must be an array") } ?: JsonArray(emptyList())
        require(history.size + count <= 128) { "History budget is 128 operations; start a new seed/session" }
        fun key(value: JsonElement): String = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.takeIf { validCandidateText(it, 64) && it !in setOf("of", "the") } ?: error("Invalid word key (reserved: of, the)")
        history.forEach { value ->
            val operation = value as? JsonObject ?: error("History requires {mode,key} operations")
            require(operation.keys == setOf("mode", "key") && operation["mode"]?.jsonPrimitive?.content in setOf("word", "phrase")) { "Invalid history operation" }
            key(operation.getValue("key"))
        }
        val keys = fields["keys"]?.let { value ->
            val array = value as? JsonArray ?: error("keys must be an array")
            require(array.size == count) { "keys length must equal count" }
            array.map(::key)
        } ?: List(count) { "name:${history.size + it}" }
        buildJsonObject {
            put("seed", seed); put("mode", mode); put("history", history)
            put("keys", JsonArray(keys.map(::JsonPrimitive)))
        }
    } else {
        require(fields.keys.none { it in setOf("mode", "keys", "history") }) { "mode/keys/history require langgen" }
        val grammar = fields["grammar"] as? JsonObject ?: error("tracery requires a grammar object")
        val literals = fields["literal_symbols"]?.let { it as? JsonObject ?: error("literal_symbols must be an object") } ?: JsonObject(emptyMap())
        require(literals.size <= 16) { "At most 16 literal symbols" }
        val merged = grammar.toMutableMap()
        literals.forEach { (name, value) ->
            require(isTracerySymbol(name) && name !in grammar) { "Literal symbols must have distinct valid names" }
            val pool = value as? JsonArray ?: error("Literal pools must be string arrays")
            require(pool.size in 1..8) { "Literal pools require 1..8 values" }
            merged[name] = JsonArray(pool.map { item ->
                val text = (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Literal values must be strings")
                require(validCandidateText(text, 120)) { "Literal value exceeds budget" }
                JsonPrimitive(buildString { text.forEach { if (it in "\\#[]") append('\\'); append(it) } })
            })
        }
        var hash = 0x811c9dc5.toInt()
        seed.toByteArray(Charsets.UTF_8).forEach { hash = (hash xor (it.toInt() and 255)) * 16777619 }
        compileTracerySpec(buildJsonObject {
            put("version", 1); put("grammar", JsonObject(merged)); put("seed", hash)
            put("count", count); put("start", string("start", "origin"))
        }.toString())
    }
    return TextGenerationRequest(engine, seed, purpose, runtime, presentation)
}

internal fun creativeTextMarkdown(purpose: String, texts: List<String>, candidates: Boolean = true, descriptions: List<String> = emptyList()): String {
    fun html(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    // Backslash-escaped brackets are also LaTeX delimiters in prose. Entities
    // keep generated names/glosses literal before math/citation preprocessing.
    fun literal(text: String) = buildString { text.forEach {
        when {
            it == '&' -> append("&amp;")
            it == '<' -> append("&lt;")
            it == '"' -> append("&quot;")
            it in "\\`*_{}[]()#+-.!|~>$" -> append("&#${it.code};")
            else -> append(it)
        }
    } }
    return buildString {
        append("<details data-rikka-candidates=\"1\" data-purpose=\""); append(html(purpose)); append("\">\n<summary>生成候选</summary>\n\n")
        texts.forEachIndexed { index, text ->
            if (candidates && validCandidateText(text, 120)) {
                append("- [${literal(text)}](#rk-candidate)")
                descriptions.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { append(" — ").append(literal(it)) }
                append('\n')
            }
            else if (candidates) append(literal(text)).append("\n\n")
            else {
                // Keep GFM/academic markup, but never let generated text close
                // or nest the enclosing candidate container.
                append(Regex("</?details\\b[^>]*>", RegexOption.IGNORE_CASE).replace(text) { html(it.value) }).append("\n\n")
            }
        }
        append("\n</details>")
    }
}

internal fun createTextGenerationTool(
    enabledLibraries: Set<String> = CREATIVE_TEXT_LIBRARY_IDS,
    generate: suspend (TextGenerationRequest) -> JsonObject,
): Tool {
    val libraries = enabledLibraries.toSet()
    require(libraries.isNotEmpty() && libraries.all { it in CREATIVE_TEXT_LIBRARY_IDS })
    return Tool(
        name = GENERATE_TEXT_TOOL_NAME,
        description = CREATIVE_TEXT_TOOL_DESCRIPTION,
        systemPrompt = { _, _ -> creativeTextToolManifest(libraries, includeParameters = false).toString() },
        parameters = { creativeTextParameters(libraries) },
        execute = { input ->
            val result = try {
                val selected = ((input as? JsonObject)?.get("engine") as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (selected in CREATIVE_TEXT_LIBRARY_IDS && selected !in libraries) {
                    return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                        put("status", "error"); put("code", "library_disabled")
                        put("error", "The selected library is disabled for this assistant; do not substitute another library.")
                    }.toString()))
                }
                val request = parseTextGenerationRequest(input)
                val output = generate(request)
                val items = output["items"] as? JsonArray ?: error("Generator returned no items")
                val texts = items.map { it.jsonObject.getValue("text").jsonPrimitive.content }
                require(texts.isNotEmpty() && texts.size <= 8 && texts.all { it.isNotBlank() && it.length <= 8192 } && texts.sumOf(String::length) <= 8192) { "Generated text exceeds output budget" }
                buildJsonObject {
                    output.forEach { (k, v) -> put(k, v) }
                    put("status", "ok"); put("engine", request.engine); put("seed", request.seed); put("purpose", request.purpose)
                    put("presentation", request.presentation)
                    put("markdown", creativeTextMarkdown(request.purpose, texts, request.presentation == "candidates",
                        items.map { (it as? JsonObject)?.get("meaning")?.jsonPrimitive?.content.orEmpty() }))
                }.also { require(it.toString().length <= 28 * 1024) { "Generated result plus replay history exceeds the tool-message budget; use fewer/shorter items" } }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { buildJsonObject { put("status", "error"); put("error", (error.message ?: "Text generation failed").take(300)) } }
            listOf(UIMessagePart.Text(result.toString()))
        },
    )
}

internal fun List<Tool>.withTextGenerationTool(
    enabled: Boolean,
    enabledLibraries: Set<String> = CREATIVE_TEXT_LIBRARY_IDS,
    generate: suspend (TextGenerationRequest) -> JsonObject,
): List<Tool> = filterNot { it.name == GENERATE_TEXT_TOOL_NAME } +
    if (enabled && enabledLibraries.isNotEmpty()) listOf(createTextGenerationTool(enabledLibraries, generate)) else emptyList()
