"""Fourth-round local calligraphy audit; reviewed local files, no app changes.

Measure default and ornamental OpenType forms separately. Raw shaping traces and
screen fixtures stay in the output directory; unsupported samples are findings.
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
from test_latin_signatures import SAMPLES as LATIN_SAMPLES, SEQUENCES, shape, signature

SAMPLES = {
    'English core': ('en', 'A calligraphic note: Love, joy and friendship. 0123456789.'),
    **LATIN_SAMPLES,
    'Ornamental capitals': ('en', 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'),
    'Invitation': ('en', 'Ava & William · Élisabeth Rose · Together Forever'),
    'Short verse 1': ('en', 'Where flowers bloom, so does hope.'),
    'Short verse 2': ('en', 'A little light, a little love.'),
    'Repeated letters': ('en', 'aaaa eeee llll oooo · coffee little tomorrow'),
}
FEATURE_TEXTS = {
    'Connections': 'office afflict flourish ffi ffl fi fl ff fj tt st Th ll',
    'Capitals': 'ABCDEFGHIJKLMNOPQRSTUVWXYZ',
    'Lowercase': 'abcdefghijklmnopqrstuvwxyz',
    'Invitation': 'Ava & William · Élisabeth Rose · Together Forever',
    'Kerning': 'AV VA WA To Ty Yo Ta ff fj Qj',
    'Figures': '0123456789 1/2 3/4 1st 2nd 3rd',
}


def fixture(font, dark):
    rows = ''.join(f'<section><h2>{html.escape(label)}</h2><div class="sample" lang="{language}" data-sample="{html.escape(label)}">{html.escape(text)}</div></section>'
                   for label,(language,text) in {**SAMPLES,**SEQUENCES}.items())
    states = ''.join(f'<div class="ink-row" data-state="{state["id"]}" style="font-feature-settings:{html.escape(state["css"],quote=True)}"><span class="ink-text">Ágj Épq Ýj</span><i class="baseline"></i></div>' for state in font['visual_states'])
    variants = ''.join(f'<h2>{state["id"]} · 36px</h2><div class="display" data-variant="{state["id"]}" style="font-feature-settings:{html.escape(state["css"],quote=True)}">Ava &amp; Rose</div>' for state in font['visual_states'])
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';font-src 'self';connect-src 'none';script-src 'none'">
<style>@font-face{{font-family:AuditFace;src:url('/font');font-weight:400;font-display:swap}}
*{{box-sizing:border-box}}body{{margin:0;padding:24px 32px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}h1{{font-size:20px}}h2{{font:12px system-ui;opacity:.7;margin:14px 0 6px}}section{{padding-bottom:12px;border-bottom:1px solid #8884}}
.sample,.prose,.display,.ink-row{{font:400 calc(24px * var(--audit-scale,1))/2.2 AuditFace,system-ui;font-synthesis:none;letter-spacing:normal;overflow-wrap:anywhere;overflow:visible;white-space:pre-line}}
.prose{{font-size:calc(16px * var(--audit-scale,1))}}.display{{font-size:calc(36px * var(--audit-scale,1))}}.ink-row{{font-size:calc(32px * var(--audit-scale,1));white-space:nowrap}}.baseline{{display:inline-block;width:0;height:0;vertical-align:baseline}}
.mixed{{font:16px/2.5 system-ui;overflow-wrap:anywhere}}.mixed span{{font:400 calc(24px * var(--audit-scale,1))/2.2 AuditFace,system-ui;font-synthesis:none}}.display{{padding-inline:12px}}
</style></head><body><h1>{html.escape(font['family'])}</h1><p>{html.escape(font['binary_versions'][0])}</p><p>实际字库和回退分开记录；本机测字，未接入应用。</p>
{variants}<h2>16px prose</h2><div class="prose">A little calligraphic note. Café, naïve, Ångström. Tiếng Việt: Trường, tiếng, ắ ề ữ ộ.</div>
<h2>inline mixed text</h2><div class="mixed">普通正文 <span>Ava &amp; Rose</span>，局部书法。<br>下一行 <span>Ágj Épq Ýj</span>，检查延伸笔画。</div>
<h2>baseline and ink probes</h2>{states}{rows}</body></html>'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest',required=True,type=Path)
    parser.add_argument('--output',required=True,type=Path)
    parser.add_argument('--dependencies',action='append',default=[],type=Path)
    args = parser.parse_args()
    for directory in args.dependencies:
        sys.path.insert(0,str(directory.resolve()))
    import fontTools
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb
    records = json.loads(args.manifest.read_text(encoding='utf-8'))['fonts']
    assert len(records)==2 and {r['family'] for r in records}=={'Beau Rivage','Mea Culpa'}
    refs = reference_sets()
    refs['Greek monotonic letters'] = set(map(ord,'ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρσςτυφχψωΆΈΉΊΌΎΏάέήίόύώΪΫϊϋΐΰ'))
    args.output.mkdir(parents=True,exist_ok=True)
    fonts = []
    case_count = probe_count = 0
    for record in records:
        f = analyze(record,TTFont,sample_texts={k:v[1] for k,v in SAMPLES.items()},sequence_texts={k:v[1] for k,v in SEQUENCES.items()},repertoires=refs)
        with TTFont(record['path']) as tt:
            assert 'fvar' not in tt and f['weight']==400
            cmap = tt.getBestCmap()
            f['tables'] = sorted(tt.keys())
            f['legacy_kern_pairs'] = sum(len(getattr(t,'kernTable',{})) for t in tt['kern'].kernTables) if 'kern' in tt else 0
        face = hb.Face(Path(record['path']).read_bytes())
        font = hb.Font(face)
        hb.ot_font_set_funcs(font)
        font.scale = (face.upem,face.upem)
        cases = {label:shape(hb,font,text,language) for label,(language,text) in {**SAMPLES,**SEQUENCES}.items()}
        tones = ''.join(map(chr,range(0x1EA0,0x1EFA)))
        cases['Vietnamese full NFC'] = shape(hb,font,tones,'vi')
        cases['Vietnamese full NFD'] = shape(hb,font,ud.normalize('NFD',tones),'vi')
        features = {}
        for tag in sorted(set(f['features']) & {'kern','liga','dlig','calt','salt','ss01','ss02','fina','frac','onum','lnum','mark','mkmk'}):
            features[tag] = {}
            for label,text in FEATURE_TEXTS.items():
                off,on = (shape(hb,font,text,features={tag:enabled}) for enabled in (False,True))
                features[tag][label] = {'changes':signature(off)!=signature(on),'off':off,'on':on}
        states = [{'id':'default','css':'normal','features':{}}]
        if 'ss01' in f['features']:
            states.append({'id':'ss01','css':'"ss01" 1','features':{'ss01':True}})
        if 'salt' in f['features']:
            states.append({'id':'salt','css':'"salt" 1','features':{'salt':True}})
        f['visual_states'] = states
        mapped = [chr(cp) for cp in cmap if 0x21<=cp<=0x24F or 0x300<=cp<=0x36F or 0x1E00<=cp<=0x1EFF]
        state_results = {}
        for state in states:
            shaped_cases = {label:shape(hb,font,text,language,state['features']) for label,(language,text) in SAMPLES.items() if label in ('Ornamental capitals','Invitation','Signature','Ascenders and descenders','Central European','Romanian and Baltic','Vietnamese','Classical Latin') or label.startswith('Short verse')}
            shaped_cases['Vietnamese full NFC'] = shape(hb,font,tones,'vi',state['features'])
            shaped_cases['Vietnamese full NFD'] = shape(hb,font,ud.normalize('NFD',tones),'vi',state['features'])
            singles = [shape(hb,font,char,features=state['features']) for char in mapped]
            valid = [c for c in [*singles,*shaped_cases.values()] if c['ink_em'] and c['missing_glyphs']==0]
            # State-specific extents: ornamental alternates can differ greatly.
            state_results[state['id']] = {'cases':shaped_cases,'single_glyph_probes':len(singles),
                'baseline_probe':shape(hb,font,'Ágj Épq Ýj',features=state['features']),
                'extremes':{k:max(valid,key=lambda c:c[k]) for k in ('left_overhang_em','right_overhang_em')},
                'max_case_height_em':max(c['ink_em'][3]-c['ink_em'][1] for c in shaped_cases.values() if c['ink_em'] and c['missing_glyphs']==0)}
            probe_count += len(singles)
            case_count += len(shaped_cases)+1  # Retained baseline_probe is also a shaping call.
        checks = []
        def check(label,condition):
            assert condition,f"{f['family']}: {label}"
            checks.append(label)
        check('ASCII printable 95/95',f['reference_repertoires']['ASCII printable']['covered']==95)
        for label in ('CP1252 codec reference','CP1250 codec reference','CP1254 codec reference','CP1257 codec reference','Vietnamese precomposed tone letters U+1EA0..U+1EF9'):
            c = f['reference_repertoires'][label]
            check(label+' complete',c['covered']==c['total'])
        for label in ('English core','Western Latin','Central European','Turkish','Romanian and Baltic','Vietnamese','Signature','Invitation','Classical Latin','Short verse 1','Short verse 2'):
            check(label+' shapes without missing glyphs',cases[label]['missing_glyphs']==0)
        for left,right in [('Latin NFC','Latin NFD'),('Vietnamese NFC','Vietnamese NFD'),('Vietnamese NFC','Vietnamese alternate order'),('Vietnamese full NFC','Vietnamese full NFD')]:
            check(left+' equals '+right,cases[left]['missing_glyphs']==cases[right]['missing_glyphs']==0 and signature(cases[left])==signature(cases[right]))
        check('Scalar inputs preserved',all(c['scalars']==[f'U+{ord(x):04X}' for x in c['text']] and '\ufffd' not in c['text'] for c in cases.values()))
        check('Finite measurements',all(all(math.isfinite(v) for v in c['ink_em']) for state in state_results.values() for c in state['cases'].values() if c['ink_em']))
        for state_id,state in state_results.items():
            check(state_id+' invitation has no missing glyphs',state['cases']['Invitation']['missing_glyphs']==0)
            left,right = state['cases']['Vietnamese full NFC'],state['cases']['Vietnamese full NFD']
            check(state_id+' Vietnamese NFC/NFD equivalent',left['missing_glyphs']==right['missing_glyphs']==0 and signature(left)==signature(right))
        if f['family']=='Beau Rivage':
            check('ss01 changes capitals',features['ss01']['Capitals']['changes'])
            check('salt changes invitation',features['salt']['Invitation']['changes'])
        f['shaping'] = {'cases':cases,'feature_comparisons':features,'visual_states':state_results}
        f['native_browser_labels'] = ['English core','Western Latin','Vietnamese','Latin NFC','Latin NFD','Vietnamese NFD','Invitation']
        f['passed_checks'] = checks
        for dark in (False,True):
            (args.output/f'{len(fonts)}-{"dark" if dark else "light"}.html').write_text(fixture(f,dark),encoding='utf-8',newline='\n')
        fonts.append(f)
        case_count += len(cases)+2*sum(len(pairs) for pairs in features.values())
    result = {'profile':'latin-calligraphy-round4','fonttools':fontTools.__version__,'uharfbuzz':hb.__version__,'harfbuzz':hb.version_string(),
              'unicode_database':ud.unidata_version,'shaping_case_count':case_count,'single_glyph_probe_count':probe_count,'fonts':fonts}
    (args.output/'coverage.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(json.dumps({'files':len(fonts),'shaping_cases':case_count,'single_glyph_probes':probe_count,'passed_checks':sum(len(f['passed_checks']) for f in fonts)}))


if __name__=='__main__':
    main()
