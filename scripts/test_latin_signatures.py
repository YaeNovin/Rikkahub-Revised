"""Local cursive/signature audit: reviewed binaries only, no app/font installation.

Uses the existing coverage analyzer and explicit test-only FontTools/HarfBuzz paths.
Records unsupported samples separately from assertions about supported behavior.
"""
import argparse
import html
import json
from pathlib import Path
import sys
import unicodedata as ud

from test_font_candidates import analyze
from test_latin_handwriting import reference_sets

SAMPLES = {
    'Western Latin': ('en', 'The quick brown fox jumps over the lazy dog. Café naïve Ångström Straße Æsir œuvre.'),
    'Central European': ('pl', 'Zażółć gęślą jaźń. Příliš žluťoučký kůň úpěl ďábelské ódy. Ąą Łł Őő Űű.'),
    'Turkish': ('tr', 'İstanbul, Iğdır, ıslak çiçek. İı Iı Ğğ Şş Çç Öö Üü.'),
    'Romanian and Baltic': ('ro', 'Șș Țț Ăă Ââ Îî · Āā Ēē Ģģ Ķķ Ļļ Ņņ Ūū Žž.'),
    'Vietnamese': ('vi', 'Tiếng Việt: Trường, tiếng, ắ ề ữ ộ. Chữ viết có dấu.'),
    'Classical Latin': ('la', 'Lingua Latīna: ā ē ī ō ū ȳ · ă ĕ ĭ ŏ ŭ · Rōma aeterna.'),
    'African Latin and IPA': ('und-fonipa', 'Ɛɛ Ɔɔ Ŋŋ Ɲɲ Ɓɓ Ɗɗ Ƴƴ · /t͡ʃ/ /ɹ/ /ə/ · a̤ a̰ ḁ.'),
    'Cyrillic': ('ru', 'Съешь ещё этих мягких французских булок, да выпей чаю. Ёё Йй.'),
    'Greek': ('el', 'Ελληνικά: Καλημέρα κόσμε. Ά Έ Ή Ί Ό Ύ Ώ ϊ ΐ ϋ ΰ.'),
    'Polytonic Greek': ('grc', 'ἄνθρωπος · Ἀθήνη · ᾠδή · ῥυθμός · ἀρχή.'),
    'Historic Latin': ('la', 'ſ ꝛ ꝑ þ ð ƿ ȝ · ligatures fi fl ffi'),
    'Punctuation and symbols': ('en', '“Quotes” ‘apostrophe’ — – … ′ ″ € £ $ µ → ⇒ ∫ ∑ x² H₂O'),
    'Unicode fallback': ('en', '中文 日本語 हिन्दी 𠮷 𝓐 🫫 👩🏽\u200d💻'),
    'Signature': ('en', 'Ava Elizabeth Johnson — William Fitzgerald'),
    'Ascenders and descenders': ('en', 'Agnes Jeffrey Sydney · fj fy gy Qj Ty Wg · Ágj Épq Ýj'),
    'Connections and ligatures': ('en', 'office afflict difficult flourish ffi ffl fi fl ff fj tt st Th ll'),
    'Numbers': ('en', '0123456789 · 1/2 3/4 1st 2nd 3rd · 2026'),
}
SEQUENCES = {
    'Latin NFC': ('en', 'é'), 'Latin NFD': ('en', 'e\u0301'),
    'Vietnamese NFC': ('vi', 'ớ'), 'Vietnamese NFD': ('vi', 'o\u031b\u0301'),
    'Vietnamese alternate order': ('vi', 'o\u0301\u031b'),
    'Stacked marks': ('und-fonipa', 'a\u0324\u0304'),
    'Turkish dotted I': ('tr', 'İ I\u0307 ı'),
    'Joiners': ('en', 'fi f\u200di f\u200ci'),
    'Supplied text preservation': ('en', 'e\u0301 𠮷 𝓐 👩🏽\u200d💻'),
}
FEATURE_TEXTS = {
    'connections': 'office afflict difficult flourish ffi ffl fi fl ff fj tt st Th ll',
    'capitals': 'Ava Amy Betty Carol Diana Grace Helen Julia Laura Mary Olivia Rose Sylvia Virginia',
    'kerning': 'AV VA WA To Ty Yo Ta ff fj Qj',
    'figures': '0123456789 1/2 3/4 1st 2nd 3rd',
    'Cyrillic': 'Привет Андрей Мария Россия бгдпт',
    'discretionary sequences': 'Pr Th em en ob or ox qu th tt zz br ee va vr wr os ou',
}


def shape(hb, font, text, language='en', features=None):
    buffer = hb.Buffer()
    buffer.add_codepoints(list(map(ord, text)))
    buffer.guess_segment_properties()
    buffer.language = language
    hb.shape(font, buffer, features or {})
    glyphs, bounds, pen_x, pen_y = [], None, 0, 0
    for info, pos in zip(buffer.glyph_infos, buffer.glyph_positions):
        glyphs.append({'gid': info.codepoint, 'name': font.get_glyph_name(info.codepoint),
                       'cluster_scalar': info.cluster, 'advance': pos.x_advance,
                       'offset_x': pos.x_offset, 'offset_y': pos.y_offset})
        ext = font.get_glyph_extents(info.codepoint)
        if ext and (ext.width or ext.height):
            x = pen_x + pos.x_offset + ext.x_bearing
            y = pen_y + pos.y_offset + ext.y_bearing
            box = [min(x, x+ext.width), min(y, y+ext.height), max(x, x+ext.width), max(y, y+ext.height)]
            bounds = box if bounds is None else [min(bounds[0], box[0]), min(bounds[1], box[1]), max(bounds[2], box[2]), max(bounds[3], box[3])]
        pen_x += pos.x_advance
        pen_y += pos.y_advance
    upem = font.face.upem
    return {'text': text, 'scalars': [f'U+{ord(c):04X}' for c in text],
            'glyphs': glyphs, 'missing_glyphs': sum(g['gid'] == 0 for g in glyphs),
            'advance_em': pen_x/upem, 'ink_em': [n/upem for n in bounds] if bounds else None,
            'left_overhang_em': max(0, -bounds[0])/upem if bounds else 0,
            'right_overhang_em': max(0, bounds[2]-pen_x)/upem if bounds else 0}


def signature(case):
    return [(g['gid'], g['advance'], g['offset_x'], g['offset_y']) for g in case['glyphs']]


def fixture(font, dark):
    rows = ''.join(f'<section><h2>{html.escape(label)}</h2><div class="sample" lang="{language}" data-sample="{html.escape(label)}">{html.escape(text)}</div></section>'
                   for label, (language, text) in {**SAMPLES, **SEQUENCES}.items())
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; font-src 'self'; script-src 'none'; connect-src 'none'">
<style>@font-face{{font-family:AuditFace;src:url('/font');font-weight:{font['css_weight_range']};font-display:swap}}
*{{box-sizing:border-box}}body{{margin:24px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}
h1{{font-size:19px}}h2{{font:12px system-ui;opacity:.7;margin:14px 0 6px}}section{{padding:0 0 12px;border-bottom:1px solid #8884}}
.sample,.prose,.ink-row{{font-family:AuditFace,system-ui;font-weight:{font['instance_weight']};font-synthesis:none;letter-spacing:normal;font-size:calc(24px * var(--audit-scale,1));line-height:1.9;overflow-wrap:anywhere;overflow:visible}}
.prose{{font-size:calc(16px * var(--audit-scale,1))}}.title{{font-size:calc(36px * var(--audit-scale,1))}}.ink-row{{font-size:calc(32px * var(--audit-scale,1));white-space:nowrap}}
.baseline{{display:inline-block;width:0;height:0;vertical-align:baseline}}.feature{{font-feature-settings:"dlig" 1,"salt" 1}}.mixed{{font:16px/2.3 system-ui;overflow-wrap:anywhere}}.mixed span{{font: {font['instance_weight']} calc(24px * var(--audit-scale,1))/1.9 AuditFace,system-ui;font-synthesis:none}}
</style></head><body><h1>{html.escape(font['family'])} · {font['instance_weight']}</h1><p>{html.escape(font['binary_versions'][0])}</p><p>实际候选字库与系统回退分开记录；未接入应用。</p>
<h2>36px signature</h2><div class="sample title">Ava Elizabeth</div>
<h2>16px prose</h2><div class="prose">A little handwritten note. Café, naïve, Ångström. Tiếng Việt: Trường, tiếng, ắ ề ữ ộ. Jeffrey writes a signature.</div>
<h2>inline mixed text</h2><div class="mixed">普通正文 <span>Ava Elizabeth</span>，签名之后的正文。<br>下一行文字 <span>Ágj Épq Ýj</span>，检查延伸笔画。</div>
<h2>baseline / ink probe</h2><div class="ink-row"><span class="ink-text">Ágj Épq Ýj</span><i class="baseline"></i></div>
<h2>optional alternates / ligatures</h2><div class="sample feature">office flourish Ava Elizabeth</div>{rows}</body></html>'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--dependencies', action='append', default=[], type=Path)
    args = parser.parse_args()
    for directory in args.dependencies:
        sys.path.insert(0, str(directory.resolve()))
    import fontTools
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb
    records = json.loads(args.manifest.read_text(encoding='utf-8'))['fonts']
    assert {r['family'] for r in records} == {'Dancing Script', 'Great Vibes', 'Alex Brush'} and len(records) == 3
    args.output.mkdir(parents=True, exist_ok=True)
    results = []
    refs = reference_sets()
    refs['Greek monotonic letters'] = set(map(ord, 'ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρσςτυφχψωΆΈΉΊΌΎΏάέήίόύώΪΫϊϋΐΰ'))
    for record in records:
        analyzed = analyze(record, TTFont, sample_texts={k: v[1] for k, v in SAMPLES.items()},
                           sequence_texts={k: v[1] for k, v in SEQUENCES.items()}, repertoires=refs)
        with TTFont(record['path']) as tt:
            axes = [{'tag': a.axisTag, 'min': a.minValue, 'default': a.defaultValue, 'max': a.maxValue} for a in tt['fvar'].axes] if 'fvar' in tt else []
            cmap = tt.getBestCmap()
            variable_ps_prefixes = sorted({n.toUnicode() for n in tt['name'].names if n.nameID == 25})
            named_instances = [{'weight': i.coordinates.get('wght'), 'postscript': tt['name'].getDebugName(i.postscriptNameID)} for i in tt['fvar'].instances] if axes else []
        weights = [400, 500, 600, 700] if axes else [analyzed['weight']]
        if axes:
            assert axes == [{'tag': 'wght', 'min': 400.0, 'default': 400.0, 'max': 700.0}], axes
        for weight in weights:
            instance = {**analyzed, 'axes': axes, 'instance_weight': weight,
                        'css_weight_range': '400 700' if axes else str(weight),
                        'variable_postscript_prefixes': variable_ps_prefixes,
                        'instance_postscript_names': [i['postscript'] for i in named_instances if i['weight'] == weight and i['postscript']]}
            face = hb.Face(Path(record['path']).read_bytes())
            font = hb.Font(face)
            hb.ot_font_set_funcs(font)
            font.scale = (face.upem, face.upem)
            if axes:
                font.set_variations({'wght': weight})
            cases = {label: shape(hb, font, text, language) for label, (language, text) in {**SAMPLES, **SEQUENCES}.items()}
            # Complete 90-letter tone range, not just the visible example sentence.
            tones = ''.join(map(chr, range(0x1EA0, 0x1EFA)))
            cases['Vietnamese full NFC'] = shape(hb, font, tones, 'vi')
            cases['Vietnamese full NFD'] = shape(hb, font, ud.normalize('NFD', tones), 'vi')
            features = {}
            for tag in ('kern', 'liga', 'calt', 'dlig', 'salt', 'ss01', 'ss02', 'ss03', 'ss04', 'init', 'fina', 'frac', 'onum', 'lnum'):
                if tag not in instance['features']:
                    continue
                pairs = {}
                for label, text in FEATURE_TEXTS.items():
                    off = shape(hb, font, text, features={tag: False})
                    on = shape(hb, font, text, features={tag: True})
                    pairs[label] = {'changes': signature(off) != signature(on), 'off': off, 'on': on}
                features[tag] = pairs
            # Some discretionary forms also appear under default contextual
            # shaping. Isolate this interaction instead of declaring dlig broken.
            dlig_text = FEATURE_TEXTS['discretionary sequences']
            dlig_off = shape(hb, font, dlig_text, features={'liga': False, 'calt': False, 'dlig': False})
            dlig_on = shape(hb, font, dlig_text, features={'liga': False, 'calt': False, 'dlig': True})
            # Scan individual mapped Latin/mark glyphs in addition to signatures;
            # these are bounds for this test corpus, not universal text bounds.
            mapped = [chr(cp) for cp in cmap if 0x21 <= cp <= 0x24F or 0x300 <= cp <= 0x36F or 0x1E00 <= cp <= 0x1EFF]
            probes = [shape(hb, font, char) for char in mapped] + list(cases.values())
            valid = [p for p in probes if p['ink_em'] and p['missing_glyphs'] == 0]
            extremes = {key: max(valid, key=lambda p: p[key]) for key in ('left_overhang_em', 'right_overhang_em')}
            tallest = max(valid, key=lambda p: p['ink_em'][3]-p['ink_em'][1])
            instance['shaping'] = {'cases': cases, 'feature_comparisons': features, 'extremes': extremes,
                                   'isolated_dlig': {'changes': signature(dlig_off) != signature(dlig_on), 'off': dlig_off, 'on': dlig_on},
                                   'tallest_tested': tallest, 'single_glyph_probes': len(mapped)}
            checks = []
            def check(label, condition):
                assert condition, f"{record['file']} {weight}: {label}"
                checks.append(label)
            check('ASCII printable 95/95', instance['reference_repertoires']['ASCII printable']['covered'] == 95)
            for label in ('CP1252 codec reference', 'CP1250 codec reference', 'CP1254 codec reference', 'CP1257 codec reference', 'Vietnamese precomposed tone letters U+1EA0..U+1EF9'):
                ref = instance['reference_repertoires'][label]
                check(label+' complete', ref['covered'] == ref['total'])
            for label in ('Western Latin', 'Signature', 'Connections and ligatures', 'Vietnamese', 'Classical Latin'):
                check(label+' shapes without missing glyphs', cases[label]['missing_glyphs'] == 0)
            for left, right in [('Latin NFC', 'Latin NFD'), ('Vietnamese NFC', 'Vietnamese NFD'), ('Vietnamese NFC', 'Vietnamese alternate order'), ('Vietnamese full NFC', 'Vietnamese full NFD')]:
                check(left+' equals '+right, cases[left]['missing_glyphs'] == cases[right]['missing_glyphs'] == 0 and signature(cases[left]) == signature(cases[right]))
            check('Scalar inputs preserved', all(c['scalars'] == [f'U+{ord(x):04X}' for x in c['text']] and '\ufffd' not in c['text'] for c in cases.values()))
            check('All ink measurements finite', all(all(abs(v) < 10000 for v in c['ink_em']) for c in valid))
            if record['family'] == 'Great Vibes':
                check('CP1251 reference complete', instance['reference_repertoires']['CP1251 codec reference']['covered'] == 221)
                check('Cyrillic shapes without missing glyphs', cases['Cyrillic']['missing_glyphs'] == 0)
            instance['passed_checks'] = checks
            index = len(results)
            for dark in (False, True):
                (args.output / f'{index}-{"dark" if dark else "light"}.html').write_text(fixture(instance, dark), encoding='utf-8')
            results.append(instance)
    result = {'unicode_database': ud.unidata_version, 'fonttools': fontTools.__version__, 'uharfbuzz': hb.__version__,
              'harfbuzz': hb.version_string(), 'scope': 'local signature font audit; no app integration', 'fonts': results}
    (args.output/'coverage.json').write_text(json.dumps(result, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
    print(json.dumps({'files': len(records), 'instances': len(results), 'shaping_cases': sum(len(f['shaping']['cases'])+2*len(FEATURE_TEXTS)*len(f['shaping']['feature_comparisons'])+2 for f in results),
                      'passed_checks': sum(len(f['passed_checks']) for f in results)}, ensure_ascii=False))


if __name__ == '__main__':
    main()
