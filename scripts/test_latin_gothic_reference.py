"""Local round 5: blackletter appearance versus extended-Latin reading support.

Reviewed local files only; tests preserve Unicode and keep font fallback separate.
All native static faces and selected Literata axis values are inspected.
"""
import argparse
import hashlib
import html
import json
import math
from pathlib import Path
import re
import sys
import unicodedata as ud

from test_font_candidates import analyze
from test_latin_handwriting import reference_sets
from test_latin_signatures import SAMPLES as LATIN_SAMPLES, SEQUENCES, shape, signature

SAMPLES = {
    'English core': ('en', 'Reading across centuries: A little book, a new story. 0123456789.'),
    **LATIN_SAMPLES,
    'Long s and Fraktur': ('de', 'Fraktur: Straße, ſtark, ſchön, Bücher, groß.'),
    'Required Fraktur ligatures': ('de', 'ch ck ſt tz'),
    'Regular ligatures': ('de', 'fi fl ff ffi ffl'),
    'Historical contraction': ('de', 'mm nn · m̄ n̄'),
    'Medieval abbreviation letters': ('la', 'ſ ꝑ ꝓ ꝗ ꝙ ꝛ ꝝ ꝯ ꝰ ꝵ ꝶ ꝷ Ꝺ ꝺ ꞇ ꞃ ꞅ Ꝋ ꝋ Ꝏ ꝏ þ ð ƿ ȝ'),
    'Superscript combining letters': ('la', 'aͤ oͤ uͤ · aͣ eͥ oͦ uͧ'),
    'Long reading': ('en', 'Every book carries a history of its own. Reading a page should feel calm and clear; a decorative heading can add character while the body remains easy to follow.'),
}
FEATURE_TEXTS = {
    'Latin ligatures': ('en', 'office affine fi fl ffi ffl ft st ct'),
    'Fraktur required': ('de', 'ch ck ſt tz'),
    'Historical contraction': ('de', 'mm nn m̄ n̄'),
    'Small caps': ('en', 'Reading Across Centuries ABC xyz'),
    'Kerning': ('en', 'AV VA WA To Ty Yo Ta'),
    'Figures': ('en', '0123456789 1111 8888 1/2 3/4 1st 2nd'),
}


def metadata_faces(root, family):
    path = root/'build/font-expansion-20261204/latin-metadata'/f'ofl__{family["slug"]}__METADATA.pb'
    raw = path.read_bytes()
    assert hashlib.sha256(raw).hexdigest()==family['metadata_sha256']
    result = {}
    for block in re.findall(r'fonts\s*\{(.*?)\n\}',raw.decode('utf-8'),re.S):
        filename = re.search(r'filename:\s*"([^"]+)"',block).group(1)
        result[filename] = {'weight':int(re.search(r'weight:\s*(\d+)',block).group(1)),
                            'style':re.search(r'style:\s*"([^"]+)"',block).group(1)}
    return result


def fixture(file, instance, dark):
    weight,style = instance['css_weight'],file['style']
    variation = ','.join(f'"{k}" {v:g}' for k,v in instance['variations'].items()) or 'normal'
    font_rule = f'font: {style} {weight} calc(24px * var(--audit-scale,1))/1.9 AuditFace,system-ui;font-synthesis:none;font-optical-sizing:none;font-variation-settings:{variation};letter-spacing:normal;overflow-wrap:anywhere;overflow:visible'
    rows = ''.join(f'<section><h2>{html.escape(label)}</h2><div class="sample" lang="{language}" data-sample="{html.escape(label)}">{html.escape(text)}</div></section>' for label,(language,text) in {**SAMPLES,**SEQUENCES}.items())
    fraktur = '''<h2>Ligatures: normal / letter-spacing</h2><div class="sample" data-fraktur="normal">ch ck ſt tz fi fl</div><div class="sample" data-fraktur="spaced" style="letter-spacing:.15em">ch ck ſt tz fi fl</div><h2>Historical contraction: hlig</h2><div class="sample" style="font-feature-settings:&quot;hlig&quot; 1">mm nn</div>''' if file['family']=='UnifrakturMaguntia' else ''
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';font-src 'self';script-src 'none';connect-src 'none'">
<style>@font-face{{font-family:AuditFace;src:url('/font');font-style:{style};font-weight:{file['css_weight_range']};font-display:swap}}
*{{box-sizing:border-box}}body{{margin:0;padding:24px 28px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}h1{{font-size:18px}}h2{{font:12px system-ui;opacity:.7;margin:14px 0 6px}}section{{padding-bottom:12px;border-bottom:1px solid #8884}}
.sample,.prose,.ink-row,.title{{{font_rule}}}.prose{{font-size:calc(16px * var(--audit-scale,1))}}.title{{font-size:calc(32px * var(--audit-scale,1))}}.ink-row{{font-size:calc(28px * var(--audit-scale,1));white-space:nowrap}}.baseline{{display:inline-block;width:0;height:0;vertical-align:baseline}}.mixed{{font:16px/2.2 system-ui;overflow-wrap:anywhere}}.mixed span{{{font_rule}}}
</style></head><body><h1>{html.escape(file['family'])} · {html.escape(instance['label'])}</h1><p>{html.escape(file['binary_versions'][0].strip())}</p><p>原字库、系统回退分别记录；本机测字，未接入应用。</p>
<h2>32px title</h2><div class="title">Books &amp; Stories</div><h2>16px reading</h2><div class="prose">Every book carries a history of its own. Café, naïve, Ångström. Lingua Latīna: ā ē ī ō ū ȳ.</div>
<h2>Inline mixed text</h2><div class="mixed">普通正文 <span>Books &amp; Stories</span>，局部字体。<br>下一行 <span>Ágj Épq Ýj</span>，检查笔画。</div>
<h2>Baseline / ink</h2><div class="ink-row"><span class="ink-text">Ágj Épq Ýj</span><i class="baseline"></i></div>{fraktur}{rows}</body></html>'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest',required=True,type=Path)
    parser.add_argument('--output',required=True,type=Path)
    parser.add_argument('--dependencies',action='append',default=[],type=Path)
    args = parser.parse_args()
    for directory in args.dependencies:sys.path.insert(0,str(directory.resolve()))
    import fontTools
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb
    root = Path(__file__).resolve().parents[1]
    catalog = json.loads((root/'docs/font-candidates-latin-20261204.json').read_text(encoding='utf-8'))['families']
    records = json.loads(args.manifest.read_text(encoding='utf-8'))['fonts']
    assert len(records)==18 and {r['family'] for r in records}=={'Pirata One','UnifrakturMaguntia','Literata','Alegreya Sans'}
    args.output.mkdir(parents=True,exist_ok=True)
    refs = reference_sets()
    refs['Greek monotonic letters'] = set(map(ord,'ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρσςτυφχψωΆΈΉΊΌΎΏάέήίόύώΪΫϊϋΐΰ'))
    refs['Medieval selected letters'] = set(map(ord,'ſꝑꝓꝗꝙꝛꝝꝯꝰꝵꝶꝷꝹꝺꞇꞃꞅꝊꝋꝎꝏþðƿȝ'))
    refs['IPA selected symbols'] = set(map(ord,'ɑɐɒæɓβɔɕçɗɖðʒəɚɛɜɡɣɪɫɬɭɲŋɳɴøɵœɸɹɺɾʀʁɽʃʈθʊʋχʎʏʔʕ͡'))
    refs['Combining Latin small letters U+0363..036F'] = set(range(0x363,0x370))
    files,instances = [],[]
    shaping_count = probe_count = 0
    for record in records:
        family = next(c for c in catalog if c['name']==record['family'])
        meta = metadata_faces(root,family)[record['file']]
        f = analyze(record,TTFont,sample_texts={k:v[1] for k,v in SAMPLES.items()},sequence_texts={k:v[1] for k,v in SEQUENCES.items()},repertoires=refs)
        with TTFont(record['path']) as tt:
            cmap = tt.getBestCmap()
            f.update(style=meta['style'],metadata_weight=meta['weight'],tables=sorted(tt.keys()),
                     variable_ps_prefixes=sorted({n.toUnicode() for n in tt['name'].names if n.nameID==25}),
                     axes=[{'tag':a.axisTag,'min':a.minValue,'default':a.defaultValue,'max':a.maxValue} for a in tt['fvar'].axes] if 'fvar' in tt else [])
            assert bool(tt['OS/2'].fsSelection&1)==(meta['style']=='italic')
            if f['family']=='UnifrakturMaguntia':
                f['embedded_license_is_ofl'] = any('SIL Open Font License' in n.toUnicode() for n in tt['name'].names if n.nameID==13)
        defaults = {a['tag']:a['default'] for a in f['axes']}
        configs = [('default',defaults,meta['weight'])]
        if f['axes']:
            assert f['axes']==[{'tag':'opsz','min':7.0,'default':12.0,'max':72.0},{'tag':'wght','min':200.0,'default':400.0,'max':900.0}]
            configs += [('weight-min',{**defaults,'wght':200},200),('weight-max',{**defaults,'wght':900},900),
                        ('opsz-min',{**defaults,'opsz':7},400),('opsz-max',{**defaults,'opsz':72},400),('bold',{**defaults,'wght':700},700)]
            f['css_weight_range'] = '200 900'
        else:f['css_weight_range']=str(meta['weight'])
        face = hb.Face(Path(record['path']).read_bytes())
        font = hb.Font(face)
        hb.ot_font_set_funcs(font);font.scale=(face.upem,face.upem)
        if defaults:font.set_variations(defaults)
        features = {}
        for tag in sorted(set(f['features']) & {'liga','rlig','hlig','dlig','kern','smcp','c2sc','onum','lnum','tnum','pnum','frac','zero','ss01','ss02','ss03','ss04','ss05','locl'}):
            features[tag] = {}
            for label,(language,text) in FEATURE_TEXTS.items():
                off,on = (shape(hb,font,text,language,{tag:enabled}) for enabled in (False,True))
                features[tag][label]={'changes':signature(off)!=signature(on),'off':off,'on':on}
                shaping_count+=2
        f['feature_comparisons']=features
        if f['family']=='UnifrakturMaguntia':
            f['fraktur_contract']={
                'required_default':shape(hb,font,'ch ck ſt tz','de'),
                'required_liga_off':shape(hb,font,'ch ck ſt tz','de',{'liga':False}),
                'required_all_off':shape(hb,font,'ch ck ſt tz','de',{'liga':False,'rlig':False}),
                'regular_default':shape(hb,font,'fi fl ff','de'),
                'regular_liga_off':shape(hb,font,'fi fl ff','de',{'liga':False}),
                'hlig_off':shape(hb,font,'mm nn','de',{'hlig':False}),
                'hlig_on':shape(hb,font,'mm nn','de',{'hlig':True}),
                'zwj':shape(hb,font,'c\u200dh f\u200di ſ\u200dt','de'),
                'zwnj':shape(hb,font,'c\u200ch f\u200ci ſ\u200ct','de')}
            shaping_count+=len(f['fraktur_contract'])
        file_index=len(files)
        files.append(f)
        for label,variation,css_weight in configs:
            if variation:font.set_variations(variation)
            cases={k:shape(hb,font,text,language) for k,(language,text) in {**SAMPLES,**SEQUENCES}.items()}
            tones=''.join(map(chr,range(0x1EA0,0x1EFA)))
            cases['Vietnamese full NFC']=shape(hb,font,tones,'vi')
            cases['Vietnamese full NFD']=shape(hb,font,ud.normalize('NFD',tones),'vi')
            mapped=[chr(cp) for cp in cmap if 0x21<=cp<=0x24F or 0x300<=cp<=0x36F or 0x1E00<=cp<=0x1EFF]
            singles=[shape(hb,font,c) for c in mapped]
            valid=[c for c in [*singles,*cases.values()] if c['ink_em'] and c['missing_glyphs']==0]
            check_names=[]
            def check(name,condition):
                assert condition,f"{f['file']} {label}: {name}"
                check_names.append(name)
            check('ASCII printable 95/95',f['reference_repertoires']['ASCII printable']['covered']==95)
            check('English core no missing glyphs',cases['English core']['missing_glyphs']==0)
            check('Latin NFC/NFD equivalent',cases['Latin NFC']['missing_glyphs']==cases['Latin NFD']['missing_glyphs']==0 and signature(cases['Latin NFC'])==signature(cases['Latin NFD']))
            check('Unicode scalar input preserved',all(c['scalars']==[f'U+{ord(x):04X}' for x in c['text']] and '\ufffd' not in c['text'] for c in cases.values()))
            check('Finite ink bounds',all(all(math.isfinite(v) for v in c['ink_em']) for c in valid))
            if f['family'] in ('Literata','Alegreya Sans'):
                for ref in ('CP1252 codec reference','CP1250 codec reference','CP1254 codec reference','CP1257 codec reference','CP1251 codec reference','Vietnamese precomposed tone letters U+1EA0..U+1EF9','Greek monotonic letters'):
                    c=f['reference_repertoires'][ref];check(ref+' complete',c['covered']==c['total'])
                for text_label in ('Classical Latin','Romanian and Baltic','Greek','Polytonic Greek','Cyrillic','Vietnamese'):
                    check(text_label+' no missing glyphs',cases[text_label]['missing_glyphs']==0)
                for left,right in [('Vietnamese NFC','Vietnamese NFD'),('Vietnamese NFC','Vietnamese alternate order'),('Vietnamese full NFC','Vietnamese full NFD')]:
                    check(left+' equals '+right,cases[left]['missing_glyphs']==cases[right]['missing_glyphs']==0 and signature(cases[left])==signature(cases[right]))
            if f['family']=='UnifrakturMaguntia':
                c=f['fraktur_contract']
                check('Embedded license confirms OFL',f['embedded_license_is_ofl'])
                check('Required ligatures survive liga off',signature(c['required_default'])==signature(c['required_liga_off']))
                check('Required ligatures change with rlig off',signature(c['required_default'])!=signature(c['required_all_off']))
                check('Regular ligatures change with liga off',signature(c['regular_default'])!=signature(c['regular_liga_off']))
                check('Historical contractions change with hlig',signature(c['hlig_off'])!=signature(c['hlig_on']))
            instance={'id':len(instances),'file_index':file_index,'family':f['family'],'file':f['file'],'label':label,
                      'css_weight':css_weight,'variations':variation,'passed_checks':check_names,'cases':cases,
                      'extremes':{k:max(valid,key=lambda c:c[k]) for k in ('left_overhang_em','right_overhang_em')},
                      'max_case_height_em':max(c['ink_em'][3]-c['ink_em'][1] for c in cases.values() if c['ink_em'] and c['missing_glyphs']==0),
                      'single_glyph_probes':len(singles),
                      'baseline_probe':shape(hb,font,'Ágj Épq Ýj')}
            instance['native_browser_labels']=[k for k in ('English core','Western Latin','Latin NFC','Latin NFD','Vietnamese','Greek','Polytonic Greek','Cyrillic','Long s and Fraktur') if cases[k]['missing_glyphs']==0]
            for dark in (False,True):
                (args.output/f'{instance["id"]}-{"dark" if dark else "light"}.html').write_text(fixture(f,instance,dark),encoding='utf-8',newline='\n')
            instances.append(instance)
            shaping_count+=len(cases)+1;probe_count+=len(singles)
    for f_index,f in enumerate(files):
        if f['family']=='Literata':
            subset=[i for i in instances if i['file_index']==f_index]
            for tag in ('weight-min','weight-max','opsz-min','opsz-max'):
                assert signature(next(i for i in subset if i['label']==tag)['cases']['English core'])!=signature(subset[0]['cases']['English core']),tag
    result={'profile':'latin-gothic-reference-round5','tools':{'fonttools':fontTools.__version__,'uharfbuzz':hb.__version__,'harfbuzz':hb.version_string(),'unicode_database':ud.unidata_version},
            'files':files,'instances':instances,'shaping_case_count':shaping_count,'single_glyph_probe_count':probe_count,
            'passed_contract_checks':sum(len(i['passed_checks']) for i in instances),'axis_change_checks':8}
    (args.output/'coverage.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(json.dumps({k:result[k] for k in ('shaping_case_count','single_glyph_probe_count','passed_contract_checks','axis_change_checks')}|{'files':len(files),'instances':len(instances)}))


if __name__=='__main__':main()
