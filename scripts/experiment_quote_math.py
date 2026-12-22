"""Deterministic, screenshot-free experiment for quote and glass text colors.

This is deliberately independent from the Android rendering pipeline.  It uses
small synthetic backgrounds and reports numeric contrast, continuity, texture
variance, and runtime metrics.  Run it from the repository root; all evidence
is written below build/quote-math-experiment/ and is ignored by git.
"""
from __future__ import annotations

import argparse
import json
import math
import statistics
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Iterable, Sequence


ROOT = Path(__file__).resolve().parents[1]
WIDTH, HEIGHT = 160, 96
CONTRAST_FLOOR = 4.6


Rgb = tuple[float, float, float]
PixelGrid = list[list[Rgb]]


def clamp(value: float, low: float = 0.0, high: float = 1.0) -> float:
    return max(low, min(high, value))


def srgb_to_linear(value: float) -> float:
    return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4


def linear_to_srgb(value: float) -> float:
    value = clamp(value)
    return 12.92 * value if value <= 0.0031308 else 1.055 * value ** (1 / 2.4) - 0.055


def luminance(color: Rgb) -> float:
    r, g, b = (srgb_to_linear(channel) for channel in color)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(foreground: Rgb, background: Rgb) -> float:
    a, b = luminance(foreground), luminance(background)
    return (max(a, b) + 0.05) / (min(a, b) + 0.05)


def mix_srgb(a: Rgb, b: Rgb, fraction: float) -> Rgb:
    t = clamp(fraction)
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))  # type: ignore[return-value]


def mix_linear(a: Rgb, b: Rgb, fraction: float) -> Rgb:
    t = clamp(fraction)
    return tuple(
        linear_to_srgb(srgb_to_linear(a[i]) * (1 - t) + srgb_to_linear(b[i]) * t)
        for i in range(3)
    )  # type: ignore[return-value]


def rgb_to_hsv(color: Rgb) -> tuple[float, float, float]:
    r, g, b = color
    high, low = max(color), min(color)
    delta = high - low
    if delta == 0:
        hue = 0.0
    elif high == r:
        hue = ((g - b) / delta) % 6
    elif high == g:
        hue = (b - r) / delta + 2
    else:
        hue = (r - g) / delta + 4
    return hue * 60, (delta / high if high else 0.0), high


def hsv_to_rgb(hue: float, saturation: float, value: float) -> Rgb:
    h = (hue % 360) / 60
    c = clamp(value) * clamp(saturation)
    x = c * (1 - abs(h % 2 - 1))
    m = clamp(value) - c
    if h < 1:
        rgb = (c, x, 0)
    elif h < 2:
        rgb = (x, c, 0)
    elif h < 3:
        rgb = (0, c, x)
    elif h < 4:
        rgb = (0, x, c)
    elif h < 5:
        rgb = (x, 0, c)
    else:
        rgb = (c, 0, x)
    return tuple(clamp(channel + m) for channel in rgb)  # type: ignore[return-value]


def mean_rgb(pixels: Sequence[Rgb]) -> Rgb:
    count = max(1, len(pixels))
    return tuple(sum(pixel[i] for pixel in pixels) / count for i in range(3))  # type: ignore[return-value]


def rgb_variance(pixels: Sequence[Rgb]) -> float:
    if not pixels:
        return 0.0
    mean = mean_rgb(pixels)
    return sum(sum((pixel[i] - mean[i]) ** 2 for i in range(3)) / 3 for pixel in pixels) / len(pixels)


def linear_rgb_error(a: Rgb, b: Rgb) -> float:
    """Normalized Euclidean error in linear RGB, suitable for accuracy only."""
    delta = sum((srgb_to_linear(a[i]) - srgb_to_linear(b[i])) ** 2 for i in range(3))
    return math.sqrt(delta / 3.0)


def sample(grid: PixelGrid, x: int, y: int, radius: int = 3) -> list[Rgb]:
    left, right = max(0, x - radius), min(WIDTH, x + radius + 1)
    top, bottom = max(0, y - radius), min(HEIGHT, y + radius + 1)
    return [grid[yy][xx] for yy in range(top, bottom) for xx in range(left, right)]


def trimmed_mean(pixels: Sequence[Rgb], trim: float = 0.12) -> Rgb:
    if len(pixels) < 4:
        return mean_rgb(pixels)
    channels = []
    for index in range(3):
        values = sorted(pixel[index] for pixel in pixels)
        cut = int(len(values) * trim)
        values = values[cut:len(values) - cut or None]
        channels.append(sum(values) / len(values))
    return tuple(channels)  # type: ignore[return-value]


def local_stats(pixels: Sequence[Rgb], robust: bool = False) -> tuple[Rgb, float]:
    value = trimmed_mean(pixels) if robust else mean_rgb(pixels)
    return value, math.sqrt(rgb_variance(pixels))


def choose_polarity(grid: PixelGrid) -> bool:
    overall = mean_rgb([pixel for row in grid for pixel in row])
    return luminance(overall) < 0.179  # light ink on dark surfaces


def target_value_for_contrast(background: Rgb, hue: float, saturation: float, prefer_light: bool) -> Rgb:
    """Find the least extreme HSV value that reaches the normal-text floor."""
    low, high = (0.0, 1.0) if prefer_light else (0.0, 1.0)
    # Light ink grows with value; dark ink grows with lower value. Binary search
    # on value keeps the result continuous as a glyph crosses a background edge.
    if prefer_light:
        good = hsv_to_rgb(hue, saturation, 1.0)
        if contrast(good, background) < CONTRAST_FLOOR:
            return (1.0, 1.0, 1.0)
        for _ in range(18):
            middle = (low + high) / 2
            candidate = hsv_to_rgb(hue, saturation, middle)
            if contrast(candidate, background) >= CONTRAST_FLOOR:
                high = middle
            else:
                low = middle
        return hsv_to_rgb(hue, saturation, high)
    good = hsv_to_rgb(hue, saturation, 0.0)
    if contrast(good, background) < CONTRAST_FLOOR:
        return (0.0, 0.0, 0.0)
    for _ in range(18):
        middle = (low + high) / 2
        candidate = hsv_to_rgb(hue, saturation, middle)
        if contrast(candidate, background) >= CONTRAST_FLOOR:
            low = middle
        else:
            high = middle
    return hsv_to_rgb(hue, saturation, low)


def source_hue_and_chroma(background: Rgb) -> tuple[float, float]:
    hue, saturation, _ = rgb_to_hsv(background)
    # A bounded, low-chroma ink avoids the over-saturated small-pixel effect.
    return hue, clamp(saturation * 0.55, 0.08, 0.42)


def existing_like(background: Rgb, global_light: bool, _: float) -> Rgb:
    # Approximation of the old static-polarity LUT path: preserve a small tint,
    # but use one polarity for the entire captured surface.
    hue, _ = source_hue_and_chroma(background)
    return target_value_for_contrast(background, hue, 0.13, global_light)


def linear_model(background: Rgb, global_light: bool, _: float) -> Rgb:
    hue, saturation = source_hue_and_chroma(background)
    # Selecting in linear light avoids a dark halo when a gradient crosses a
    # glyph; the target still uses the same WCAG luminance constraint.
    candidate = target_value_for_contrast(background, hue, saturation, global_light)
    return mix_linear((1.0, 1.0, 1.0) if global_light else (0.0, 0.0, 0.0), candidate, 0.35)


def hct_wcag_model(background: Rgb, global_light: bool, _: float) -> Rgb:
    hue, source_chroma = source_hue_and_chroma(background)
    # Host-side HCT proxy: continuously search chroma after reaching a readable
    # tone. This mirrors the production LUT/CAM16 contract without Android APIs.
    low, high = 0.0, source_chroma
    readable = target_value_for_contrast(background, hue, high, global_light)
    if contrast(readable, background) < CONTRAST_FLOOR:
        return (1.0, 1.0, 1.0) if global_light else (0.0, 0.0, 0.0)
    for _ in range(16):
        middle = (low + high) / 2
        candidate = target_value_for_contrast(background, hue, middle, global_light)
        if contrast(candidate, background) >= CONTRAST_FLOOR:
            low = middle
        else:
            high = middle
    return target_value_for_contrast(background, hue, low, global_light)


def texture_suppressed(background: Rgb, global_light: bool, deviation: float) -> Rgb:
    hue, chroma = source_hue_and_chroma(background)
    # Texture confidence continuously reduces chroma, while tone is still
    # selected against the actual local luminance.
    chroma *= 1.0 - clamp(deviation * 2.2, 0.0, 0.68)
    return target_value_for_contrast(background, hue, chroma, global_light)


def adaptive_wcag(background: Rgb, _: bool, deviation: float) -> Rgb:
    # Experimental control only: selecting polarity per sample demonstrates the
    # readability/continuity trade-off at a luminance edge. It is intentionally
    # not proposed as a production implementation by itself.
    prefer_light = luminance(background) < 0.179
    hue, chroma = source_hue_and_chroma(background)
    chroma *= 1.0 - clamp(deviation * 2.2, 0.0, 0.68)
    return target_value_for_contrast(background, hue, chroma, prefer_light)


def legacy_3_1_1_gradient(background: Rgb, _: bool, deviation: float) -> Rgb:
    """Approximate the 3.1.1 per-sample polarity path for comparison."""
    prefer_light = luminance(background) < 0.179
    hue, chroma = source_hue_and_chroma(background)
    # 3.1.1 used the local texture value as a small tone adjustment and did not
    # apply the newer bounded chroma penalty. Keep this as a reference only.
    tone_background = mix_srgb(background, (1.0, 1.0, 1.0) if prefer_light else (0.0, 0.0, 0.0),
                               clamp(deviation * deviation * 2.0))
    return target_value_for_contrast(tone_background, hue, min(0.5, chroma * 1.15), prefer_light)


MODELS: dict[str, Callable[[Rgb, bool, float], Rgb]] = {
    "formal-gradient-hct": hct_wcag_model,
    "math-linear-light": linear_model,
    "math-texture-suppressed": texture_suppressed,
    "adaptive-wcag-control": adaptive_wcag,
    "legacy-3.1.1-gradient": legacy_3_1_1_gradient,
}


def gradient(width: int, height: int, left: Rgb, right: Rgb) -> PixelGrid:
    return [[mix_srgb(left, right, x / (width - 1)) for x in range(width)] for _ in range(height)]


def make_backgrounds() -> dict[str, PixelGrid]:
    dark = [[(0.055, 0.07, 0.10) for _ in range(WIDTH)] for _ in range(HEIGHT)]
    light = [[(0.91, 0.93, 0.96) for _ in range(WIDTH)] for _ in range(HEIGHT)]
    mid = [[(0.45, 0.47, 0.50) for _ in range(WIDTH)] for _ in range(HEIGHT)]
    smooth = gradient(WIDTH, HEIGHT, (0.04, 0.08, 0.22), (0.95, 0.40, 0.15))
    checker = []
    for y in range(HEIGHT):
        row = []
        for x in range(WIDTH):
            row.append((0.11, 0.12, 0.16) if (x + y) % 2 else (0.34, 0.36, 0.40))
        checker.append(row)
    small = [[(0.07, 0.08, 0.11) for _ in range(WIDTH)] for _ in range(HEIGHT)]
    for y in range(18, 28):
        for x in range(44, 54):
            small[y][x] = (1.0, 0.79, 0.09)
    for y in range(56, 63):
        for x in range(114, 122):
            small[y][x] = (0.15, 0.91, 0.72)
    edge = []
    for y in range(HEIGHT):
        row = []
        for x in range(WIDTH):
            t = clamp((x - WIDTH * 0.48) / (WIDTH * 0.08))
            row.append(mix_srgb((0.035, 0.045, 0.07), (0.92, 0.94, 0.97), t))
        edge.append(row)
    return {"dark": dark, "light": light, "mid": mid, "smooth-gradient": smooth,
            "fine-checker": checker, "small-elements": small, "luminance-edge": edge}


def sample_points() -> list[tuple[int, int]]:
    # Cover the center plus the rows containing the deliberately small bright
    # elements. This prevents a fixture from passing simply because the test
    # line missed the feature it was designed to exercise.
    return [(x, y) for y in (16, 24, HEIGHT // 2, 60, 80)
            for x in range(8, WIDTH - 8, 4)]


def percentile(values: Sequence[float], fraction: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    index = min(len(ordered) - 1, max(0, round((len(ordered) - 1) * fraction)))
    return ordered[index]


def summarize(values: Sequence[float]) -> dict[str, float]:
    return {"min": min(values) if values else 0.0, "mean": statistics.fmean(values) if values else 0.0,
            "p10": percentile(values, 0.10), "p50": percentile(values, 0.50),
            "p90": percentile(values, 0.90), "max": max(values) if values else 0.0}


def rgba_alpha(foreground: Rgb, background: Rgb, alpha: float) -> Rgb:
    return mix_srgb(background, foreground, alpha)


def evaluate_case(name: str, grid: PixelGrid, alpha: float) -> dict:
    points = sample_points()
    global_light = choose_polarity(grid)
    all_background = [pixel for row in grid for pixel in row]
    input_variance = rgb_variance(all_background)
    solid_source = mean_rgb(all_background)
    solid_hue, _ = source_hue_and_chroma(solid_source)
    solid_color = target_value_for_contrast(solid_source, solid_hue, 0.32, global_light)
    solid_model = lambda _background, _global_light, _deviation: solid_color
    models = {"formal-solid-accent": solid_model, **MODELS}
    oracle: list[Rgb] = []
    sources: list[Rgb] = []
    deviations: list[float] = []
    for x, y in points:
        source, deviation = local_stats(sample(grid, x, y), robust=True)
        sources.append(source)
        deviations.append(deviation)
        oracle.append(adaptive_wcag(source, global_light, deviation))
    result = {"background": name, "globalPolarity": "light-ink" if global_light else "dark-ink",
              "inputTextureVariance": input_variance,
              "accuracyReference": "adaptive-wcag-control with robust local mean; linear-RGB error is a proxy, not perceptual truth",
              "models": {}}
    for model_name, model in models.items():
        started = time.perf_counter()
        colors, contrasts, translucent_contrasts = [], [], []
        errors, polarity = [], []
        for index, (x, y) in enumerate(points):
            source = sources[index]
            deviation = deviations[index]
            ink = model(source, global_light, deviation)
            colors.append(ink)
            contrasts.append(contrast(ink, source))
            translucent_contrasts.append(contrast(rgba_alpha(ink, source, alpha), source))
            errors.append(linear_rgb_error(ink, oracle[index]))
            expected_light = luminance(oracle[index]) >= luminance(source)
            actual_light = luminance(ink) >= luminance(source)
            polarity.append(actual_light == expected_light)
        # Consecutive rows are separate traversals, not adjacent glyph motion.
        deltas = [math.sqrt(sum((colors[i][channel] - colors[i - 1][channel]) ** 2 for channel in range(3)))
                  for i in range(1, len(colors)) if points[i][1] == points[i - 1][1]]
        output_variance = rgb_variance(colors)
        elapsed = (time.perf_counter() - started) * 1000
        result["models"][model_name] = {
            "opaqueContrast": summarize(contrasts),
            "opaqueBelow4_5": sum(value < 4.5 for value in contrasts),
            "adjacentColorDelta": summarize(deltas),
            "outputTextureVariance": output_variance,
            "meanGlyphDeviation": statistics.fmean(deviations) if deviations else 0.0,
            "accuracy": {"linearRgbError": summarize(errors),
                         "polarityAccuracy": sum(polarity) / len(polarity) if polarity else 1.0,
                         "polarityCorrect": sum(polarity), "samples": len(polarity)},
            "semiTransparent": {"alpha": alpha, "contrast": summarize(translucent_contrasts),
                                 "below3_0": sum(value < 3.0 for value in translucent_contrasts)},
            "elapsedMs": elapsed,
        }
    return result


def quote_rgb_mix_probe() -> dict:
    # Host arithmetic check only. The Kotlin implementation is independently
    # covered by QuoteGlyphSamplingTest; this does not execute production code.
    start, other = (0.12, 0.22, 0.32), (0.82, 0.72, 0.62)
    actual = mix_srgb(start, other, 0.5)
    expected = (0.47, 0.47, 0.47)
    passed = all(math.isclose(a, b) for a, b in zip(actual, expected))
    passed &= mix_srgb(start, other, 0.0) == start
    passed &= all(math.isclose(a, b) for a, b in zip(mix_srgb(start, other, 1.0), other))
    return {"actual": actual, "expected": expected, "status": "passed" if passed else "failed",
            "scope": "Host arithmetic only; not an Android production defect probe"}


def markdown_report(report: dict) -> str:
    lines = ["# Quote math experiment", "", "This report uses deterministic synthetic backgrounds and numeric metrics; no screenshots or Android rendering were used.", "",
             f"- Contrast floor: `{CONTRAST_FLOOR}` (opaque text); semi-transparent alpha: `{report['alpha']}`.",
             "- `formal-gradient-hct` is a host-side proxy for the production CAM16/HCT + WCAG path; it does not replace Android HCT.",
             "- Accuracy uses robust local adaptive WCAG output as a deterministic reference. `linearRgbError` is normalized linear-RGB distance, not a perceptual color-difference standard.", ""]
    lines += ["## RGB interpolation arithmetic check", "",
              f"Status: **{report['quoteRgbMix']['status']}**. Host arithmetic only; Android production code is checked separately by JVM tests.",
              "The earlier green-channel defect report was a mistake in this experiment, not in production code.", ""]
    lines += ["## Numeric comparison", "", "Each row includes contrast, continuity, texture variance, semi-transparent readability, and accuracy against the deterministic reference.", ""]
    lines += ["| Background | Model | Opaque contrast (min / mean / P10) | <4.5 | Adjacent delta | Output variance | Semi mean contrast | Accuracy error / polarity | Time (ms) |", "|---|---|---|---:|---:|---:|---:|---|---:|"]
    for case in report["cases"]:
        for model, data in case["models"].items():
            opaque, semi = data["opaqueContrast"], data["semiTransparent"]
            accuracy = data["accuracy"]
            lines.append(f"| {case['background']} | {model} | {opaque['min']:.2f} / {opaque['mean']:.2f} / {opaque['p10']:.2f} | {data['opaqueBelow4_5']} | {data['adjacentColorDelta']['mean']:.4f} | {data['outputTextureVariance']:.6f} | {semi['contrast']['mean']:.2f} | {accuracy['linearRgbError']['mean']:.4f} / {accuracy['polarityAccuracy']:.0%} | {data['elapsedMs']:.2f} |")
    lines += ["", "## Aggregate accuracy", "", "| Model | Mean linear RGB error | Polarity accuracy | Low opaque samples | Mean semi contrast | Mean adjacent delta | Mean output variance |", "|---|---:|---:|---:|---:|---:|---:|"]
    for model, data in report["aggregate"].items():
        lines.append(f"| {model} | {data['meanLinearRgbError']:.4f} | {data['polarityAccuracy']:.0%} | {data['opaqueBelow4_5']} / {data['samples']} | {data['meanSemiContrast']:.2f} | {data['meanAdjacentDelta']:.4f} | {data['meanOutputVariance']:.6f} |")
    lines += ["", "## Interpretation", "", "- `legacy-3.1.1-gradient` models the former per-sample polarity behavior; `formal-gradient-hct` models the current fixed-polarity gradient path; `formal-solid-accent` models one accent color for the whole quote.", "- Opaque contrast is the direct readability metric. Low samples identify edges or small bright elements where fixed polarity is insufficient.", "- Accuracy is measured against the robust adaptive reference. A high polarity score alone is insufficient: `adaptive-wcag-control` improves edge readability but its adjacent delta exposes the likely broken-stroke risk.", "- Adjacent RGB delta measures continuity as a glyph moves. A lower value means fewer visible color jumps, but it should not erase a real large-scale background transition.", "- Output texture variance and the fine-checker case show whether tiny photographic details are being amplified into vivid ink changes.", "- Semi-transparent contrast is expected to be lower than opaque contrast; values below 3.0 are candidates for reducing alpha or using a stronger background-aware glass treatment.", "- The RGB arithmetic check runs only in Python; JVM coverage independently verifies production interpolation.", ""]
    return "\n".join(lines)


def aggregate_cases(cases: Sequence[dict]) -> dict[str, dict[str, float]]:
    grouped: dict[str, list[dict]] = {}
    for case in cases:
        for model, data in case["models"].items():
            grouped.setdefault(model, []).append(data)
    result = {}
    for model, entries in grouped.items():
        samples = sum(int(entry["accuracy"]["samples"]) for entry in entries)
        result[model] = {
            "samples": samples,
            "meanLinearRgbError": sum(entry["accuracy"]["linearRgbError"]["mean"] * entry["accuracy"]["samples"] for entry in entries) / samples,
            "polarityAccuracy": sum(entry["accuracy"]["polarityCorrect"] for entry in entries) / samples,
            "opaqueBelow4_5": sum(entry["opaqueBelow4_5"] for entry in entries),
            "meanSemiContrast": sum(entry["semiTransparent"]["contrast"]["mean"] * entry["accuracy"]["samples"] for entry in entries) / samples,
            "meanAdjacentDelta": statistics.fmean(entry["adjacentColorDelta"]["mean"] for entry in entries),
            "meanOutputVariance": statistics.fmean(entry["outputTextureVariance"] for entry in entries),
        }
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "build/quote-math-experiment")
    parser.add_argument("--alpha", type=float, default=0.58, help="simulated translucent text alpha")
    args = parser.parse_args()
    output = args.output.resolve()
    if not output.is_relative_to((ROOT / "build").resolve()):
        parser.error("Keep experiment evidence under build/")
    output.mkdir(parents=True, exist_ok=True)
    cases = [evaluate_case(name, grid, clamp(args.alpha)) for name, grid in make_backgrounds().items()]
    report = {"experiment": "quote-math-20261214", "alpha": clamp(args.alpha),
              "quoteRgbMix": quote_rgb_mix_probe(), "cases": cases,
              "aggregate": aggregate_cases(cases)}
    (output / "results.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    (output / "report.md").write_text(markdown_report(report), encoding="utf-8")
    print(json.dumps({"output": str(output), "cases": len(report["cases"]),
                      "mixProbe": report["quoteRgbMix"]["status"]}, indent=2))


if __name__ == "__main__":
    main()
