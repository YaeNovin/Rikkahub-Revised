package me.rerere.rikkahub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** Debug-only visual experiment: a live backdrop blur clipped to text glyphs. */
class QuoteGlassTextExperimentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Experiment() } }
    }
}

@Composable
private fun Experiment() {
    val haze = rememberHazeState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var radius by remember { mutableFloatStateOf(16f) }
    var blurEnabled by remember { mutableStateOf(true) }
    var tintAlpha by remember { mutableFloatStateOf(.16f) }
    var tintColor by remember { mutableStateOf(Color.White) }
    val tintColors = listOf(Color.White, Color(0xFF9ED8FF), Color(0xFFFFC6A4), Color(0xFFD4B6FF))
    val phrase = "Glass letters · 玻璃文字\nA color field, softened inside each glyph."
    val glyphShape = remember(layout) {
        layout?.let { result -> GlyphShape(result.getPathForRange(0, phrase.length)) }
    }
    val blurStyle = remember(radius) {
        HazeBlurStyle.then {
            blurRadius(radius.dp)
            backgroundColor(Color.Transparent)
            colorEffects(emptyList())
            noiseFactor(0f)
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF141827))) {
        Canvas(Modifier.fillMaxSize().hazeSource(haze)) {
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF102E68), Color(0xFFDA627D), Color(0xFF13A795), Color(0xFFF3B742)),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            drawCircle(Color(0xFFD8F0F4).copy(alpha = .72f), size.minDimension * .19f,
                Offset(size.width * .23f, size.height * .40f))
            drawRect(Color(0xFF111827).copy(alpha = .30f), Offset(size.width * .62f, size.height * .19f),
                Size(size.width * .25f, size.height * .58f))
            drawCircle(Color(0xFF2B154B).copy(alpha = .68f), size.minDimension * .20f,
                Offset(size.width * .77f, size.height * .71f))
        }

        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(22.dp)) {
            Text("Experimental glyph glass", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text("Debug-only · blur is clipped to the text shape", color = Color.White.copy(alpha = .72f))
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box {
                    glyphShape?.let { shape ->
                        Box(
                            Modifier.matchParentSize()
                                .clip(shape)
                                .then(if (blurEnabled && radius > 0f) Modifier.hazeBlur(
                                    input = HazeInput.Sources(haze), style = blurStyle,
                                ) else Modifier)
                                .background(tintColor.copy(alpha = tintAlpha)),
                        )
                    }
                    Text(
                        phrase,
                        color = Color.White.copy(alpha = .63f),
                        fontSize = 31.sp,
                        lineHeight = 39.sp,
                        onTextLayout = { layout = it },
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Glyph blur", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = blurEnabled, onCheckedChange = { blurEnabled = it })
            }
            Text("Blur radius: ${radius.toInt()} dp", color = Color.White)
            Slider(value = radius, onValueChange = { radius = it }, valueRange = 0f..32f)
            Text("Backdrop tint: ${(tintAlpha * 100).toInt()}%", color = Color.White)
            Slider(value = tintAlpha, onValueChange = { tintAlpha = it }, valueRange = 0f..0.4f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tint", color = Color.White, modifier = Modifier.weight(1f))
                tintColors.forEach { color ->
                    Box(
                        Modifier.padding(start = 8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(2.dp, if (tintColor == color) Color.White else Color.Transparent, CircleShape)
                            .clickable { tintColor = color },
                    )
                }
            }
            Text(
                "Debug-only synthetic backdrop. Compare blur, tint strength, and tint color; this fixture does not change app settings.",
                color = Color.White.copy(alpha = .72f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private class GlyphShape(private val path: Path) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(path)
}
