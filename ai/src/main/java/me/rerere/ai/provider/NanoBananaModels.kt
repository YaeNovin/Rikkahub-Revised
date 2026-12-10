package me.rerere.ai.provider

import me.rerere.ai.provider.providers.google.GOOGLE_EXTENDED_IMAGE_ASPECT_RATIOS

/** Documented official ids and Lingke catalog aliases; keeps the configured wire id intact. */
private val NANO_BANANA_ID = Regex("(?:gemini-)?(?:nano-)?banana-(2\\.1|3)(?:-token)?")

fun nanoBananaVersion(identifier: String): String? = NANO_BANANA_ID
    .matchEntire(identifier.trim().lowercase().substringAfterLast('/'))?.groupValues?.get(1)

internal fun nanoBananaImageConstraints(version: String, mediaTransport: Boolean = false) = ImageGenerationConstraints(
    supportsGeneration = true,
    supportsEdit = true,
    supportsPartialImages = false,
    maxOutputImages = 1,
    supportsOutputCount = false,
    maxReferenceImages = 14,
    supportedSizes = GOOGLE_EXTENDED_IMAGE_ASPECT_RATIOS,
    supportsCustomSize = false,
    sizeRequestField = "aspect_ratio",
    supportedResolutionValues = if (version == "3") linkedSetOf("1K", "2K", "4K", "8K")
        else linkedSetOf("1K", "2K", "4K"),
    supportedThinkingValues = if (version == "2.1" && mediaTransport) linkedSetOf("minimal", "high")
        else linkedSetOf("minimal", "medium", "high"),
    supportedBackgroundValues = if (version == "3") linkedSetOf("AUTO", "OPAQUE", "TRANSPARENT") else emptySet(),
    supportsTextResponse = !mediaTransport,
    supportsSafetySettings = !mediaTransport,
    supportsWebSearchGrounding = true,
    supportsImageSearchGrounding = !mediaTransport,
)
