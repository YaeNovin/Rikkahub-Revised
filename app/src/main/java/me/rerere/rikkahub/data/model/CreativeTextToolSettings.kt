package me.rerere.rikkahub.data.model

import kotlinx.serialization.Serializable

/** Defaults preserve the availability of the previously unconditional tool. */
@Serializable
data class CreativeTextToolSettings(
    val langgen: Boolean = true,
    val tracery: Boolean = true,
    val lexicon: Boolean = true,
) {
    fun enabledLibraries(): Set<String> = buildSet {
        if (langgen) add("langgen")
        if (tracery) add("tracery")
        if (lexicon) add("lexicon")
    }
}
