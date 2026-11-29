"""Rebuild the offline Emoji catalog and font provenance from reviewed upstream files.

No downloads at build/runtime: pass the directory containing the files recorded in
its download-manifest.json. Original font bytes and licenses are preserved.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil

ROOT = Path(__file__).resolve().parents[1]
FONTS = ROOT / "app/src/main/assets/html/renderers/fonts"
RENDERERS = FONTS.parent
EMOJI = ROOT / "app/src/main/assets/emoji"


def emoji_catalog(text: str):
    version = re.search(r"^# Version: ([0-9.]+)$", text, re.M)[1]
    if version != "18.0":
        raise ValueError("Expected the reviewed Emoji 18.0 data")
    groups = {}
    sequences = []
    for line in text.splitlines():
        if line.startswith("# group: "):
            group = line.removeprefix("# group: ")
        elif line.startswith("# subgroup: "):
            subgroup = line.removeprefix("# subgroup: ")
        elif line and not line.startswith("#"):
            match = re.fullmatch(r"([0-9A-F ]+)\s*;\s*(fully-qualified|component)\s*#\s*(\S+) E[0-9.]+ (.+)", line)
            if not match:
                continue
            codes, status, rendered, name = match.groups()
            points = codes.split()
            if rendered != "".join(chr(int(cp, 16)) for cp in points):
                raise ValueError("Sequence does not match its code points")
            groups.setdefault(group, {}).setdefault(subgroup, []).append(dict(name=name, emoji=rendered, code=points))
            if status == "fully-qualified":
                sequences.append(rendered)
    return {"@version": version + ".0", "@source": "https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt",
            "@license": "Unicode-3.0", "emojis": groups}, sequences


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-dir", type=Path, required=True)
    args = parser.parse_args()
    source = args.source_dir.resolve()
    manifest = json.loads((source / "download-manifest.json").read_text(encoding="utf-8"))
    required = {"NotoColorEmoji-emojicompat.ttf", "NotoEmoji-LICENSE", "NotoSansMath-Regular.ttf",
                "NotoSansMath-OFL.txt", "Caveat[wght].ttf", "Caveat-OFL.txt",
                "NotoSansSymbols2-Regular.ttf", "NotoSansSymbols2-OFL.txt", "emoji-test.txt", "unicode-license.txt"}
    entries = {item["file"]: item for item in manifest["files"]}
    if not required <= entries.keys():
        raise ValueError("Missing reviewed files: " + str(required - entries.keys()))
    for name in required:
        if hashlib.sha256((source / name).read_bytes()).hexdigest() != entries[name]["sha256"]:
            raise ValueError("SHA-256 mismatch: " + name)
    for name in required - {"emoji-test.txt", "unicode-license.txt"}:
        shutil.copyfile(source / name, FONTS / ("Caveat.ttf" if name == "Caveat[wght].ttf" else name))
    shutil.copyfile(source / "unicode-license.txt", EMOJI / "UNICODE-LICENSE.txt")
    catalog, sequences = emoji_catalog((source / "emoji-test.txt").read_text(encoding="utf-8"))
    root = {}
    for sequence in sequences:
        node = root
        for character in sequence:
            node = node.setdefault(ord(character), {})
        node[-1] = True
    flat = []
    def flatten(node):
        offset = len(flat)
        children = sorted(key for key in node if key >= 0)
        flat.extend([int(-1 in node), len(children)] + [0] * (len(children) * 2))
        for index, key in enumerate(children):
            child = flatten(node[key])
            flat[offset + 2 + index * 2:offset + 4 + index * 2] = [key, child]
        return offset
    flatten(root)
    starts = sorted(root)
    kotlin = ("// Generated from Unicode Emoji 18.0. Unicode-3.0; see assets/emoji/UNICODE-LICENSE.txt.\n"
              "package me.rerere.rikkahub.ui.components.richtext\n\n"
              "internal fun isEmojiLeadingCodePoint(codePoint: Int): Boolean = emojiLeadingCodePoints.binarySearch(codePoint) >= 0\n\n"
              "private val emojiLeadingCodePoints = intArrayOf(\n" +
              "\n".join("    " + ", ".join(f"0x{cp:X}" for cp in starts[index:index + 12]) + "," for index in range(0, len(starts), 12)) + "\n)\n")
    (ROOT / "app/src/main/java/me/rerere/rikkahub/ui/components/richtext/EmojiCodePoints.kt").write_text(kotlin, encoding="utf-8", newline="\n")
    (EMOJI / "categories.with.modifiers.min.json").write_text(json.dumps(catalog, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
    (RENDERERS / "symbols-data-v1.js").write_text(
        "// Generated from Unicode Emoji 18.0; see emoji/UNICODE-LICENSE.txt.\n"
        "window.rikkaEmojiTrie=new Int32Array(" + json.dumps(flat, separators=(",", ":")) + ");\n", encoding="utf-8", newline="\n")
    published = dict(emojiVersion="18.0", emoji2Version="1.7.0", notoEmojiRelease=manifest["notoRelease"],
                     googleFontsCommit=manifest["googleFontsCommit"], files=manifest["files"])
    (FONTS / "symbol-fonts-manifest.json").write_text(json.dumps(published, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(json.dumps(dict(version=catalog["@version"], entries=sum(len(s) for g in catalog["emojis"].values() for s in g.values()),
                          emojiSequences=len(sequences))))


if __name__ == "__main__":
    main()
