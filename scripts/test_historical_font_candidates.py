"""Local font audits for round 6 (Hentaigana mixing) and round 7 (Runic).

Read pinned manifests and Unicode data from explicit local paths. No download,
font installation or production-resource changes happen in this script.
"""
import argparse
import hashlib
import html
import json
from pathlib import Path
import re
import sys
import unicodedata as ud

from test_font_candidates import analyze
from test_latin_signatures import shape, signature

UCD_HASHES = {
    'UnicodeData.txt':'0736451de439ae7baf1425136617da495e09ee5afbe6e394374db7009ea08950',
    'Blocks.txt':'a58f8d322f3c5e254f9f97b1cbf76a454a7e02de6ac35619a5e4f27aaabfd553',
    'ReadMe.txt':'b0ea442f29dee90584aacd3665a6e1ce87ffc917a4d31f34e1916d2d6f7f9205',
}

HENTA_SAMPLES = {
    'Hentaigana I variants':'𛀆𛀇𛀈𛀉',
    'Hentaigana A variants':'𛀂𛀃𛀄𛀅',
    'Hentaigana ends':'𛄍𛄎𛄏𛄐𛄑𛄒𛄓𛄔𛄕𛄖𛄗𛄘𛄙𛄚𛄛𛄜𛄝𛄞',
    'Archaic kana':'𛀀𛀁𛄟𛄠𛄡𛄢',
    'Japanese base':'古い仮名を比べる。漢字とひらがな、カタカナ。',
    'Old kana':'ゐゑヰヱ ゝゞヽヾ 々 〱〲〳〴〵',
    'Punctuation':'「」『』（）［］、。！？…ー〜',
    'Modern dakuten NFC':'がぎぐげご ぱぴぷぺぽ',
    'Modern dakuten NFD':'か\u3099き\u3099く\u3099け\u3099こ\u3099 は\u309aひ\u309aふ\u309aへ\u309aほ\u309a',
    'Hentaigana dakuten':'𛀆\u3099 𛀗\u3099 𛁄\u3099',
    'Hentaigana handakuten':'𛀆\u309a 𛀗\u309a',
    'IVS and supplementary':'辻\U000e0100 葛\U000e0100 𠮷',
    'Mixed preservation':'古文𛀆𛀇 <ruby>漢字</ruby> か\u3099 辻\U000e0100 𝓐 👩🏽\u200d💻',
}
RUNIC_SAMPLES = {
    'Elder Futhark':'ᚠᚢᚦᚨᚱᚲᚷᚹ ᚺᚾᛁᛃᛇᛈᛉᛊ ᛏᛒᛖᛗᛚᛜᛞᛟ',
    'Younger long branch':'ᚠᚢᚦᚬᚱᚴᚼᚾᛁᛅᛋᛏᛒᛘᛚᛦ',
    'Younger short twig':'ᚠᚢᚦᚭᚱᚴᚽᚿᛁᛆᛌᛐᛓᛙᛚᛧ',
    'Anglo Saxon additions':'ᚩᚪᚫᚣᛠᛡᛢᛣ',
    'Medieval dotted':'ᚡᚤᚥᚧᚮᚯᚰᚵᚶᛀᛂᛍᛎᛑᛔᛕ',
    'Punctuation calendar':'᛫᛬᛭ ᛮᛯᛰ',
    'Unicode 7 additions':'ᛱᛲᛳᛴᛵᛶᛷᛸ',
    'Latin reference':'f u þ a r k · ŋ æ œ ð ǫ ʀ · Café',
    'Mixed preservation':'正文 ᚠᚢᚦᚨᚱᚲ，转写 fuþark；𛀆 𝓐 👩🏽\u200d💻',
    'Unspecified variation':'ᚠ\ufe00 ᚠ\ufe01',
}


def write_json(path,data):
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')


def ucd_repertoires(source):
    for name,expected in UCD_HASHES.items():
        assert hashlib.sha256((source/name).read_bytes()).hexdigest()==expected,name
    assert '18.0.0' in (source/'ReadMe.txt').read_text(encoding='utf-8')
    names={}
    for line in (source/'UnicodeData.txt').read_text(encoding='utf-8').splitlines():
        fields=line.split(';');names[int(fields[0],16)]=fields[1]
    ranges={'Hentaigana U+1B001..U+1B11E':set(range(0x1b001,0x1b11f)),
            'Kana Supplement assigned':{cp for cp in names if 0x1b000<=cp<=0x1b0ff},
            'Kana Extended-A assigned':{cp for cp in names if 0x1b100<=cp<=0x1b12f},
            'Small Kana Extension assigned':{cp for cp in names if 0x1b130<=cp<=0x1b16f},
            'Kana Extended-B assigned':{cp for cp in names if 0x1aff0<=cp<=0x1afff},
            'Runic assigned':{cp for cp in names if 0x16a0<=cp<=0x16ff}}
    return names,ranges


def font_info(record,TTFont,samples,refs,ucd_names):
    raw=Path(record['path']).read_bytes()
    assert len(raw)==record['bytes'],record['file']
    if 'blob_sha1' in record:
        assert hashlib.sha1(f'blob {len(raw)}\0'.encode()+raw).hexdigest()==record['blob_sha1'],record['file']
    f=analyze(record,TTFont,sample_texts=samples,sequence_texts={},repertoires=refs)
    # The shared analyzer labels scalars with Python's older Unicode database.
    # Use the pinned UCD for names as well as repertoire membership in this audit.
    for group in ('samples','sequences','reference_repertoires'):
        for result in f[group].values():
            for missing in result['missing']:
                # UnicodeData uses First/Last records for CJK ranges. Python's
                # algorithmic name handles the pre-existing CJK probes here.
                missing['name']=ucd_names.get(int(missing['codepoint'][2:],16),ud.name(missing['character'],'UNASSIGNED'))
    with TTFont(record['path']) as tt:
        f['axes']=[{'tag':a.axisTag,'min':a.minValue,'default':a.defaultValue,'max':a.maxValue} for a in tt['fvar'].axes] if 'fvar' in tt else []
        f['tables']=sorted(tt.keys())
        f['variable_ps_prefixes']=sorted({n.toUnicode() for n in tt['name'].names if n.nameID==25})
        f['embedded_license']=sorted({n.toUnicode() for n in tt['name'].names if n.nameID==13})
    return f


def hb_font(hb,record,weight=None):
    face=hb.Face(Path(record['path']).read_bytes());font=hb.Font(face);hb.ot_font_set_funcs(font);font.scale=(face.upem,face.upem)
    if weight is not None:font.set_variations({'wght':weight})
    return font


def round6(args,TTFont,hb,refs):
    h=next(f for f in args.manifest_data['fonts'] if f['family']=='Noto Serif Hentaigana')
    hf=font_info(h,TTFont,HENTA_SAMPLES,{k:v for k,v in refs.items() if k!='Runic assigned'},args.ucd_names)
    assert hf['axes']==[{'tag':'wght','min':200.0,'default':200.0,'max':900.0}]
    assert hf['reference_repertoires']['Hentaigana U+1B001..U+1B11E']['covered']==286
    partners=[]
    for manifest in (args.root/'build/font-fontid-20261204/test-manifest.json',args.root/'build/font-expansion-20261204/test-manifest.json'):
        for f in json.loads(manifest.read_text(encoding='utf-8'))['fonts']:
            if f['family'] in ('Klee One','Hina Mincho','Shippori Antique','Kaisei Opti','Zen Kurenaido'):
                partners.append(font_info(f,TTFont,HENTA_SAMPLES,{'Hentaigana U+1B001..U+1B11E':refs['Hentaigana U+1B001..U+1B11E']},args.ucd_names))
    assert len(partners)==8
    full=''.join(chr(cp) for cp in sorted(refs['Hentaigana U+1B001..U+1B11E']))
    glyph_rows=''.join(f'<span class="henta-cell" data-cp="{cp:X}" title="U+{cp:X}">{chr(cp)}</span>' for cp in sorted(refs['Hentaigana U+1B001..U+1B11E']))
    shapes={}
    checks=[]
    def check(label,condition):
        assert condition,label
        checks.append(label)
    for weight in (200,400,900):
        font=hb_font(hb,h,weight)
        cases={label:shape(hb,font,text,'ja') for label,text in {**HENTA_SAMPLES,'All 286 Hentaigana':full}.items()}
        vertical=hb.Buffer();vertical.add_codepoints(list(map(ord,HENTA_SAMPLES['Hentaigana I variants'])));vertical.guess_segment_properties();vertical.language='ja';vertical.direction='ttb';hb.shape(font,vertical)
        shapes[str(weight)]={'cases':cases,'vertical_probe':{'gids':[i.codepoint for i in vertical.glyph_infos],'advances_y':[p.y_advance for p in vertical.glyph_positions]}}
        check(f'{weight}: all 286 glyphs shape without fallback',cases['All 286 Hentaigana']['missing_glyphs']==0)
        check(f'{weight}: hentaigana dakuten no missing glyph',cases['Hentaigana dakuten']['missing_glyphs']==0)
        check(f'{weight}: hentaigana handakuten no missing glyph',cases['Hentaigana handakuten']['missing_glyphs']==0)
        check(f'{weight}: vertical advances use y axis',all(p.y_advance<0 for p in vertical.glyph_positions))
        check(f'{weight}: inputs preserve Unicode scalars',all(c['scalars']==[f'U+{ord(x):04X}' for x in c['text']] for c in cases.values()))
    partner_shapes=[]
    for p in partners:
        font=hb_font(hb,p)
        cases={label:shape(hb,font,text,'ja') for label,text in HENTA_SAMPLES.items()}
        partner_shapes.append({'file':p['file'],'cases':cases})
        check(p['file']+': modern kana shapes',cases['Japanese base']['missing_glyphs']==0)
        # Findings preserve genuine omissions, e.g. an uncovered iteration mark.
        check(p['file']+': modern dakuten NFC/NFD equivalent',cases['Modern dakuten NFC']['missing_glyphs']==cases['Modern dakuten NFD']['missing_glyphs']==0 and signature(cases['Modern dakuten NFC'])==signature(cases['Modern dakuten NFD']))
    profiles=[]
    for partner_index,p in enumerate(partners):
        for weight in (200,400,900):
            for strategy in ('restricted',) if weight!=400 else ('restricted','natural'):
                profile={'id':len(profiles),'partner_index':partner_index,'henta_weight':weight,'strategy':strategy}
                profiles.append(profile)
                for dark in (False,True):
                    (args.output/f'{profile["id"]}-{"dark" if dark else "light"}.html').write_text(henta_fixture(p,profile,dark,glyph_rows),encoding='utf-8',newline='\n')
    return {'profile':'hentaigana-round6','hentaigana':hf,'partners':partners,'henta_shapes':shapes,'partner_shapes':partner_shapes,
            'profiles':profiles,'passed_checks':checks,'shaping_cases':sum(len(s['cases'])+1 for s in shapes.values())+sum(len(s['cases']) for s in partner_shapes)}


def henta_fixture(partner,profile,dark,glyph_rows):
    strategy=profile['strategy'];weight=profile['henta_weight'];pw=partner['weight']
    stack='HentaHistoric,Partner,system-ui' if strategy=='restricted' else 'Partner,HentaFull,system-ui'
    # Font-range choice is part of this fixture. The production font registry is
    # unchanged. Combining marks are admitted to avoid splitting historical clusters.
    return f'''<!doctype html><html lang="ja"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';font-src 'self';script-src 'none';connect-src 'none'">
<style>@font-face{{font-family:HentaHistoric;src:url('/henta');font-weight:200 900;unicode-range:U+1B000-1B16F,U+3099-309A}}@font-face{{font-family:HentaFull;src:url('/henta');font-weight:200 900}}@font-face{{font-family:Partner;src:url('/partner');font-weight:{pw}}}
*{{box-sizing:border-box}}body{{margin:0;padding:22px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}h1{{font-size:18px}}h2{{font:12px system-ui;opacity:.7;margin:16px 0 8px}}
.sample,.henta-grid,.vertical,.prose{{font:{pw} calc(22px * var(--audit-scale,1))/2 {stack};font-variation-settings:'wght' {weight};font-synthesis:none;overflow-wrap:anywhere}}.prose{{font-size:calc(16px * var(--audit-scale,1))}}ruby{{ruby-position:over;ruby-align:center}}rt{{font-size:.55em;line-height:1.1}}.ruby-line{{line-height:2.8}}
.henta-grid{{display:grid;grid-template-columns:repeat(6,1fr);gap:8px}}.henta-cell{{text-align:center;line-height:2.2}}
.vertical-scroll{{overflow-x:auto;overflow-y:hidden;padding:12px 8px;max-width:100%;direction:rtl}}.vertical{{writing-mode:vertical-rl;text-orientation:mixed;direction:ltr;white-space:pre-wrap;width:max-content;height:16em;line-height:2.8;font-feature-settings:'vert' 1,'vrt2' 1;overflow-wrap:normal}}.vertical rt{{ruby-position:over}}.tcy{{text-combine-upright:all}}
.boundary{{position:relative;padding:8px}}.baseline{{display:inline-block;width:0;height:0;vertical-align:baseline}}.clip-probe{{white-space:nowrap;font-size:calc(28px * var(--audit-scale,1));line-height:2.4}}
</style></head><body><h1>Noto Serif Hentaigana + {html.escape(partner['family'])}</h1><p>{html.escape(partner['file'])} · Hentaigana {weight} · {strategy}</p><p>合成测字语料；字母来源注释不代表一段真实古文。</p>
<h2>16px mixed prose</h2><div class="prose" data-sample="mixed">古い仮名𛀆𛀇𛀈𛀉と漢字を比べる。ゐゑヰヱ。</div>
<h2>Native glyph sources</h2><div class="sample" data-sample="henta">𛀆𛀇𛀈𛀉</div><div class="sample" data-sample="modern">漢字ひらがなカタカナ</div><div class="sample" data-sample="dakuten">𛀆\u3099 𛀗\u3099 𛁄\u3099</div>
<h2>Ruby / sources</h2><div class="sample ruby-line" data-sample="ruby"><ruby>𛀆<rt>い</rt></ruby> <ruby>𛀇<rt>い</rt></ruby> <ruby>𛀈<rt>い</rt></ruby> <ruby>𛀉<rt>い</rt></ruby>：以・伊・意・移</div>
<div class="sample ruby-line"><ruby>𛀆𛀇<rt>い・い</rt></ruby> <ruby>漢字<rt>かんじ</rt></ruby> <ruby>物語<rt>ものがたり</rt></ruby></div>
<h2>Baseline / stacked marks</h2><div class="boundary"><div class="sample clip-probe"><span class="ink-text">𛀆\u3099 𛀗\u3099</span><i class="baseline"></i></div></div>
<h2>Vertical mixed text</h2><div class="vertical-scroll"><div class="vertical" data-sample="vertical">「<ruby>𛀆<rt>い</rt></ruby><ruby>𛀇<rt>い</rt></ruby>」と<ruby>漢字<rt>かんじ</rt></ruby>。\nゐゑヰヱ・が・か\u3099。\n々ゝゞヽヾ・〱〲・〳〵。\n<ruby>物語<rt>ものがたり</rt></ruby>を<span class="tcy">12</span>字で比べる。\n𛀆\u3099 𛀗\u3099 𛁄\u3099\n次の段と注音。\n次の段と注音。\n次の段と注音。</div></div>
<h2>Missing / sequence probes</h2><div class="sample" data-sample="archaic">𛀀𛀁𛄟𛄠𛄡𛄢</div><div class="sample" data-sample="ivs">辻\U000e0100 葛\U000e0100 𠮷</div><div class="sample" data-sample="nfd">か\u3099 は\u309a</div>
<h2>All 286 Hentaigana</h2><div class="henta-grid" data-sample="all-henta">{glyph_rows}</div></body></html>'''


def runic_shape(hb,font,text,direction='ltr',features=None):
    b=hb.Buffer();b.add_codepoints(list(map(ord,text)));b.guess_segment_properties();b.script='Runr';b.language='und';b.direction=direction
    hb.shape(font,b,features or {})
    pen=0;bounds=None;glyphs=[]
    for info,pos in zip(b.glyph_infos,b.glyph_positions):
        glyphs.append({'gid':info.codepoint,'name':font.get_glyph_name(info.codepoint),'cluster_scalar':info.cluster,'advance':pos.x_advance,'offset_x':pos.x_offset,'offset_y':pos.y_offset})
        e=font.get_glyph_extents(info.codepoint)
        if e and (e.width or e.height):
            x=pen+pos.x_offset+e.x_bearing;y=pos.y_offset+e.y_bearing
            box=[min(x,x+e.width),min(y,y+e.height),max(x,x+e.width),max(y,y+e.height)]
            bounds=box if bounds is None else [min(bounds[0],box[0]),min(bounds[1],box[1]),max(bounds[2],box[2]),max(bounds[3],box[3])]
        pen+=pos.x_advance
    return {'text':text,'scalars':[f'U+{ord(c):04X}' for c in text],'direction':direction,'glyphs':glyphs,
            'visible_glyphs':sum(g['advance']!=0 for g in glyphs),'missing_glyphs':sum(g['gid']==0 for g in glyphs),
            'advance_em':pen/font.face.upem,'ink_em':[v/font.face.upem for v in bounds] if bounds else None}


def round7(args,TTFont,hb,refs):
    records=[r for r in args.manifest_data['fonts'] if r['family'] in ('Noto Sans Runic','BabelStone Runic')]
    assert len(records)==2
    babel=next(r for r in records if r['family']=='BabelStone Runic')
    ligatures=[]
    with TTFont(babel['path']) as tt:
        reverse={g:chr(cp) for cp,g in tt.getBestCmap().items()}
        for feature in tt['GSUB'].table.FeatureList.FeatureRecord:
            if feature.FeatureTag!='liga':continue
            for index in feature.Feature.LookupListIndex:
                for table in tt['GSUB'].table.LookupList.Lookup[index].SubTable:
                    for lead,entries in getattr(table,'ligatures',{}).items():
                        for entry in entries:
                            text=''.join(reverse[g] for g in [lead]+entry.Component)
                            ligatures.append({'text':text,'glyph':entry.LigGlyph})
    # The binary is the authority; the source page's codepoint column has typos.
    assert len(ligatures)==26 and all('\u200d' in l['text'] for l in ligatures)
    full=''.join(chr(cp) for cp in sorted(refs['Runic assigned']))
    samples={**RUNIC_SAMPLES,'Runic assigned inventory':full,
             'Declared bind examples':'ᚷ\u200dᚨ ᛖ\u200dᚱ ᚠ\u200dᚠ',
             'Unsupported bind example':'ᚠ\u200dᛟ'}
    fonts=[];checks=[];shaping_count=0
    def check(label,condition):
        assert condition,label
        checks.append(label)
    for record in records:
        f=font_info(record,TTFont,samples,{'Runic assigned':refs['Runic assigned']},args.ucd_names)
        check(f['family']+': complete assigned Unicode18 Runic',f['reference_repertoires']['Runic assigned']['covered']==len(refs['Runic assigned']))
        check(f['family']+': original source hash',hashlib.sha256(Path(f['path']).read_bytes()).hexdigest()==f['sha256'])
        check(f['family']+': embedded OFL license',any('SIL OPEN FONT LICENSE' in text.upper() for text in f['embedded_license']))
        if f['family']=='BabelStone Runic':
            (args.output/'BabelStoneRunic-OFL-from-name13.txt').write_text(f['embedded_license'][0],encoding='utf-8',newline='\n')
        font=hb_font(hb,f)
        cases={label:runic_shape(hb,font,text) for label,text in samples.items()}
        for label in ('Elder Futhark','Younger long branch','Younger short twig','Anglo Saxon additions','Medieval dotted','Punctuation calendar','Unicode 7 additions','Runic assigned inventory'):
            check(f['family']+': no missing glyph '+label,cases[label]['missing_glyphs']==0)
        bindings=[]
        for entry in ligatures:
            text=entry['text'];plain=text.replace('\u200d','');blocked=text.replace('\u200d','\u200c')
            cases_bind={label:runic_shape(hb,font,t,features=feats) for label,t,feats in [
                ('zwj',text,{}),('plain',plain,{}),('zwnj',blocked,{}),('liga_off',text,{'liga':False})]}
            bindings.append({'source':entry,**cases_bind});shaping_count+=4
            if f['family']=='BabelStone Runic':
                check('Babel bind maps to declared glyph '+entry['glyph'],cases_bind['zwj']['missing_glyphs']==0 and any(g['name']==entry['glyph'] for g in cases_bind['zwj']['glyphs']) and cases_bind['zwj']['visible_glyphs']==1)
                check('Babel plain stays separate '+entry['glyph'],cases_bind['plain']['visible_glyphs']==2)
                check('Babel ZWNJ blocks ligature '+entry['glyph'],cases_bind['zwnj']['visible_glyphs']==2)
                check('Babel liga off separates '+entry['glyph'],cases_bind['liga_off']['visible_glyphs']==2)
            else:check('Noto uses separate glyphs for bind '+entry['glyph'],cases_bind['zwj']['visible_glyphs']==2)
        unknown=cases['Unsupported bind example']
        check(f['family']+': unknown bind falls back to two glyphs',unknown['missing_glyphs']==0 and unknown['visible_glyphs']==2)
        direction_probe={}
        mirrored=[]
        for cp in sorted(refs['Runic assigned']):
            ltr=runic_shape(hb,font,chr(cp),'ltr');rtl=runic_shape(hb,font,chr(cp),'rtl');off=runic_shape(hb,font,chr(cp),'rtl',{'rtlm':False})
            direction_probe[f'U+{cp:04X}']={'ltr':ltr,'rtl':rtl,'rtl_rtlm_off':off};shaping_count+=3
            if signature(rtl)!=signature(off):mirrored.append(f'U+{cp:04X}')
        direction_text='ᚠᚢᚦᚨᚱᚲ'
        direction_cases={label:runic_shape(hb,font,direction_text,direction,features) for label,direction,features in [
            ('ltr','ltr',{}),('rtl','rtl',{}),('rtl_rtlm_off','rtl',{'rtlm':False})]}
        check(f['family']+': RTL reverses cluster order',[g['cluster_scalar'] for g in direction_cases['rtl']['glyphs']]==list(reversed(range(len(direction_text)))))
        if f['family']=='BabelStone Runic':check('Babel has active mirrored RTL forms',len(mirrored)>0)
        else:check('Noto has no rtlm glyph substitution',not mirrored)
        check(f['family']+': source Unicode unchanged',all(c['scalars']==[f'U+{ord(ch):04X}' for ch in c['text']] for c in cases.values()))
        f['shaping']={'cases':cases,'bindings':bindings,'directions':direction_probe,'direction_cases':direction_cases,'mirrored_codepoints':mirrored}
        f['variants']={'uvs_mappings':f['uvs_mappings'],'note':'No unofficial UVS from the separate Elder Futhark font is assumed here.'}
        profiles_index=len(fonts)
        for dark in (False,True):(args.output/f'{profiles_index}-{"dark" if dark else "light"}.html').write_text(runic_fixture(f,ligatures,refs['Runic assigned'],dark),encoding='utf-8',newline='\n')
        fonts.append(f);shaping_count+=len(cases)+len(direction_cases)
    return {'profile':'runic-round7','fonts':fonts,'profiles':[{'id':i} for i in range(len(fonts))],
            'declared_binds':ligatures,'passed_checks':checks,'shaping_cases':shaping_count}


def runic_fixture(font,ligatures,assigned,dark):
    rows=''.join(f'<section><h2>{html.escape(label)}</h2><div class="sample" data-sample="{html.escape(label)}">{html.escape(text)}</div></section>' for label,text in RUNIC_SAMPLES.items())
    cells=''.join(f'<span class="rune-cell" data-cp="{cp:X}">{chr(cp)}</span>' for cp in sorted(assigned))
    binds=''.join(f'<div class="bind-row"><span class="sample joined" data-bind="{index}">{entry["text"]}</span><span class="sample plain" data-plain="{index}">{entry["text"].replace(chr(0x200d),"")}</span></div>' for index,entry in enumerate(ligatures))
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';font-src 'self';script-src 'none';connect-src 'none'">
<style>@font-face{{font-family:RunicFace;src:url('/font');font-weight:400}}*{{box-sizing:border-box}}body{{margin:0;padding:24px;background:{'#17181c' if dark else '#faf9f6'};color:{'#f3f0ec' if dark else '#222328'};font:14px system-ui}}h1{{font-size:20px}}h2{{font:12px system-ui;opacity:.7;margin:15px 0 7px}}section{{border-bottom:1px solid #8884;padding-bottom:10px}}
.sample,.rune-grid{{font:400 calc(26px * var(--audit-scale,1))/1.9 RunicFace,system-ui;font-synthesis:none;overflow-wrap:anywhere}}.rune-grid{{display:grid;grid-template-columns:repeat(6,1fr);gap:8px}}.rune-cell{{text-align:center}}.bind-row{{display:flex;gap:32px;border-bottom:1px solid #8883}}.bind-row span{{min-width:70px}}
.dir-row{{padding:8px;text-align:center}}.rtl-no-mirror{{font-feature-settings:'rtlm' 0}}.clip-probe{{white-space:nowrap}}.baseline{{display:inline-block;width:0;height:0;vertical-align:baseline}}
</style></head><body><h1>{font['family']}</h1><p>{html.escape(font['binary_versions'][0])}</p><p>Unicode 字母测试，不代表一段碑铭的翻译或特定时期字形认证。</p>
<h2>LTR logical order</h2><div class="sample dir-row" data-dir="ltr" dir="ltr">ᚠᚢᚦᚨᚱᚲ</div>
<h2>dir=rtl (strong LTR letters)</h2><div class="sample dir-row" data-dir="rtl-base" dir="rtl">ᚠᚢᚦᚨᚱᚲ</div>
<h2>Explicit RTL override, mirrored forms if provided</h2><div class="sample dir-row" data-dir="rtl-override"><bdo dir="rtl">ᚠᚢᚦᚨᚱᚲ</bdo></div>
<h2>Same override, rtlm disabled</h2><div class="sample dir-row rtl-no-mirror" data-dir="rtl-no-mirror"><bdo dir="rtl">ᚠᚢᚦᚨᚱᚲ</bdo></div>
<h2>Known / unknown bind</h2><div class="sample" data-sample="bind">ᚷ\u200dᚨ</div><div class="sample" data-sample="unknown">ᚠ\u200dᛟ</div>
<h2>Baseline / ink</h2><div class="sample dir-row clip-probe"><span class="ink-text">ᚠᚢᚦᚨᚱᚲ</span><i class="baseline"></i></div>{rows}
<h2>All assigned Runic characters</h2><div class="rune-grid" data-sample="all-runes">{cells}</div><h2>Declared binds / plain letters</h2>{binds}</body></html>'''


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--round',choices=('6','7'),required=True)
    parser.add_argument('--source',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--dependencies',action='append',default=[],type=Path)
    args=parser.parse_args();args.root=Path(__file__).resolve().parents[1]
    for p in args.dependencies:sys.path.insert(0,str(p.resolve()))
    import fontTools
    from fontTools.ttLib import TTFont
    import uharfbuzz as hb
    args.manifest_data=json.loads((args.source/'test-manifest.json').read_text(encoding='utf-8'))
    for record in args.manifest_data['fonts']:
        if 'source_snapshot_sha256' in record:
            assert hashlib.sha256((args.source/'babelstone-runic-source.html').read_bytes()).hexdigest()==record['source_snapshot_sha256']
    names,refs=ucd_repertoires(args.source)
    args.ucd_names=names
    args.output.mkdir(parents=True,exist_ok=True)
    result=round6(args,TTFont,hb,refs) if args.round=='6' else round7(args,TTFont,hb,refs)
    result['tools']={'fonttools':fontTools.__version__,'uharfbuzz':hb.__version__,'harfbuzz':hb.version_string(),'ucd':'18.0.0','python_ucd':ud.unidata_version}
    result['ucd_hashes']={n:hashlib.sha256((args.source/n).read_bytes()).hexdigest() for n in ('UnicodeData.txt','Blocks.txt','ReadMe.txt')}
    write_json(args.output/'coverage.json',result)
    print(json.dumps({'profile':result['profile'],'passed_checks':len(result['passed_checks']),'shaping_cases':result['shaping_cases'],'profiles':len(result.get('profiles',[]))}))


if __name__=='__main__':main()
