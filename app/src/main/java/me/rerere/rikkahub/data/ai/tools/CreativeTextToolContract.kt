package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema

internal val CREATIVE_TEXT_LIBRARY_IDS = setOf("langgen", "tracery", "lexicon")
internal const val CREATIVE_TEXT_TOOL_DESCRIPTION = "Generate offline fictional names, words or stories with enabled libraries. Query get_entertainment_capabilities for each library's JSON parameters. Results persist in chat; this is not factual translation or etymology."
internal fun creativeTextLibraryDescription(library: String): String = when (library) {
    "langgen" -> "Build a seeded fictional language and generate words, names or short phrases. Use it for consistent invented names, not translation. Continue with the same seed and ordered operation history."
    "tracery" -> "Expand a bounded text grammar into names, story prompts, poems or short passages. Supports choices, scoped variables and documented English modifiers; use literal_symbols to combine existing names without interpreting them as grammar."
    "lexicon" -> "Generate culturally themed fictional character and place names, or meaning-labelled vocabulary shared within a world. The world seed and culture fix vocabulary; stable entity_ids reproduce names independently of generation order."
    else -> error("Unknown creative text library")
}
private val commonParameters = setOf("engine", "seed", "purpose", "count", "presentation")
private val libraryParameters = mapOf(
    "langgen" to setOf("mode", "keys", "history"),
    "tracery" to setOf("grammar", "start", "literal_symbols"),
    "lexicon" to setOf("culture", "kind", "entity_ids", "meanings", "glosses"),
)

internal fun creativeTextParameters(libraries: Set<String>): InputSchema.Obj {
    require(libraries.isNotEmpty() && libraries.all { it in CREATIVE_TEXT_LIBRARY_IDS })
    val fields = buildJsonObject {
        fun field(name: String, type: String, description: String) { put(name, buildJsonObject { put("type", type); put("description", description) }) }
        put("seed", buildJsonObject { put("type", "string"); put("minLength", 1); put("maxLength", 128); put("description", "Required printable reproducible seed; new seed starts a new language/batch.") })
        put("purpose", buildJsonObject { put("type", "string"); put("minLength", 1); put("maxLength", 80); put("description", "Required short noun phrase describing the selection, e.g. 小镇名称.") })
        put("culture", buildJsonObject { put("type", "string"); put("enum", JsonArray(listOf("dwarvish", "elvish", "orcish", "halfling", "draconic").map(::JsonPrimitive))); put("default", "elvish"); put("description", "lexicon only; given and surname share one culture.") })
        put("kind", buildJsonObject { put("type", "string"); put("enum", JsonArray(listOf("given", "surname", "full", "word", "settlement", "mountain", "river", "forest").map(::JsonPrimitive))); put("default", "given"); put("description", "lexicon only; unsupported culture/kind combinations return an error without substitution.") })
        put("entity_ids", buildJsonObject { put("type", "array"); put("items", buildJsonObject { put("type", "string"); put("description", "A unique stable person/place identifier within this batch; at most 64 printable characters.") }); put("description", "lexicon only: count distinct stable entity identifiers, <=64 chars each. Defaults candidate:0 etc. Use new identifiers to get a new batch in the same world; same seed/culture/id repeats exactly.") })
        put("meanings", buildJsonObject { put("type", "array"); put("items", buildJsonObject { put("type", "string"); put("description", "A supported vocabulary meaning id such as river, stone or moon; not free text to translate.") }); put("description", "lexicon kind=word only: count meaning ids, e.g. river, stone, moon. Unknown meaning ids return an error.") })
        field("glosses", "object", "lexicon only: optional explicit meaning-id -> translated label overrides, <=32. The shipped release otherwise uses English labels; no automatic Chinese translation or dialect API.")
        put("presentation", buildJsonObject { put("type", "string"); put("enum", buildJsonArray { add("candidates"); add("markdown") }); put("description", "candidates: literal clickable names/words, default for langgen. markdown: native Markdown/GFM text inside a fold, default for Tracery; preserves emphasis, lists, tables, math and Ruby. Does not make the entire story clickable.") })
        put("count", buildJsonObject { put("type", "integer"); put("minimum", 1); put("maximum", 8); put("default", 3); put("description", "Optional batch size") })
        put("mode", buildJsonObject { put("type", "string"); put("default", "word"); put("enum", buildJsonArray { add("word"); add("phrase") }); put("description", "langgen only: word generates one invented word; phrase combines words into a short phrase. Default word.") })
        put("keys", buildJsonObject { put("type", "array"); put("items", buildJsonObject { put("type", "string"); put("description", "A printable word/phrase meaning key or identifier, at most 64 characters; of and the are reserved.") }); put("description", "langgen meanings/identifiers, one per output; optional. Not translations. Keys of/the are reserved.") })
        put("history", buildJsonObject { put("type", "array"); put("items", buildJsonObject {
            put("type", "object"); put("description", "One previously returned operation, replayed in original order to restore language and random state."); put("properties", buildJsonObject {
                put("mode", buildJsonObject { put("type", "string"); put("enum", buildJsonArray { add("word"); add("phrase") }); put("description", "Copy the prior operation's word or phrase mode unchanged.") })
                put("key", buildJsonObject { put("type", "string"); put("description", "Copy the prior operation's meaning key unchanged; do not reorder or invent history entries.") })
            }); put("required", buildJsonArray { add("mode"); add("key") }); put("additionalProperties", false)
        }); put("description", "langgen only: copy operations from prior result, in order, <=128 total including new items") })
        field("grammar", "object", "tracery only: JSON symbol -> string or nonempty string array; origin required unless start provided. Max 128 symbols, 64 choices/symbol, 512 rules, 4096 chars/rule, 32768 source chars. #symbol#, #[hero:#name#]story#, [name:value], [name:POP]; modifiers capitalize/capitalizeAll/a/s/ed. No JS or author functions. Total generated text <=8192 chars.")
        field("start", "string", "tracery only, optional start symbol, default origin")
        field("literal_symbols", "object", "tracery only: optional new symbol -> 1..8 literal strings (<=120 chars); safely inject earlier names without interpreting #, brackets or backslashes")

        put("engine", buildJsonObject {
            put("type", "string")
            put("enum", buildJsonArray { CREATIVE_TEXT_LIBRARY_IDS.filter { it in libraries }.forEach(::add) })
            put("description", "Select one of the libraries enabled by this assistant.")
        })
    }
    val allowed = commonParameters + libraries.flatMap { libraryParameters.getValue(it) }
    // The provider schema and the discovery contract share these exact fields.
    val required = listOf("engine", "seed", "purpose") + if (libraries == setOf("tracery")) listOf("grammar") else emptyList()
    return InputSchema.Obj(JsonObject(fields.filterKeys { it in allowed }), required)
}

internal fun creativeTextToolManifest(libraries: Set<String>, includeParameters: Boolean = true): JsonObject = buildJsonObject {
    put("tool", GENERATE_TEXT_TOOL_NAME)
    put("description", CREATIVE_TEXT_TOOL_DESCRIPTION)
    put("libraries", buildJsonObject {
        CREATIVE_TEXT_LIBRARY_IDS.filter { it in libraries }.forEach { library ->
            val schema = creativeTextParameters(setOf(library))
            val required = schema.required.orEmpty()
            put(library, buildJsonObject {
                put("description", creativeTextLibraryDescription(library))
                put("version", when (library) {
                    "langgen" -> "0.7.1"
                    "tracery" -> "2.8.4"
                    else -> "language-0.3.0/fantasy-0.4.0+rikkahub-lexicon-1"
                })
                put("parameters", if (includeParameters) buildJsonObject {
                    put("type", "object")
                    put("description", "Flat execution arguments for the $library library; engine must be $library.")
                    put("properties", schema.properties)
                    put("required", JsonArray(required.map(::JsonPrimitive)))
                    put("additionalProperties", false)
                } else buildJsonObject {
                    put("description", "Parameter names for $library; query get_entertainment_capabilities with library=$library for full field descriptions and constraints.")
                    put("required", JsonArray(required.map(::JsonPrimitive)))
                    put("optional", JsonArray(schema.properties.keys.filterNot { it in required }.map(::JsonPrimitive)))
                })
            })
        }
    })
    put("other", buildJsonObject {
        put("contract_version", 1)
        put("snapshot_scope", "current_request")
        put("discovery_tool", ENTERTAINMENT_CAPABILITIES_TOOL_NAME)
        put("offline", true)
        put("request_format", "Flat JSON object using the selected library's parameter schema; do not nest execution arguments under libraries.")
        put("defaults", buildJsonObject {
            put("count", 3)
            if ("langgen" in libraries) put("langgen_mode", "word")
            if ("lexicon" in libraries) { put("lexicon_culture", "elvish"); put("lexicon_kind", "given") }
            if ("tracery" in libraries) put("tracery_presentation", "markdown")
            if (libraries.any { it != "tracery" }) put("other_presentation", "candidates")
        })
        put("conditional_requirements", buildJsonObject {
            if ("lexicon" in libraries) put("lexicon", "kind=word requires count meaning ids; other kinds must omit meanings. entity_ids length equals count and entries are distinct. glosses change labels only.")
            if ("langgen" in libraries) put("langgen", "Continue with the same seed AND ordered history; history plus new operations cannot exceed 128.")
            if ("tracery" in libraries) put("tracery", "grammar is required. literal_symbols insert existing literal words; do not shadow grammar symbols. No author JavaScript or callbacks.")
        })
        put("limits", buildJsonObject { put("max_count", 8); put("max_output_chars", 8192); put("max_tool_result_chars", 28 * 1024) })
        put("disabled_library_policy", "Return an error; never substitute a different library.")
        put("presentation", buildJsonObject {
            put("candidate_format", "details[data-rikka-candidates=1][data-purpose] + [label](#rk-candidate)")
            put("candidate_action", "tap_sends_user_message")
            put("guidance", CANDIDATE_FORMAT_GUIDANCE)
        })
    })
}
