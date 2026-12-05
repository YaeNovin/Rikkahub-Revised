"""Third-round local brush-font audit; no downloads or application changes.

Reuses the reviewed cmap analyzer and HarfBuzz measurements from earlier rounds.
Unsupported repertoires remain findings; only specified core behavior is asserted.
"""
import argparse
import html
import json
import math
from pathlib import Path
import sys
import unicodedata as ud

from test_font_candidates import analyze
from test_latin_handwriting import reference_sets
from test_latin_signatures import SAMPLES as LATIN_SAMPLES, SEQUENCES as LATIN_SEQUENCES, shape, signature

SAMPLES = {
    'English core': ('en', 'Brush lettering: A little handwritten note. HELLO! 0123456789.'),
    **LATIN_SAMPLES,
    'Repeated letters': ('en', 'aaaa bbbb eeee llll oooo · balloon coffee little tomorrow · AA EE OO'),
    'Thai prose': ('th', 'ภาษาไทย: สวัสดีครับ เรียนภาษาไทยด้วยลายมือ'),
    'Thai vowels': ('th', 'กิ กี กึ กื กุ กู กั กํ ก่ ก้ ก๊ ก๋ เก แก โก ใก ไก'),
    'Thai stacked marks': ('th', 'กิ่ กี้ กึ๊ กื๋ กุ่ กู้ ปี่ ปิ่ ฝี่ ฟิ้'),
    'Thai descenders': ('th', 'ญู ฐู ฎุ ฏุ ฐิ ปู่ ญุ ฤๅ ฦๅ'),
    'Thai sara am': ('th', 'กำ ก่ำ น้ำ ช้ำ น้ำใจ'),
    'Thai numbers and punctuation': ('th', '๐๑๒๓๔๕๖๗๘๙ ฿ ๆ ฯ ๏ ๚ ๛'),
    'Thai and Latin mixed': ('th', 'ภาษาไทย Café 2026: กิ่ กุ้ น้ำ · Tiếng Việt'),
    'Thai wrapping': ('th', 'ภาษาไทยเป็นภาษาที่สวยงามการเขียนด้วยลายมือช่วยให้ข้อความดูเป็นธรรมชาติและอ่านได้ง่าย'),
}
SEQUENCES = {
    **LATIN_SEQUENCES,
    'Thai sara am encoded': ('th', 'น้ำ'),
    'Thai sara am expanded': ('th', 'น\u0e49\u0e4d\u0e32'),
    'Thai tone order probe': ('th', 'น\u0e4d\u0e49\u0e32'),
    'Thai tone on upper vowel': ('th', 'กิ่'),
    'Thai tone on lower vowel': ('th', 'กุ้'),
}
FEATURE_TEXTS = {
    'Latin connections': ('en', 'office afflict flourish ffi ffl fi fl ff fj tt st Th ll'),
    'Repeated forms': ('en', 'aaaa eeee oooo balloon coffee little tomorrow'),
    'Kerning': ('en', 'AV VA WA To Ty Yo Ta ff fj Qj'),
    'Numbers': ('en', '0123456789 1/2 3/4 1st 2nd 3rd'),
    'Thai marks': ('th', 'กิ่ กี้ กุ้ ญู ฐู น้ำ'),
}


def fixture(font, dark):
    rows = ''.join(f'<section><h2>{html.escape(label)}</h2><div class="sample" data-sample="{html.escape(label)}" lang="{language}">{html.escape(text)}</div></section>'
                   for label, (language, text) in {**SAMPLES, **SEQUENCES}.items())
    thai_probe = '<div class="ink-row" lang="th"><span class="ink-text">กิ่ กุ้ น้ำ ญู</span><i class="baseline"></i></div>' if font['family'] == 'Sriracha' else ''
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';font-src 'self';connect-src 'none';script-src 'none'">
<style>@font-face{{font-family:AuditFace;src:url('/font');font-weight:400;font-display:swap}}
*{{box-sizing:border-box}}body{{margin:24px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}h1{{font-size:20px}}h2{{font:12px system-ui;opacity:.7;margin:14px 0 6px}}section{{padding-bottom:12px;border-bottom:1px solid #8884}}
.sample,.prose,.ink-row,.display{{font:400 calc(24px * var(--audit-scale,1))/1.9 AuditFace,system-ui;font-synthesis:none;letter-spacing:normal;overflow-wrap:anywhere;overflow:visible}}
.prose{{font-size:calc(16px * var(--audit-scale,1))}}.display{{font-size:calc(36px * var(--audit-scale,1))}}.ink-row{{font-size:calc(32px * var(--audit-scale,1));white-space:nowrap}}.baseline{{display:inline-block;width:0;height:0;vertical-align:baseline}}.mixed{{font:16px/2.2 system-ui;overflow-wrap:anywhere}}.mixed span{{font:400 calc(24px * var(--audit-scale,1))/1.9 AuditFace,system-ui;font-synthesis:none}}
</style></head><body><h1>{html.escape(font['family'])}</h1><p>{html.escape(font['binary_versions'][0])}</p><p>本机原字库与系统回退分别记录；未接入应用。</p>
<h2>36px display</h2><div class="display">Brush &amp; Notes</div>
<h2>16px prose</h2><div class="prose" lang="en">A little handwritten note. Café, naïve, Ångström. The quick brown fox jumps over the lazy dog.</div>
<h2>16px Thai prose / fallback</h2><div class="prose" lang="th">ภาษาไทย: สวัสดีครับ กิ่ กุ้ น้ำ ญู ฐู เรียนภาษาไทยด้วยลายมือ</div>
<h2>inline mixed text</h2><div class="mixed">普通正文 <span>Brush &amp; Notes</span>，局部字体。<br>下一行 <span>Ágj Épq Ýj</span>，检查笔画。</div>
<h2>baseline and ink</h2><div class="ink-row"><span class="ink-text">Ágj Épq Ýj</span><i class="baseline"></i></div>{thai_probe}{rows}</body></html>'''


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
    assert len(records) == 3 and {r['family'] for r in records} == {'Sriracha', 'Caveat Brush', 'Courgette'}
    refs = reference_sets()
    refs['Thai assigned Unicode block'] = {cp for cp in range(0xE00, 0xE80) if ud.name(chr(cp), '').startswith('THAI')}
    refs['Greek monotonic letters'] = set(map(ord, 'ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρσςτυφχψωΆΈΉΊΌΎΏάέήίόύώΪΫϊϋΐΰ'))
    args.output.mkdir(parents=True, exist_ok=True)
    fonts = []
    case_count = probe_count = 0
    for record in records:
        f = analyze(record, TTFont, sample_texts={k:v[1] for k,v in SAMPLES.items()},
                    sequence_texts={k:v[1] for k,v in SEQUENCES.items()}, repertoires=refs)
        with TTFont(record['path']) as tt:
            assert 'fvar' not in tt and f['weight'] == 400
            cmap = tt.getBestCmap()
            f['legacy_kern_pairs'] = sum(len(getattr(table, 'kernTable', {})) for table in tt['kern'].kernTables) if 'kern' in tt else 0
            f['tables'] = sorted(tt.keys())
        face = hb.Face(Path(record['path']).read_bytes())
        font = hb.Font(face)
        hb.ot_font_set_funcs(font)
        font.scale = (face.upem, face.upem)
        cases = {label:shape(hb,font,text,language) for label,(language,text) in {**SAMPLES,**SEQUENCES}.items()}
        tones = ''.join(map(chr,range(0x1EA0,0x1EFA)))
        cases['Vietnamese full NFC'] = shape(hb,font,tones,'vi')
        cases['Vietnamese full NFD'] = shape(hb,font,ud.normalize('NFD',tones),'vi')
        changes = {}
        feature_tags = set(f['features']) & {'liga','dlig','kern','locl','mark','mkmk','frac','ordn','sups','sinf','subs'}
        if f['legacy_kern_pairs']:
            feature_tags.add('kern')
        for tag in sorted(feature_tags):
            changes[tag] = {}
            for label,(language,text) in FEATURE_TEXTS.items():
                off,on = (shape(hb,font,text,language,{tag:enabled}) for enabled in (False,True))
                changes[tag][label] = {'changes':signature(off)!=signature(on),'off':off,'on':on}
        isolated_dlig = None
        if 'dlig' in feature_tags:
            off,on = (shape(hb,font,'fi fl ft tt','en',{'liga':False,'dlig':enabled}) for enabled in (False,True))
            isolated_dlig = {'changes':signature(off)!=signature(on),'off':off,'on':on}
        singles = [shape(hb,font,chr(cp),'th' if 0xE00<=cp<=0xE7F else 'en') for cp in cmap
                   if 0x21<=cp<=0x24F or 0x300<=cp<=0x36F or 0x1E00<=cp<=0x1EFF or 0xE00<=cp<=0xE7F]
        valid = [p for p in [*singles,*cases.values()] if p['ink_em'] and p['missing_glyphs']==0]
        checks = []
        def check(label, condition):
            assert condition, f"{f['family']}: {label}"
            checks.append(label)
        check('ASCII printable 95/95', f['reference_repertoires']['ASCII printable']['covered']==95)
        for label in ('English core','Western Latin','Signature'):
            check(label+' shapes without missing glyphs',cases[label]['missing_glyphs']==0)
        check('Latin NFC/NFD equivalent',cases['Latin NFC']['missing_glyphs']==cases['Latin NFD']['missing_glyphs']==0 and signature(cases['Latin NFC'])==signature(cases['Latin NFD']))
        check('Scalar inputs preserved',all(c['scalars']==[f'U+{ord(x):04X}' for x in c['text']] and '\ufffd' not in c['text'] for c in cases.values()))
        check('Finite ink and advance measurements',all(all(math.isfinite(v) for v in c['ink_em']) and math.isfinite(c['advance_em']) for c in valid))
        check('Only static native weight 400', f['weight']==400)
        for label in ('CP1252 codec reference','CP1250 codec reference','CP1254 codec reference','CP1257 codec reference'):
            c = f['reference_repertoires'][label]
            check(label+' complete',c['covered']==c['total'])
        if f['family']=='Sriracha':
            for label in ('Vietnamese precomposed tone letters U+1EA0..U+1EF9','Thai assigned Unicode block'):
                c = f['reference_repertoires'][label]
                check(label+' complete',c['covered']==c['total'])
            for label in SAMPLES.keys() | SEQUENCES.keys():
                if label.startswith('Thai'):
                    check(label+' shapes without missing glyphs',cases[label]['missing_glyphs']==0)
            for left,right in [('Vietnamese NFC','Vietnamese NFD'),('Vietnamese NFC','Vietnamese alternate order'),('Vietnamese full NFC','Vietnamese full NFD')]:
                check(left+' equivalent to '+right,cases[left]['missing_glyphs']==cases[right]['missing_glyphs']==0 and signature(cases[left])==signature(cases[right]))
            check('Thai mkmk affects stacked-mark sample',changes['mkmk']['Thai marks']['changes'])
            check('Discretionary ligatures work with liga off',isolated_dlig['changes'])
        f['shaping'] = {'cases':cases,'feature_comparisons':changes,
                        'isolated_dlig':isolated_dlig,
                        'extremes':{k:max(valid,key=lambda c:c[k]) for k in ('left_overhang_em','right_overhang_em')},
                        'max_supported_case_ink_height_em':max(c['ink_em'][3]-c['ink_em'][1] for c in cases.values() if c['ink_em'] and c['missing_glyphs']==0),
                        'single_glyph_probes':len(singles)}
        f['passed_checks'] = checks
        # This records an expectation to test in Chromium, not a claim that
        # missing cmap combining marks force fallback before shaping.
        f['native_browser_labels'] = [k for k in ('English core','Western Latin','Latin NFC','Latin NFD','Vietnamese','Vietnamese NFD','Thai prose','Thai stacked marks','Thai sara am encoded') if cases[k]['missing_glyphs']==0]
        for dark in (False,True):
            (args.output/f'{len(fonts)}-{"dark" if dark else "light"}.html').write_text(fixture(f,dark),encoding='utf-8',newline='\n')
        fonts.append(f)
        case_count += len(cases)+2*sum(len(p) for p in changes.values())+(2 if isolated_dlig else 0)
        probe_count += len(singles)
    result = {'profile':'latin-brush-round3','fonttools':fontTools.__version__,'uharfbuzz':hb.__version__,'harfbuzz':hb.version_string(),
              'unicode_database':ud.unidata_version,'shaping_case_count':case_count,'single_glyph_probe_count':probe_count,'fonts':fonts}
    (args.output/'coverage.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(json.dumps({'files':len(fonts),'shaping_cases':case_count,'single_glyph_probes':probe_count,'passed_checks':sum(len(f['passed_checks']) for f in fonts)}))


if __name__=='__main__':
    main()
