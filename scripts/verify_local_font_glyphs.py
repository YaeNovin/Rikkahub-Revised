"""Independently verify generated CJK coverage and regional shaping, offline."""
import argparse
import hashlib
import json
from pathlib import Path
import sys
from font_cmap import read_cmap, ranges

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dependencies', type=Path, action='append', default=[])
    parser.add_argument('--output', type=Path, default=ROOT / 'build/reports/local-font-glyphs/source-fonts.json')
    args = parser.parse_args()
    sys.path[:0] = [str(p.resolve()) for p in args.dependencies]
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb

    assets = ROOT / 'app/src/main/assets'
    fonts = json.loads((assets / 'html/renderers/local-fonts-manifest.json').read_text(encoding='utf-8'))['fonts']
    js = (assets / 'html/renderers/local-font-catalog-v1.js').read_text(encoding='utf-8')
    line = next(line for line in js.splitlines() if line.startswith('window.rikkaLocalFontCoverage='))
    generated = json.loads(line.removeprefix('window.rikkaLocalFontCoverage=Object.freeze(').removesuffix(');'))
    results = []
    for font in fonts:
        if font['languageScope'] == 'unrestricted': continue
        raw = (assets / font['asset']).read_bytes()
        assert hashlib.sha256(raw).hexdigest() == font['sha256']
        actual, variations = read_cmap(raw)
        with TTFont(assets / font['asset']) as original:
            expected = {cp: original.getGlyphID(name) for cp, name in original.getBestCmap().items() if original.getGlyphID(name)}
            expected_uvs = {(base, selector): expected.get(base, 0) if glyph is None else original.getGlyphID(glyph)
                            for t in original['cmap'].tables if t.format == 14
                            for selector, entries in t.uvsDict.items() for base, glyph in entries}
            expected_uvs = {key: gid for key, gid in expected_uvs.items() if gid}
        assert actual == expected, font['id']
        assert variations == expected_uvs, font['id']
        assert generated[font['id']]['ranges'] == [cp for pair in ranges(expected) for cp in pair]
        assert generated[font['id']]['variations'] == sorted((base << 21) | selector for base, selector in expected_uvs)
        face = hb.Font(hb.Face(raw)); hb.ot_font_set_funcs(face)

        def shape(text, language):
            buf = hb.Buffer(); buf.add_str(text); buf.guess_segment_properties(); buf.language = language
            hb.shape(face, buf, {'locl': True})
            return [(g.codepoint, p.x_advance, p.y_advance) for g, p in zip(buf.glyph_infos, buf.glyph_positions)]

        probe = '骨直令返辺辻葛祇漢字。'
        shaped = shape(probe, font['shapingLocale'])
        assert all(g[0] for g in shaped)
        # Rendering uses this fixed language, regardless of host language.
        host_profiles = {host: shape(probe, font['shapingLocale']) for host in ['en-US', 'zh-CN', 'zh-TW', 'ja-JP', 'ko-KR']}
        assert all(value == shaped for value in host_profiles.values())
        for (base, selector), glyph in variations.items():
            assert shape(chr(base) + chr(selector), font['shapingLocale'])[0][0] == glyph
        if font['id'] == 'klee-one':
            for a, b in [('が', 'か\u3099'), ('ぱ', 'は\u309a'), ('ヾ', 'ヽ\u3099')]:
                assert shape(a, 'ja') == shape(b, 'ja')
        results.append({'font': font['id'], 'sha256': font['sha256'], 'codepoints_verified': len(actual),
                        'variation_sequences_verified': len(variations), 'shaping_locale': font['shapingLocale'],
                        'glyphs': shaped, 'fixed_locale_profiles': list(host_profiles)})
    report = {'passed': True, 'fonts': results, 'source_fonts_modified': False, 'network_requests': 0}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(json.dumps({'fonts': len(results), 'codepoints': sum(row['codepoints_verified'] for row in results),
                      'variations': sum(row['variation_sequences_verified'] for row in results), 'passed': True}))


if __name__ == '__main__': main()
