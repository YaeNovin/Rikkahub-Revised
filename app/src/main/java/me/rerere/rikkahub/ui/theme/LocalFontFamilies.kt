package me.rerere.rikkahub.ui.theme

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.render.LocalFontRegistry
import me.rerere.rikkahub.data.render.LocalFontStyle
import me.rerere.rikkahub.data.render.LocalFontStyles

/** Only hash assets, not Typeface objects, in the background. No font downloads. */
internal fun verifyLocalFonts(context: Context, scope: CoroutineScope) {
    val assets = context.applicationContext.assets
    scope.launch(Dispatchers.IO) {
        LocalFontStyles.publishVerified(LocalFontRegistry.verifyAssets { assets.open(it) })
    }
}

private val localFamilies = object : LinkedHashMap<LocalFontStyle, FontFamily>(8, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LocalFontStyle, FontFamily>?) = size > 8
}

@Composable
internal fun rememberLocalFontFamilies(
    text: AnnotatedString,
    additionalStyles: Set<LocalFontStyle> = emptySet(),
): Map<LocalFontStyle, FontFamily> {
    val context = LocalContext.current.applicationContext
    val registry by LocalFontStyles.registryUpdates.collectAsState()
    val existing = rememberSymbolFonts()
    val requested = remember(text, registry, additionalStyles) { (text.getStringAnnotations(
        me.rerere.rikkahub.ui.components.richtext.LOCAL_FONT_TAG, 0, text.length
    ).mapNotNull { registry.resolve(it.item) } + additionalStyles.filter { it in registry.available }).distinct() }
    return remember(context, registry, existing.handwriting, requested) {
        requested.mapNotNull { font ->
            val family = if (font == LocalFontStyle.CAVEAT) existing.handwriting else synchronized(localFamilies) {
                localFamilies[font] ?: runCatching {
                    FontFamily((font.weightMin..font.weightMax step 100).map { weight ->
                        Font(path = font.asset, assetManager = context.assets, weight = FontWeight(weight))
                    })
                }.getOrNull()?.also { localFamilies[font] = it }
            }
            family?.let { font to it }
        }.toMap()
    }
}
