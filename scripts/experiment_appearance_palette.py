"""Screenshot-free experiment for advanced appearance accent/text palettes.

The script reuses the deterministic quote fixtures but evaluates the colors
that are applied to normal text and application emphasis roles. It is a host
proxy for Material/HCT decisions and never changes Android production code.
"""
from __future__ import annotations

import argparse
import json
import math
import statistics
from pathlib import Path
from typing import Callable, Sequence

from experiment_quote_math import (
    ROOT, Rgb, PixelGrid, clamp, contrast, hsv_to_rgb, luminance,
    mean_rgb, rgb_to_hsv, linear_rgb_error, make_backgrounds,
)


MIN_TEXT_CONTRAST = 4.5
TARGET_TEXT_CONTRAST = 7.0


def flatten(grid: PixelGrid) -> list[Rgb]:
    return [pixel for row in grid for pixel in row]


def representative_samples(grid: PixelGrid, columns: int = 12, rows: int = 20) -> list[Rgb]:
    """Match the Android background palette extractor's 12x20 sample grid."""
    return [grid[min(len(grid) - 1, int((row + .5) * len(grid) / rows))]
                 [min(len(grid[0]) - 1, int((column + .5) * len(grid[0]) / columns))]
            for row in range(rows) for column in range(columns)]


def percentile(values: Sequence[float], fraction: float) -> float:
    if not values:
        return 0.0
    values = sorted(values)
    return values[min(len(values) - 1, round((len(values) - 1) * fraction))]


def stats(values: Sequence[float]) -> dict[str, float]:
    return {"min": min(values) if values else 0.0,
            "mean": statistics.fmean(values) if values else 0.0,
            "p10": percentile(values, .1), "p50": percentile(values, .5),
            "max": max(values) if values else 0.0}


def hue_distance(a: float, b: float) -> float:
    return abs((a - b + 180) % 360 - 180)


def clear_foreground(samples: Sequence[Rgb]) -> Rgb:
    """Proxy for readableForegroundColor(backgrounds)."""
    choices = [(0.0, 0.0, 0.0), (1.0, 1.0, 1.0)]
    scored = []
    for color in choices:
        ratios = [contrast(color, sample) for sample in samples]
        scored.append((sum(value >= MIN_TEXT_CONTRAST for value in ratios),
                       percentile(ratios, .1), statistics.fmean(ratios), color))
    return max(scored, key=lambda item: item[:3])[3]


def seed_hue(samples: Sequence[Rgb]) -> tuple[float, float]:
    source = mean_rgb(samples)
    hue, saturation, _ = rgb_to_hsv(source)
    return hue, saturation


def colored_candidates(samples: Sequence[Rgb], hue: float, saturation: float,
                       min_value: float = .05, max_value: float = .95) -> list[tuple[Rgb, list[float]]]:
    candidates = []
    for index in range(181):
        value = min_value + (max_value - min_value) * index / 180
        color = hsv_to_rgb(hue, saturation, value)
        candidates.append((color, [contrast(color, sample) for sample in samples]))
    return candidates


def text_app_hct_proxy(samples: Sequence[Rgb]) -> Rgb:
    """Proxy for textForegroundFor: preserve seed hue while seeking 7:1."""
    hue, saturation = seed_hue(samples)
    saturation = clamp(saturation * 1.35, .18, .56)
    candidates = colored_candidates(samples, hue, saturation)
    passing = [item for item in candidates if min(item[1]) >= TARGET_TEXT_CONTRAST]
    if passing:
        # Keep the first readable tone, matching the production tone ordering
        # more closely than picking the brightest color.
        return min(passing, key=lambda item: abs(luminance(item[0]) - luminance(clear_foreground(samples))))[0]
    normal = [item for item in candidates if min(item[1]) >= MIN_TEXT_CONTRAST]
    if normal:
        return max(normal, key=lambda item: (percentile(item[1], .1), saturation))[0]
    return clear_foreground(samples)


def text_minimax_proxy(samples: Sequence[Rgb]) -> Rgb:
    """Mathematical alternative: maximize lower-decile contrast first."""
    hue, saturation = seed_hue(samples)
    saturation = clamp(saturation * 1.1, .12, .45)
    candidates = colored_candidates(samples, hue, saturation)
    return max(candidates, key=lambda item: (percentile(item[1], .1),
                                             sum(value >= MIN_TEXT_CONTRAST for value in item[1]),
                                             -abs(luminance(item[0]) - .5)))[0]


def accent_current_proxy(samples: Sequence[Rgb]) -> Rgb:
    """Proxy for chatQuoteAccent: vivid hue with best normal-text coverage."""
    hue, _ = seed_hue(samples)
    saturation = .72
    candidates = colored_candidates(samples, hue, saturation, .12, .9)
    scored = []
    for color, ratios in candidates:
        coverage = sum(value >= MIN_TEXT_CONTRAST for value in ratios)
        separation = sum((color[i] - sample[i]) ** 2 for sample in samples for i in range(3)) / len(samples)
        scored.append((coverage, percentile(ratios, .5), separation, color))
    return max(scored, key=lambda item: item[:3])[3]


def accent_balanced_proxy(samples: Sequence[Rgb]) -> Rgb:
    """Lower-chroma accent that optimizes readability and separation together."""
    hue, source_saturation = seed_hue(samples)
    saturation = clamp(source_saturation * .75, .12, .42)
    candidates = colored_candidates(samples, hue, saturation, .08, .92)
    def score(item: tuple[Rgb, list[float]]) -> tuple[float, float, float]:
        color, ratios = item
        return percentile(ratios, .1), statistics.fmean(ratios), sum((color[i] - sample[i]) ** 2 for sample in samples for i in range(3)) / len(samples)
    return max(candidates, key=score)[0]


def polarity_consistency(color: Rgb, samples: Sequence[Rgb]) -> float:
    foreground_luminance = luminance(color)
    signs = [foreground_luminance >= luminance(sample) for sample in samples]
    return max(sum(signs), len(signs) - sum(signs)) / len(signs)


def evaluate_color(color: Rgb, samples: Sequence[Rgb], seed: Rgb, role: str) -> dict:
    ratios = [contrast(color, sample) for sample in samples]
    hue, saturation, _ = rgb_to_hsv(color)
    seed_hue_value, _, _ = rgb_to_hsv(seed)
    return {
        "color": [round(channel, 6) for channel in color],
        "contrast": stats(ratios),
        "below4_5": sum(value < MIN_TEXT_CONTRAST for value in ratios),
        "coverage4_5": sum(value >= MIN_TEXT_CONTRAST for value in ratios) / len(ratios),
        "coverage7": sum(value >= TARGET_TEXT_CONTRAST for value in ratios) / len(ratios),
        "polarityConsistency": polarity_consistency(color, samples),
        "seedHueErrorDegrees": hue_distance(hue, seed_hue_value) if saturation >= .06 else None,
        "backgroundSeparation": statistics.fmean(
            math.sqrt(sum((color[i] - sample[i]) ** 2 for i in range(3))) for sample in samples),
        "role": role,
    }


def run() -> dict:
    text_models: dict[str, Callable[[Sequence[Rgb]], Rgb]] = {
        "theme-fixed": lambda samples: clear_foreground(samples),
        "auto-clear": clear_foreground,
        "app-background-hct-proxy": text_app_hct_proxy,
        "math-minimax-hct-proxy": text_minimax_proxy,
    }
    accent_models: dict[str, Callable[[Sequence[Rgb]], Rgb]] = {
        "current-accent-proxy": accent_current_proxy,
        "math-balanced-accent": accent_balanced_proxy,
        "auto-clear-control": clear_foreground,
    }
    cases = []
    for name, grid in make_backgrounds().items():
        samples = representative_samples(grid)
        seed = mean_rgb(samples)
        text_results = {model: evaluate_color(factory(samples), samples, seed, "text")
                        for model, factory in text_models.items()}
        accent_results = {model: evaluate_color(factory(samples), samples, seed, "accent")
                          for model, factory in accent_models.items()}
        cases.append({"background": name, "sampleCount": len(samples), "text": text_results,
                      "accent": accent_results})
    return {"experiment": "advanced-appearance-palette-20261214",
            "thresholds": {"normalText": MIN_TEXT_CONTRAST, "targetText": TARGET_TEXT_CONTRAST},
            "accuracyNote": "This section reports contrast coverage, hue preservation and polarity consistency; it does not claim perceptual color accuracy.",
            "cases": cases}


def markdown(report: dict) -> str:
    lines = ["# Advanced appearance palette experiment", "",
             "This is a deterministic host-side proxy using the same synthetic backgrounds as the quote experiment. It does not modify Android rendering.", "",
             "Accuracy is expressed as contrast coverage, polarity consistency and hue error relative to the sampled background seed. These metrics are more appropriate for application accents and normal text than screenshot pixel error.", ""]
    for section, label in (("text", "Text color modes"), ("accent", "Application emphasis colors")):
        lines += [f"## {label}", "", "| Background | Model | Min / mean / P10 contrast | <4.5 | 4.5 coverage | 7 coverage | Polarity consistency | Seed hue error | Separation |", "|---|---|---|---:|---:|---:|---:|---:|---:|"]
        for case in report["cases"]:
            for model, data in case[section].items():
                c = data["contrast"]
                hue = "n/a" if data["seedHueErrorDegrees"] is None else f"{data['seedHueErrorDegrees']:.1f}°"
                lines.append(f"| {case['background']} | {model} | {c['min']:.2f} / {c['mean']:.2f} / {c['p10']:.2f} | {data['below4_5']} | {data['coverage4_5']:.0%} | {data['coverage7']:.0%} | {data['polarityConsistency']:.0%} | {hue} | {data['backgroundSeparation']:.3f} |")
        lines.append("")
    lines += ["## Reading the result", "", "- `theme-fixed` and `auto-clear` are neutral baselines; the implementation may use a theme foreground or black/white selection depending on mode.", "- `app-background-hct-proxy` preserves a sampled hue while seeking the existing 7:1 text target; `math-minimax-hct-proxy` prioritizes the lower-decile contrast and is a candidate for mixed backgrounds.", "- `current-accent-proxy` favors a vivid accent with coverage, while `math-balanced-accent` reduces chroma to improve readability around bright details.", "- A single text or accent color cannot simultaneously maintain one polarity and 4.5:1 contrast across a background that crosses both dark and light regions. That limitation is visible in the edge case and should guide future UI policy.", ""]
    return "\n".join(lines)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "build/quote-math-experiment")
    args = parser.parse_args()
    output = args.output.resolve()
    if not output.is_relative_to((ROOT / "build").resolve()):
        parser.error("Keep experiment evidence under build/")
    output.mkdir(parents=True, exist_ok=True)
    report = run()
    (output / "appearance-results.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    (output / "appearance-report.md").write_text(markdown(report), encoding="utf-8")
    print(json.dumps({"output": str(output), "cases": len(report["cases"]),
                      "sections": ["text", "accent"]}, indent=2))


if __name__ == "__main__":
    main()
