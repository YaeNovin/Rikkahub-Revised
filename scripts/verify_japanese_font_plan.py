"""Audit the selected Japanese originals and stage test-only assets, without downloads."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import sys
import unicodedata

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / 'build/bundled-fonts-20261205/japanese'
PROBES = '‖―　ヾ〱〲〳〴〵′″⇒𠮷𩸽'
SAMPLES = {
    'punctuation': '「春の風。」『花』、。！？…ー〜（）［］',
    'repetition': 'ゝゞヽヾ 々 〱〲〳〴〵',
    'nfc': 'がぎぐげごぱぴぷぺぽ',
    'nfd': 'か\u3099き\u3099く\u3099け\u3099こ\u3099は\u309aひ\u309aふ\u309aへ\u309aほ\u309a',
    'halfwidth': 'ｶﾞﾊﾟ',
    'ivs': '辻\U000e0100 葛\U000e0100',
    'historic': 'ゐゑヰヱ 𛀆\u3099 𛄟 𛄣',
    'supplementary': '𠮷𩸽',
}


def write_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')


def shape(hb, face, text, vertical=False):
    buffer = hb.Buffer()
    buffer.add_codepoints(list(map(ord, text)))
    buffer.guess_segment_properties()
    buffer.language = 'ja'
    if vertical:
        buffer.direction = 'ttb'
    hb.shape(face, buffer, {'vert': True, 'vrt2': True} if vertical else {})
    return [{'gid': g.codepoint, 'cluster_scalar': g.cluster, 'advance_x': p.x_advance, 'advance_y': p.y_advance}
            for g, p in zip(buffer.glyph_infos, buffer.glyph_positions)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dependencies', type=Path, action='append', required=True)
    parser.add_argument('--source', type=Path, default=ROOT / 'build/font-fontid-20261204/test-manifest.json')
    parser.add_argument('--output', type=Path, default=OUTPUT)
    parser.add_argument('--stage-device-assets', action='store_true')
    args = parser.parse_args()
    sys.path[:0] = [str(p.resolve()) for p in args.dependencies]
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb
    from test_font_candidates import reference_repertoires

    catalog = json.loads((ROOT / 'app/src/main/assets/html/renderers/local-fonts-manifest.json').read_text(encoding='utf-8'))
    originals = {row['file']: row for row in json.loads(args.source.read_text(encoding='utf-8'))['fonts']}
    selected = [f for f in catalog['fonts'] if f['id'] in ('klee-one', 'hina-mincho')]
    assert len(selected) == 2
    refs = reference_repertoires()
    args.output.mkdir(parents=True, exist_ok=True)
    staged = args.output / 'device-assets/font-probe'
    rows = []
    css = []
    for plan in selected:
        record = originals[plan['file']]
        raw = Path(record['path']).read_bytes()
        assert len(raw) == plan['bytes'] == record['bytes']
        assert hashlib.sha256(raw).hexdigest() == plan['sha256'] == record['sha256']
        packaged = plan['delivery'] == 'bundled'
        asset = ROOT / 'app/src/main/assets' / plan['asset']
        if packaged: assert hashlib.sha256(asset.read_bytes()).hexdigest() == plan['sha256']
        else: assert not asset.exists()
        license_path = args.source.parent / ('kleeone-OFL.txt' if plan['id'] == 'klee-one' else 'hinamincho-OFL.txt')
        license_raw = license_path.read_bytes()
        assert 'SIL OPEN FONT LICENSE' in license_raw.decode('utf-8').upper()
        face = hb.Font(hb.Face(raw))
        hb.ot_font_set_funcs(face)
        with TTFont(record['path']) as font:
            cmap = {cp: glyph for cp, glyph in font.getBestCmap().items() if glyph != '.notdef'}
            versions = sorted({n.toUnicode() for n in font['name'].names if n.nameID == 5})
            assert all(v.startswith('Version 1.100') for v in versions)
            assert font['OS/2'].usWeightClass == 400
            uvs = [{'base': base, 'selector': vs, 'glyph': glyph or cmap.get(base)}
                   for table in font['cmap'].tables if table.format == 14
                   for vs, entries in table.uvsDict.items() for base, glyph in entries]
            assert not uvs, 'Revisit IVS policy for a changed font file'
            expected_missing = ([0x3031, 0x3032, 0x29E3D] if plan['id'] == 'klee-one'
                                else [0x2016, 0x3000, 0x30FE, 0x3031, 0x3032, 0x3033, 0x3034, 0x3035, 0x20BB7, 0x29E3D])
            assert [ord(c) for c in PROBES if ord(c) not in cmap] == expected_missing
            repertoire = {label: {'total': len(points), 'covered': len(points & cmap.keys()),
                                   'missing': [f'U+{cp:04X}' for cp in sorted(points - cmap.keys())]}
                          for label, points in refs.items() if label.startswith(('JIS', 'CP932'))}
            expected_jis = 6879 if plan['id'] == 'klee-one' else 6876
            assert repertoire['JIS X 0208 via iso2022_jp codec']['covered'] == expected_jis
            features = sorted({r.FeatureTag for tag in ('GSUB', 'GPOS') if tag in font
                               for r in font[tag].table.FeatureList.FeatureRecord})
            assert {'vert', 'vrt2'}.issubset(features)
            shaping = {label: shape(hb, face, text) for label, text in SAMPLES.items()}
            assert all(g['gid'] for g in shaping['nfd'])
            assert [g['gid'] for g in shaping['nfc']] == [g['gid'] for g in shaping['nfd']]
            canonical_pairs = []
            for base in [*range(0x3041, 0x3097), *range(0x30a1, 0x30fb), 0x309d, 0x30fd]:
                for mark in (0x3099, 0x309a):
                    original = chr(base) + chr(mark)
                    composed = unicodedata.normalize('NFC', original)
                    if len(composed) != 1:
                        continue
                    if plan['id'] == 'klee-one':
                        assert ord(composed) in cmap
                    original_glyphs = shape(hb, face, original)
                    composed_glyphs = shape(hb, face, composed)
                    assert all(g['gid'] for g in original_glyphs)
                    assert [g['gid'] for g in original_glyphs] == [g['gid'] for g in composed_glyphs]
                    canonical_pairs.append({'source': original, 'glyph': composed, 'direct_composed_mapping': ord(composed) in cmap,
                                            'gids': [g['gid'] for g in composed_glyphs]})
            assert len(canonical_pairs) == 58
            vertical = shape(hb, face, SAMPLES['punctuation'], True)
            assert all(g['gid'] and g['advance_y'] < 0 for g in vertical)
            assert [g['gid'] for g in vertical] != [g['gid'] for g in shaping['punctuation']]
            rows.append({'id': plan['id'], 'file': plan['file'], 'bytes': len(raw), 'sha256': plan['sha256'],
                         'versions': versions, 'weight': 400, 'license_sha256': hashlib.sha256(license_raw).hexdigest(),
                         'direct_probe_missing': [f'U+{cp:04X}' for cp in expected_missing],
                         'direct_combining_dakuten': 0x3099 in cmap,
                         'reference_repertoires': repertoire, 'explicit_uvs': uvs,
                         'features': features, 'shaping': shaping, 'canonical_kana_pairs': canonical_pairs, 'vertical_shaping': vertical,
                         'app_state': 'bundled' if packaged else 'planned_not_packaged'})
        if args.stage_device_assets:
            staged.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(record['path'], staged / plan['file'])
            shutil.copyfile(license_path, (staged / plan['file']).with_suffix('.OFL.txt'))
        css.append('@font-face{font-family:' + plan['cssFamily'] + ';src:url("https://rikkahub.local/assets/html/renderers/fonts/' + plan['file'] + '");font-weight:400;font-display:block}')
        css.append('.rikka-local-font-' + plan['id'] + '{font-family:' + plan['cssFamily'] + ',system-ui,RikkaEmoji,sans-serif;font-synthesis:none}')
    semibold = originals['KleeOne-SemiBold.ttf']
    assert hashlib.sha256(Path(semibold['path']).read_bytes()).hexdigest() == semibold['sha256']
    with TTFont(semibold['path']) as font:
        assert font['OS/2'].usWeightClass == 600
    # This face remains an audited alternate, not advertised as a bundled weight.
    result = {'date': '2026-12-05', 'selected': rows, 'samples': SAMPLES, 'harfbuzz': hb.__version__,
              'audited_alternate': {'file': semibold['file'], 'weight': 600, 'sha256': semibold['sha256'], 'enabled': False},
              'font_bytes_packaged': sum(f['bytes'] for f in rows if f['app_state']=='bundled'), 'external_requests': 0,
              'limitations': ['No IVS glyph claim from base-glyph visibility or hasGlyph.',
                              'Missing glyphs need platform fallback; not a complete historic-kana solution.',
                              'Hentaigana F-104/F-105 and full IVS F-106 remain separate pending work.']}
    write_json(args.output / 'audit.json', result)
    (args.output / 'font-probe.css').write_text('\n'.join(css) + '\n', encoding='utf-8', newline='\n')
    if args.stage_device_assets:
        shutil.copyfile(args.output / 'font-probe.css', staged / 'font-probe.css')
    print(json.dumps({'selected_fonts': 2, 'hashes': 'passed', 'nfc_nfd_glyphs': 'matched',
                      'vertical_substitution': 'passed', 'ivs_mappings': 0, 'font_bytes_packaged': result['font_bytes_packaged']}))


if __name__ == '__main__':
    main()
