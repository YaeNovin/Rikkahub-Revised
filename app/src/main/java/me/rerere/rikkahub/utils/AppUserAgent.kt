package me.rerere.rikkahub.utils

import okhttp3.Request

internal fun revisedUserAgent(version: String): String = "Rikkahub-Revised/$version"

/** Explicit provider headers retain precedence. */
internal fun Request.withDefaultRevisedUserAgent(version: String): Request =
    if (header("User-Agent") == null) newBuilder().header("User-Agent", revisedUserAgent(version)).build() else this
