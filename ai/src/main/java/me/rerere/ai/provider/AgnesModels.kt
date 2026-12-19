package me.rerere.ai.provider

/** Public text-model specifications from wiki.agnes-ai.com. K/M are kept decimal
 * here so inferred limits never exceed the published abbreviated capacities. */
data class AgnesModelSpec(val contextWindow: Int, val maxOutput: Int, val videoInput: Boolean)

fun resolveAgnesModelSpec(modelId: String): AgnesModelSpec? {
    val id = modelId.substringAfterLast('/').trim().lowercase().replace(Regex("[ _]+"), "-")
    return when {
        Regex("^agnes-3(?:[.-]0)?-flash(?:$|-(?:preview|latest|\\d{8})$)").matches(id) ->
            AgnesModelSpec(512_000, 65_536, true)
        Regex("^agnes-3(?:[.-]0)?-pro(?:$|-(?:preview|latest|\\d{8})$)").matches(id) ->
            AgnesModelSpec(1_000_000, 256_000, true)
        Regex("^agnes-2[.-]5-pro(?:-(?:beta|theta))?$").matches(id) ->
            AgnesModelSpec(1_000_000, 65_536, false)
        else -> null
    }
}

fun Model.agnesModelSpec(): AgnesModelSpec? = resolveAgnesModelSpec(parameterModelId())
