package me.rerere.rikkahub.data.model

import kotlinx.serialization.Serializable

@Serializable
data class EntertainmentToolSettings(
    val astrology: Boolean = true,
    val bazi: Boolean = true,
    val zodiacDaily: Boolean = true,
) {
    fun enabledKinds(): Set<String> = buildSet {
        if(astrology) add("astrology")
        if(bazi) add("bazi")
        if(zodiacDaily) add("zodiac_daily")
    }
}
