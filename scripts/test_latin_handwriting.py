"""Offline Latin handwriting round 1, including native HarfBuzz Devanagari shaping.

Inputs are reviewed local TTF files with hashes; no downloads or app resource writes.
Requires FontTools and uharfbuzz in explicit test-only dependency directories.
"""
import argparse
import html
import json
from pathlib import Path
import sys
import unicodedata as ud

from test_font_candidates import analyze

SAMPLES = {
    'English and Western European': ('en', 'The quick brown fox jumps over the lazy dog. Café naïve Ångström Straße Æsir œuvre.'),
    'Central European': ('pl', 'Zażółć gęślą jaźń. Příliš žluťoučký kůň úpěl ďábelské ódy. Ąą Łł Őő Űű.'),
    'Turkish': ('tr', 'İstanbul, Iğdır, ıslak çiçek. İı Iı Ğğ Şş Çç Öö Üü.'),
    'Romanian and Baltic': ('ro', 'Șș Țț Ăă Ââ Îî · Āā Ēē Ģģ Ķķ Ļļ Ņņ Ūū Žž.'),
    'Vietnamese': ('vi', 'Tiếng Việt: Trường, tiếng, ắ ề ữ ộ. Chữ viết có dấu.'),
    'Classical Latin': ('la', 'Lingua Latīna: ā ē ī ō ū ȳ · ă ĕ ĭ ŏ ŭ · Rōma aeterna.'),
    'Extended Latin and IPA': ('und-fonipa', 'ɛ ɔ ŋ ɲ ɓ ɗ ƴ · /t͡ʃ/ /ɹ/ /ə/ · a̤ a̰ ḁ.'),
    'Cyrillic': ('ru', 'Съешь ещё этих мягких французских булок, да выпей чаю. Ёё Йй.'),
    'Historic Latin': ('la', 'ſ ꝛ ꝑ þ ð ƿ ȝ · ligatures fi fl ffi'),
    'Punctuation and symbols': ('en', '“Quotes” ‘apostrophe’ — – … ′ ″ € ₹ → ⇒ ∫ ∑ x² H₂O'),
    'Unicode preservation and fallback': ('en', '中文 日本語 𠮷 𝓐 🫫 👩🏽\u200d💻'),
    'Hindi': ('hi', 'हिन्दी में लिखावट: नमस्ते दुनिया। शिक्षा, संस्कृति और स्वतंत्रता।'),
    'Marathi': ('mr', 'मराठी: महाराष्ट्र, ज्ञान, ळ, ऱ, ॲ, ऑ.'),
    'Nepali': ('ne', 'नेपाली: काठमाडौँ, विद्यालय, राष्ट्रिय भाषा।'),
    'Devanagari vowel signs': ('hi', 'क का कि की कु कू कृ कॄ के कै को कौ कं कँ कः'),
    'Devanagari conjuncts': ('hi', 'क्ष त्र ज्ञ श्र क्र प्र द्व स्त्र हिन्दी क्त क्य राष्ट्र'),
    'Reph and below base': ('hi', 'र्क र्कि र्की र्क्षि क्रि त्रि प्रि श्रि'),
    'Nukta and punctuation': ('hi', 'क़ क़ ख़ ख़ ग़ ग़ ज़ ज़ फ़ फ़ ड़ ड़ । ॥ ॐ ₹ ०१२३४५६७८९'),
    'Vedic and extended Devanagari': ('sa', 'अ\u0951 अ\u0952 अ\u1cda अ\ua8e0 ऺ ऻ ॎ ॏ'),
}
SEQUENCES = {
    'Latin NFC': ('en', 'é'), 'Latin NFD': ('en', 'e\u0301'),
    'Vietnamese NFC': ('vi', 'ớ'), 'Vietnamese NFD': ('vi', 'o\u031b\u0301'),
    'Vietnamese alternate order': ('vi', 'o\u0301\u031b'),
    'Stacked marks': ('und-fonipa', 'a\u0324\u0304'),
    'Turkish dotted I': ('tr', 'İ I\u0307 ı'),
    'Devanagari prebase': ('hi', 'कि'),
    'Devanagari reph': ('hi', 'र्कि'),
    'Devanagari conjunct': ('hi', 'क्ष'),
    'Devanagari ZWJ': ('hi', 'क्\u200dष'),
    'Devanagari ZWNJ': ('hi', 'क्\u200cष'),
    'Nukta precomposed': ('hi', 'क़'), 'Nukta decomposed': ('hi', 'क\u093c'),
    'Devanagari joiner stress': ('hi', 'क्\u200d\u200cष'),
}

def reference_sets():
    sets = {'ASCII printable': set(range(0x20, 0x7F))}
    for codec in ('cp1252', 'cp1250', 'cp1254', 'cp1257', 'cp1251'):
        points = set()
        for value in range(0x20, 0x100):
            try: text = bytes([value]).decode(codec)
            except UnicodeDecodeError: continue
            points.update(ord(c) for c in text if ud.category(c) not in ('Cc', 'Cf'))
        sets[f'{codec.upper()} codec reference'] = points
    sets['Vietnamese precomposed tone letters U+1EA0..U+1EF9'] = set(range(0x1EA0, 0x1EFA))
    return sets

def shaped(hb, font, text, language, script=None, features=None):
    buffer = hb.Buffer()
    buffer.add_codepoints(list(map(ord, text)))
    buffer.guess_segment_properties()
    buffer.language = language
    if script: buffer.script = script
    hb.shape(font, buffer, features or {})
    glyphs = []
    pen_x = pen_y = 0
    ink_top = ink_bottom = None
    for info, position in zip(buffer.glyph_infos, buffer.glyph_positions):
        glyphs.append({'gid': info.codepoint, 'glyph_name': font.get_glyph_name(info.codepoint), 'cluster_scalar': info.cluster,
                       'advance_x': position.x_advance, 'advance_y': position.y_advance,
                       'offset_x': position.x_offset, 'offset_y': position.y_offset})
        extents = font.get_glyph_extents(info.codepoint)
        if extents:
            top = pen_y + position.y_offset + extents.y_bearing
            bottom = top + extents.height
            ink_top = top if ink_top is None else max(ink_top, top)
            ink_bottom = bottom if ink_bottom is None else min(ink_bottom, bottom)
        pen_x += position.x_advance
        pen_y += position.y_advance
    return {'script': str(buffer.script), 'language': language, 'direction': str(buffer.direction),
            'text': text, 'scalars': [f'U+{ord(c):04X}' for c in text], 'glyphs': glyphs,
            'missing_glyphs': sum(glyph['gid'] == 0 for glyph in glyphs),
            'advance_x': sum(glyph['advance_x'] for glyph in glyphs),
            'ink_top': ink_top, 'ink_bottom': ink_bottom,
            'ink_height_em': (ink_top - ink_bottom) / font.face.upem if ink_top is not None else 0}

def shaping_report(record, hb):
    face = hb.Face(Path(record['path']).read_bytes())
    font = hb.Font(face)
    hb.ot_font_set_funcs(font)
    font.scale = (face.upem, face.upem)
    result = {}
    for label, (language, text) in {**SAMPLES, **SEQUENCES}.items():
        script = 'Deva' if language in ('hi', 'mr', 'ne', 'sa') else None
        result[label] = shaped(hb, font, text, language, script)
    if record['family'] == 'Kalam':
        for label, text in [('Conjunct without optional ligatures', 'क्ष त्र ज्ञ श्र'), ('Reph without optional ligatures', 'र्कि')]:
            result[label] = shaped(hb, font, text, 'hi', 'Deva', {'liga': False, 'clig': False})
    return {'engine': hb.version_string(), 'binding': hb.__version__, 'units_per_em': face.upem, 'cases': result}

def verify_contracts(record):
    """Check specified core behavior, while keeping unsupported samples as findings."""
    checks = []
    cases = record['shaping']['cases']
    def check(name, condition):
        assert condition, f"{record['file']}: {name}"
        checks.append(name)
    def signature(label):
        return [{k:v for k,v in glyph.items() if k != 'cluster_scalar'} for glyph in cases[label]['glyphs']]
    check('ASCII printable repertoire', record['reference_repertoires']['ASCII printable']['covered'] == 95)
    check('Latin NFC and NFD shape identically without missing glyphs',
          cases['Latin NFC']['missing_glyphs'] == cases['Latin NFD']['missing_glyphs'] == 0 and
          signature('Latin NFC') == signature('Latin NFD'))
    check('Shaping input preserves scalar sequences', all(case['scalars'] == [f'U+{ord(c):04X}' for c in case['text']] for case in cases.values()))
    if record['family'] == 'Patrick Hand':
        check('Vietnamese tone-letter reference', record['reference_repertoires']['Vietnamese precomposed tone letters U+1EA0..U+1EF9']['covered'] == 90)
        check('Vietnamese NFC and both NFD orders agree', cases['Vietnamese NFC']['missing_glyphs'] == 0 and
              signature('Vietnamese NFC') == signature('Vietnamese NFD') == signature('Vietnamese alternate order'))
    if record['family'] == 'Kalam':
        modern = ['Hindi', 'Marathi', 'Nepali', 'Devanagari vowel signs', 'Devanagari conjuncts',
                  'Reph and below base', 'Nukta and punctuation', 'Devanagari prebase', 'Devanagari reph',
                  'Devanagari conjunct', 'Devanagari ZWJ', 'Devanagari ZWNJ', 'Nukta precomposed', 'Nukta decomposed']
        for label in modern: check('No missing glyphs: '+label, cases[label]['missing_glyphs'] == 0)
        check('Nukta canonical equivalence', signature('Nukta precomposed') == signature('Nukta decomposed'))
        check('Joiners retain distinct shaping', signature('Devanagari ZWJ') != signature('Devanagari ZWNJ'))
        check('Ksha conjunct substitutes a single glyph', len(cases['Devanagari conjunct']['glyphs']) == 1)
        check('Required Devanagari features exist', {'rphf', 'half', 'nukt', 'akhn'} <= set(record['features']))
        check('Reph remains with optional ligatures disabled', signature('Devanagari reph') == signature('Reph without optional ligatures'))
        check('Ksha remains with optional ligatures disabled',
              cases['Conjunct without optional ligatures']['glyphs'][0]['gid'] == cases['Devanagari conjunct']['glyphs'][0]['gid'])
        check('Modern sample ink fits chosen 1.85em audit line height', max(cases[label]['ink_height_em'] for label in modern) < 1.85)
    if record['family'] == 'Neucha':
        check('Cyrillic CP1251 reference', record['reference_repertoires']['CP1251 codec reference']['covered'] == 221)
    return checks

def fixture(record, dark):
    font_weight = record['weight']
    rows = ''
    for label, case in {**record['samples'], **record['sequences']}.items():
        language = {**SAMPLES, **SEQUENCES}[label][0]
        missing = len(case['missing'])
        rows += f'<section><h2>{html.escape(label)} <small>cmap 未覆盖 {missing} 项</small></h2><div class="sample" lang="{language}" data-sample="{html.escape(label)}">{html.escape(case["text"])}</div></section>'
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; font-src 'self'; script-src 'none'; connect-src 'none'">
<style>@font-face{{font-family:AuditFace;src:url('/font');font-weight:{font_weight};font-display:swap}}
*{{box-sizing:border-box}}body{{margin:20px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}
h1{{font-size:20px}}h2{{font-size:12px;color:{'#b8c6db' if dark else '#405674'};font-weight:500;margin:14px 0 5px}}small{{font-size:10px;opacity:.75}}
.sample,.body-probe{{font-family:AuditFace,system-ui;font-weight:{font_weight};font-synthesis:none;font-size:calc(22px * var(--audit-scale,1));line-height:1.85;overflow-wrap:anywhere}}
section{{padding-bottom:8px;border-bottom:1px solid #8884}}.body-probe{{font-size:calc(16px * var(--audit-scale,1))}}.latin-title{{font-size:calc(32px * var(--audit-scale,1));line-height:1.85}}
</style></head><body><h1>{html.escape(record['file'])}</h1><p>{html.escape(' / '.join(record['binary_versions']))}</p>
<p>候选字体 + 系统回退；缺字是测字结果，不等于编码损坏。</p>{rows}
<h2>16px multi-line prose</h2><div class="body-probe" lang="en">A little handwritten note. Café, naïve, Ångström. Lingua Latīna: ā ē ī ō ū. Tiếng Việt: Trường, tiếng, ắ ề ữ ộ.</div>
<h2>16px Devanagari prose</h2><div class="body-probe" lang="hi">हिन्दी में लिखावट। शिक्षा, संस्कृति और स्वतंत्रता। कि र्कि कॄ कँ कः क्ष ज्ञ श्र।</div>
<h2>32px display</h2><div class="sample latin-title" lang="en">Handwritten Café</div></body></html>'''

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--dependencies', action='append', default=[], type=Path)
    args = parser.parse_args()
    for directory in args.dependencies: sys.path.insert(0, str(directory.resolve()))
    import fontTools
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb
    fonts = json.loads(args.manifest.read_text(encoding='utf-8'))['fonts']
    assert len(fonts) == 5 and all('error' not in record for record in fonts)
    args.output.mkdir(parents=True, exist_ok=True)
    results = []
    for index, record in enumerate(fonts):
        analyzed = analyze(record, TTFont, sample_texts={k:v[1] for k,v in SAMPLES.items()},
                           sequence_texts={k:v[1] for k,v in SEQUENCES.items()}, repertoires=reference_sets())
        analyzed['shaping'] = shaping_report(record, hb)
        analyzed['passed_contract_checks'] = verify_contracts(analyzed)
        for label, case in {**analyzed['samples'], **analyzed['sequences']}.items():
            assert case['text'] == {**SAMPLES, **SEQUENCES}[label][1]
            assert '\ufffd' not in case['text']
        for dark in (False, True):
            (args.output/f'{index}-{"dark" if dark else "light"}.html').write_text(fixture(analyzed,dark),encoding='utf-8')
        results.append(analyzed)
    result = {'unicode_database':ud.unidata_version,'fonttools':fontTools.__version__,'harfbuzz':hb.version_string(),
              'uharfbuzz':hb.__version__,'scope':'local Latin and Devanagari font audit; no application integration','fonts':results}
    (args.output/'coverage.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'faces':len(results),'shaping_cases':sum(len(x['shaping']['cases']) for x in results),
                      'passed_contract_checks':sum(len(x['passed_contract_checks']) for x in results),
                      'harfbuzz':hb.version_string(),'html_pages':10}))

if __name__ == '__main__': main()
