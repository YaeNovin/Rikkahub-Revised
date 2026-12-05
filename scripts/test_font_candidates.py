"""Audit downloaded test fonts; never copy them into application resources.

Requires FontTools. Input: {"fonts":[{"file":...,"path":...,"sha256":...,...}]}.
Uses Unicode scalars, preserves NFC/NFD and variation sequences, and emits local HTML fixtures.
"""
import argparse
import hashlib
import html
import json
from pathlib import Path
import sys
import unicodedata as ud

SAMPLES = {
    'Latin': 'Café naïve Ångström Straße Ελληνικά Привет',
    'Simplified Chinese': '春风又绿江南岸，明月何时照我还。汉语学习，龙马精神，简体字测试。',
    'Traditional Chinese': '春風又綠江南岸，明月何時照我還。臺灣學習，龍馬精神，繁體字測試。',
    'Traditional regional forms': '真眞 為爲 緒緖 裏裡 台臺 里裏 邊邉 骨直令道返',
    'Taiwan and Hong Kong': '臺灣閩南語，粵語嘅噉啲冇喺嚟，香港裏嘅𠮷祥。',
    'Bopomofo': 'ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦㄧㄨㄩˊˇˋ˙',
    'Japanese': '春の海、ひねもすのたり。日本語を学ぶ。ひらがな カタカナ ゐゑヰヱ ゔヷヸヹヺ。',
    'Punctuation': '，。、；：「」『』〈〉《》【】〔〕（）［］！？・〜…—',
    'Legacy punctuation and repeats': '\u2016\u2225\uff5e\u301c\u3000ヾヽゝゞ',
    'Fullwidth Latin': 'ＡＢＣａｂｃｌＬ１２３',
    'Rare and supplementary Han': '\U00020bb7\U00029e3d\U00020000\U0002a6a5龘麤髙﨑',
    'Historic kana': '\U0001b000\U0001b001\U0001b006\U0001b11f',
    'IPA and math': '/t\u0361ʃ/ /ə/ /ɹ/ ∫∑∏ x² H₂O →⇒⟶',
    'Emoji and artistic Unicode': '𝓐 𝔄 𝔸 🫫 👩🏽\u200d💻',
}
SEQUENCES = {
    'Latin NFC': 'é', 'Latin NFD': 'e\u0301',
    'Kana NFC': 'が', 'Kana NFD': 'か\u3099', 'Halfwidth voiced kana': 'ｶﾞ',
    'Han IVS': '辻\U000e0100', 'Han alternate IVS': '葛\U000e0100',
    'Emoji ZWJ': '👩🏽\u200d💻', 'Text presentation': '❤\ufe0e', 'Emoji presentation': '❤\ufe0f',
}

def scalar_label(cp):
    return {'character': chr(cp), 'codepoint': f'U+{cp:04X}', 'name': ud.name(chr(cp), 'UNASSIGNED')}

def variation_selector(cp):
    return 0xFE00 <= cp <= 0xFE0F or 0xE0100 <= cp <= 0xE01EF

def visible_scalars(text):
    return {ord(c) for c in text if not c.isspace() and ud.category(c) not in ('Cc', 'Cf') and not variation_selector(ord(c))}

def reference_repertoires():
    """Codec-decoded reference sets, not claims of national-standard conformance."""
    sets = {'GB2312 codec repertoire': set(), 'JIS X 0208 via iso2022_jp codec': set(),
            'CP932 non-private-use codec repertoire': set()}
    for first in range(0xA1, 0xFF):
        for last in range(0xA1, 0xFF):
            try: text = bytes((first, last)).decode('gb2312')
            except UnicodeDecodeError: continue
            sets['GB2312 codec repertoire'].update(map(ord, text))
    for first in range(0x21, 0x7F):
        for last in range(0x21, 0x7F):
            try: text = (b'\x1b$B'+bytes((first, last))+b'\x1b(B').decode('iso2022_jp')
            except UnicodeDecodeError: continue
            sets['JIS X 0208 via iso2022_jp codec'].update(map(ord, text))
    for first in list(range(0x81, 0xA0))+list(range(0xE0, 0xFD)):
        for last in list(range(0x40, 0x7F))+list(range(0x80, 0xFD)):
            try: text = bytes((first, last)).decode('cp932')
            except UnicodeDecodeError: continue
            if len(text) == 1 and ud.category(text) != 'Co':
                sets['CP932 non-private-use codec repertoire'].add(ord(text))
    for codec in ('big5', 'big5hkscs'):
        points = set()
        for first in range(0x81, 0xFF):
            for last in list(range(0x40, 0x7F))+list(range(0xA1, 0xFF)):
                try: text = bytes((first, last)).decode(codec)
                except UnicodeDecodeError: continue
                points.update(map(ord, text))
        sets[f'{codec.upper()} codec repertoire'] = points
    return sets

REFERENCE_SETS = reference_repertoires()

def analyze(record, TTFont, *, sample_texts=None, sequence_texts=None, repertoires=None):
    sample_texts = SAMPLES if sample_texts is None else sample_texts
    sequence_texts = SEQUENCES if sequence_texts is None else sequence_texts
    repertoires = REFERENCE_SETS if repertoires is None else repertoires
    path = Path(record['path'])
    raw = path.read_bytes()
    assert hashlib.sha256(raw).hexdigest() == record['sha256'], path
    font = TTFont(path, lazy=True)
    try:
        cmap = {cp: glyph for cp, glyph in (font.getBestCmap() or {}).items() if glyph != '.notdef'}
        assert not any(0xD800 <= cp <= 0xDFFF for cp in cmap), 'Surrogates in cmap'
        def names(name_id):
            return sorted({entry.toUnicode() for entry in font['name'].names if entry.nameID == name_id})
        tables = font['cmap'].tables
        uvs = {}
        for table in tables:
            if table.format == 14:
                for selector, entries in table.uvsDict.items():
                    for base, glyph in entries:
                        uvs[(base, selector)] = glyph or cmap.get(base)
        features = sorted({feature.FeatureTag for tag in ('GSUB', 'GPOS') if tag in font
                           for feature in getattr(font[tag].table.FeatureList, 'FeatureRecord', [])})
        samples = {}
        for label, text in sample_texts.items():
            points = visible_scalars(text)
            samples[label] = {'text': text, 'total': len(points), 'covered': len(points & cmap.keys()),
                              'missing': [scalar_label(cp) for cp in sorted(points - cmap.keys())]}
        sequences = {}
        for label, text in sequence_texts.items():
            points = list(map(ord, text))
            variants = [{'base': f'U+{points[i-1]:04X}', 'selector': f'U+{cp:04X}',
                         'explicit_mapping': (points[i-1], cp) in uvs} for i, cp in enumerate(points) if i and variation_selector(cp)]
            sequences[label] = {'text': text, 'scalars': [f'U+{cp:04X}' for cp in points],
                                'missing': [scalar_label(cp) for cp in sorted(visible_scalars(text) - cmap.keys())],
                                'variations': variants}
        for index, ((base, selector), glyph) in enumerate(sorted(uvs.items())[:3]):
            sequences[f'Font-declared UVS {index+1}'] = {
                'text': chr(base)+chr(selector), 'scalars': [f'U+{base:04X}', f'U+{selector:04X}'],
                'missing': [], 'variations': [{'base': f'U+{base:04X}', 'selector': f'U+{selector:04X}',
                                               'explicit_mapping': True, 'glyph': glyph}],
            }
        os2 = font['OS/2']
        regional_pairs = {}
        for pair in ('真眞', '為爲', '緒緖', '裏裡', '台臺', '邊邉'):
            glyphs = [cmap.get(ord(character)) for character in pair]
            regional_pairs[pair] = {'glyph_names': glyphs, 'same_glyph': all(glyphs) and glyphs[0] == glyphs[1]}
        return {**record, 'family_names': names(1), 'subfamily_names': names(2), 'postscript_names': names(6), 'binary_versions': names(5),
                'glyphs': font['maxp'].numGlyphs, 'unicode_mappings': len(cmap),
                'supplementary_mappings': sum(cp > 0xFFFF for cp in cmap),
                'cmap_formats': sorted({table.format for table in tables}), 'uvs_mappings': len(uvs),
                'features': features, 'weight': os2.usWeightClass,
                'metrics': {'units_per_em': font['head'].unitsPerEm, 'hhea_ascent': font['hhea'].ascent,
                            'hhea_descent': font['hhea'].descent, 'typo_ascent': os2.sTypoAscender,
                            'typo_descent': os2.sTypoDescender, 'typo_line_gap': os2.sTypoLineGap},
                'reference_repertoires': {label: {'total': len(points), 'covered': len(points & cmap.keys()),
                    'missing': [scalar_label(cp) for cp in sorted(points - cmap.keys())]} for label, points in repertoires.items()},
                'regional_pairs': regional_pairs, 'samples': samples, 'sequences': sequences}
    finally:
        font.close()

def page(record, index, dark):
    # font-size-adjust deliberately omitted: inspect the actual font metrics.
    css = f"@font-face{{font-family:AuditFace;src:url('/fonts/{index}');font-display:swap}}"
    def language(label):
        if label in ('Traditional Chinese', 'Traditional regional forms', 'Taiwan and Hong Kong', 'Bopomofo'): return 'zh-Hant'
        if label in ('Japanese', 'Historic kana', 'Kana NFC', 'Kana NFD', 'Halfwidth voiced kana'): return 'ja'
        return 'zh-Hans'
    rows = ''.join(f'<section><h2>{html.escape(label)}</h2><div class="sample" lang="{language(label)}" data-sample="{html.escape(label)}">{html.escape(case["text"])}</div></section>'
                   for label, case in {**record['samples'], **record['sequences']}.items())
    payload = html.escape('𠮷 e\u0301 か\u3099 辻\U000e0100 𝓐 👩🏽\u200d💻')
    return f'''<!doctype html><html lang="zh"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; font-src 'self'; img-src 'none'; connect-src 'none'; script-src 'none'">
<style>{css}
body{{background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};margin:20px;font:14px system-ui}}
h1{{font-size:20px}}h2{{font-size:13px;color:{'#b8c6db' if dark else '#405674'};margin:16px 0 5px}}
.sample,.vertical,.rich{{font-family:AuditFace,system-ui;font-size:22px;line-height:1.8;overflow-wrap:anywhere}}
.small{{font-size:16px}}.vertical{{writing-mode:vertical-rl;height:280px;border:1px solid #888;padding:12px;line-height:2.5}}
rt{{font-size:.5em}}section{{border-bottom:1px solid #8884;padding-bottom:6px}}
</style></head><body><h1>{html.escape(record['file'])}</h1><p>{html.escape(' / '.join(record['binary_versions']))}</p>
{rows}<h2>16px body and Ruby</h2><div class="rich small">普通正文 <ruby>漢字<rt>かんじ</rt></ruby>，<ruby>春風<rt>chūn fēng</rt></ruby>。{payload}</div>
<h2>Vertical punctuation and Ruby</h2><div class="vertical">「<ruby>古語<rt>こご</rt></ruby>」の春。<br>天地玄黃、宇宙洪荒。<br>ｶﾞ が が。</div>
</body></html>'''

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--dependencies', type=Path)
    args = parser.parse_args()
    if args.dependencies: sys.path.insert(0, str(args.dependencies.resolve()))
    from fontTools.ttLib import TTFont
    import fontTools
    records = json.loads(args.manifest.read_text(encoding='utf-8'))['fonts']
    assert records and all('error' not in record for record in records), 'Download errors remain'
    args.output.mkdir(parents=True, exist_ok=True)
    results = [analyze(record, TTFont) for record in records]
    for index, record in enumerate(results):
        for dark in (False, True):
            (args.output/f'{index}-{"dark" if dark else "light"}.html').write_text(page(record, index, dark), encoding='utf-8')
    report = {'unicode_database': ud.unidata_version, 'fonttools': fontTools.__version__,
              'scope': 'Local desktop font binary and browser fixtures, not Android integration', 'fonts': results}
    (args.output/'coverage.json').write_text(json.dumps(report, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
    print(json.dumps({'fonts': len(results), 'pages': len(results)*2, 'fonttools': fontTools.__version__}))

if __name__ == '__main__': main()
