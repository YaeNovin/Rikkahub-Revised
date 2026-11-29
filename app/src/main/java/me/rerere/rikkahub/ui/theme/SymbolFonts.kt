package me.rerere.rikkahub.ui.theme

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.EmojiSupportMatch
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.text.MetadataRepo
import androidx.emoji2.text.EmojiSpan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal const val SYMBOL_FONT_ASSETS = "html/renderers/fonts/"
internal const val BUNDLED_EMOJI_FONT = SYMBOL_FONT_ASSETS + "NotoColorEmoji-emojicompat.ttf"
private var emojiMetadataReady by mutableStateOf(false)

/** Emoji2 1.7.0 + Noto Emoji 2D 2.057; one background load, no font-provider requests. */
internal fun initializeBundledEmoji(context: Context, scope: CoroutineScope) {
    val assets = context.applicationContext.assets
    val config = object : EmojiCompat.Config(EmojiCompat.MetadataRepoLoader { callback ->
        scope.launch(Dispatchers.IO) {
            try { callback.onLoaded(MetadataRepo.create(assets, BUNDLED_EMOJI_FONT)) }
            catch (error: Exception) {
                Log.w("SymbolFonts", "Bundled emoji font unavailable; using system glyphs", error)
                callback.onFailed(error)
            }
        }
    }) {}
    EmojiCompat.init(config.setReplaceAll(true).setUseAfterUpdatableSystemFonts(true))
        .registerInitCallback(object : EmojiCompat.InitCallback() {
            override fun onInitialized() { emojiMetadataReady = true }
        })
}

internal fun TextStyle.withEmojiStyle(bundled: Boolean): TextStyle = copy(
    platformStyle = PlatformTextStyle(emojiSupportMatch = if (bundled) EmojiSupportMatch.Default else EmojiSupportMatch.None),
)

private fun createHandwritingFont(context: Context): FontFamily = FontFamily(
    (400..700 step 100).map { weight ->
        Font(path = SYMBOL_FONT_ASSETS + "Caveat.ttf", assetManager = context.assets, weight = FontWeight(weight))
    },
)

internal data class SymbolFontFamilies(val math: FontFamily, val symbols: FontFamily, val handwriting: FontFamily,
    val emoji: FontFamily = FontFamily.Default)

@Volatile private var cachedSymbolFonts: SymbolFontFamilies? = null

private fun symbolFonts(context: Context): SymbolFontFamilies = cachedSymbolFonts ?: synchronized(SymbolFontFamilies::class.java) {
    cachedSymbolFonts ?: context.applicationContext.let { app ->
        SymbolFontFamilies(
            FontFamily(Font(path = SYMBOL_FONT_ASSETS + "NotoSansMath-Regular.ttf", assetManager = app.assets)),
            FontFamily(Font(path = SYMBOL_FONT_ASSETS + "NotoSansSymbols2-Regular.ttf", assetManager = app.assets)),
            createHandwritingFont(app),
            FontFamily(Font(path = BUNDLED_EMOJI_FONT, assetManager = app.assets)),
        ).also { cachedSymbolFonts = it }
    }
}

internal fun handwritingFont(context: Context): FontFamily = symbolFonts(context).handwriting

@Composable
internal fun rememberSymbolFonts(): SymbolFontFamilies {
    val context = LocalContext.current
    return remember(context.assets) {
        symbolFonts(context)
    }
}

internal data class EmojiGlyphRange(val start: Int, val end: Int)

/** Font-only fallback, including literal code: text, link offsets and selection remain unchanged. */
internal fun AnnotatedString.withMissingEmojiFonts(
    ranges: List<EmojiGlyphRange>, font: FontFamily, hasSystemGlyph: (String) -> Boolean,
): AnnotatedString {
    val placeholders = getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, length)
    return AnnotatedString.Builder(this).apply {
        ranges.forEach { range ->
            if (range.start < 0 || range.end > length || range.start >= range.end ||
                placeholders.any { it.start < range.end && it.end > range.start }) return@forEach
            if (!hasSystemGlyph(text.substring(range.start, range.end))) {
                addStyle(SpanStyle(fontFamily = font, fontWeight = FontWeight.Normal,
                    fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None), range.start, range.end)
            }
        }
    }.toAnnotatedString()
}

private val systemEmojiGlyphs by lazy { android.util.LruCache<String, Boolean>(1024) }

internal fun hasSystemEmojiGlyph(sequence: String): Boolean = synchronized(systemEmojiGlyphs) {
    systemEmojiGlyphs.get(sequence) ?: android.graphics.Paint().apply {
        typeface = android.graphics.Typeface.DEFAULT
    }.hasGlyph(sequence).also { systemEmojiGlyphs.put(sequence, it) }
}

/** System mode keeps native glyphs, but must never deliberately disable missing-glyph fallback. */
@Composable
internal fun rememberEmojiGlyphFallback(text: AnnotatedString, bundled: Boolean): AnnotatedString {
    val ready = emojiMetadataReady
    val fonts = rememberSymbolFonts()
    return remember(text, ready, bundled, fonts.emoji) {
        if (bundled || !ready) text else {
            val processed = EmojiCompat.get().process(text.text, 0, text.length, Int.MAX_VALUE,
                EmojiCompat.REPLACE_STRATEGY_ALL) as? android.text.Spanned
            val ranges = processed?.getSpans(0, processed.length, EmojiSpan::class.java).orEmpty().map {
                EmojiGlyphRange(processed!!.getSpanStart(it), processed.getSpanEnd(it))
            }
            text.withMissingEmojiFonts(ranges, fonts.emoji, ::hasSystemEmojiGlyph)
        }
    }
}
