package me.rerere.rikkahub.ui.theme

import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import me.rerere.material3.defaultCam16ShaderParameters

internal fun createQuoteShader(field: QuoteColorField, hardware: Boolean): Shader? {
    if (Build.VERSION.SDK_INT < 33 || !hardware || QuoteShaderRuntime.failed) return null
    return try { QuoteShaderApi33.create(field) } catch (error: RuntimeException) {
        QuoteShaderRuntime.failed = true
        android.util.Log.w("QuoteColor", "AGSL unavailable; using the image texture fallback", error)
        null
    }
}

@RequiresApi(33)
private object QuoteShaderApi33 {
    fun create(field: QuoteColorField): Shader = RuntimeShader(QUOTE_COLOR_SHADER).apply {
        fun bitmap(value: android.graphics.Bitmap) = BitmapShader(value, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        }
        setInputShader("backdrop", bitmap(field.source))
        setInputShader("materialPalette", bitmap(field.lut.bitmap))
        fun color(name: String, value: Color) = setColorUniform(name,
            android.graphics.Color.valueOf(value.red, value.green, value.blue, value.alpha))
        color("baseColor", field.base); color("tintColor", field.tint)
        setFloatUniform("fallbackHue", field.fallbackHue.toFloat())
        setFloatUniform("preferLight", if (field.preferLight) 1f else 0f)
        val conditions = defaultCam16ShaderParameters()
        setFloatUniform("rgbD", conditions.rgbD)
        setFloatUniform("fl", conditions.fl); setFloatUniform("aw", conditions.aw)
        setFloatUniform("nbb", conditions.nbb); setFloatUniform("ncb", conditions.ncb)
        setFloatUniform("nc", conditions.nc); setFloatUniform("n", conditions.n)
        setFloatUniform("c", conditions.c); setFloatUniform("z", conditions.z)
    }
}

/** CAM16 forward equations adapted from the repository's Apache-2.0 Google MCU
 * Cam16 implementation. Inputs/outputs are color managed by Android. Luminance
 * uses linear sRGB, not gamma-encoded RGB; alpha remains premultiplied. */
internal const val QUOTE_COLOR_SHADER = """
uniform shader backdrop;
uniform shader materialPalette;
layout(color) uniform half4 baseColor;
layout(color) uniform half4 tintColor;
uniform float fallbackHue;
uniform float preferLight;
uniform float3 rgbD;
uniform float fl, aw, nbb, ncb, nc, n, c, z;

float2 cam16(float3 linear) {
    float3 xyz = 100.0 * float3(
        dot(linear, float3(0.41233895, 0.35762064, 0.18051042)),
        dot(linear, float3(0.2126, 0.7152, 0.0722)),
        dot(linear, float3(0.01932141, 0.11916382, 0.95034478)));
    float3 cone = float3(dot(xyz, float3(0.401288, 0.650173, -0.051461)),
        dot(xyz, float3(-0.250268, 1.204414, 0.045854)),
        dot(xyz, float3(-0.002079, 0.048952, 0.953127))) * rgbD;
    float3 adapted = pow(fl * abs(cone) / 100.0, float3(0.42));
    float3 response = sign(cone) * 400.0 * adapted / (adapted + 27.13);
    float a = (11.0 * response.x - 12.0 * response.y + response.z) / 11.0;
    float b = (response.x + response.y - 2.0 * response.z) / 9.0;
    float hue = mod(degrees(atan(b, a)) + 360.0, 360.0);
    float u = dot(response, float3(1.0, 1.0, 1.05));
    float p2 = dot(response, float3(2.0, 1.0, 0.05));
    float j = pow(max(p2 * nbb / aw, 0.0), c * z);
    float e = 0.25 * (cos(radians(hue) + 2.0) + 3.8);
    float t = 50000.0 / 13.0 * e * nc * ncb * length(float2(a, b)) / max(u + 0.305, 0.00001);
    float chroma = pow(max(t, 0.0), 0.9) * pow(1.64 - pow(0.29, n), 0.73) * sqrt(j);
    return float2(hue, chroma);
}

half4 main(float2 p) {
    half4 sampleColor = backdrop.eval(p);
    float3 background = sampleColor.rgb + baseColor.rgb * (1.0 - sampleColor.a);
    float3 painted = mix(background, float3(tintColor.rgb), float(tintColor.a));
    float2 hct = cam16(clamp(toLinearSrgb(background), 0.0, 1.0));
    float distance = mod(hct.x - fallbackHue + 540.0, 360.0) - 180.0;
    float hue = mod(fallbackHue + distance * smoothstep(4.0, 12.0, hct.y) + 360.0, 360.0);
    float y = clamp(dot(toLinearSrgb(painted), float3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
    float target = preferLight > 0.5 ? (y + 0.05) * 4.5 - 0.05 : (y + 0.05) / 4.5 - 0.05;
    target = clamp(target, 0.0, 1.0);
    float tone = target > 0.00885645168 ? 116.0 * pow(target, 1.0 / 3.0) - 16.0 : target * 903.2962963;
    tone = preferLight > 0.5 ? clamp(tone, 60.0, 90.0) : clamp(tone, 25.0, 50.0);
    return materialPalette.eval(float2(hue + 1.5, clamp(tone, 0.0, 100.0) * 2.55 + 0.5));
}
"""
