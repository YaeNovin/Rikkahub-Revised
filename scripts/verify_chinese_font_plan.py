"""Recheck the selected full GB/TC Regular sources without adding them to the APK.

FontTools is an explicit test dependency. Source manifests are local, hashed
inputs; no font download or normalization of authored text occurs here.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys
import shutil

ROOT = Path(__file__).resolve().parents[1]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dependencies', type=Path, required=True)
    parser.add_argument('--gb-manifest', type=Path, default=ROOT/'build/font-fontid-20261204/test-manifest.json')
    parser.add_argument('--tc-manifest', type=Path, default=ROOT/'build/font-expansion-20261204/test-manifest.json')
    parser.add_argument('--output', type=Path, default=ROOT/'build/bundled-fonts-20261205/chinese')
    parser.add_argument('--stage-device-assets', action='store_true', help='Copy verified sources into ignored test-APK assets only')
    args = parser.parse_args();sys.path.insert(0, str(args.dependencies.resolve()))
    from fontTools.ttLib import TTFont
    manifest = json.loads((ROOT/'app/src/main/assets/html/renderers/local-fonts-manifest.json').read_text(encoding='utf-8'))
    source = {f['file']:f for p in (args.gb_manifest,args.tc_manifest) for f in json.loads(p.read_text(encoding='utf-8'))['fonts']}
    args.output.mkdir(parents=True, exist_ok=True)
    rows=[]
    for selected in manifest['fonts']:
        if selected['id'] not in ('lxgw-wenkai-gb','lxgw-wenkai-tc'):continue
        record = source[selected['file']];raw = Path(record['path']).read_bytes()
        assert len(raw)==selected['bytes'] and hashlib.sha256(raw).hexdigest()==selected['sha256']==record['sha256']
        with TTFont(record['path']) as font:
            cmap = {cp:g for cp,g in font.getBestCmap().items() if g!='.notdef'}
            assert font['OS/2'].usWeightClass == selected['weightMin'] == selected['weightMax'] == 400
            assert 0xFF4C in cmap, 'Selected Regular must contain fullwidth l'
            pairs = {p:{'codepoints':[f'U+{ord(c):04X}' for c in p], 'glyphs':[cmap.get(ord(c)) for c in p],
                       'same_glyph':cmap.get(ord(p[0]))==cmap.get(ord(p[1]))} for p in ('真眞','為爲','緒緖','臺台','裏裡')}
            if selected['id'].endswith('tc'):
                assert all(pairs[p]['same_glyph'] for p in selected['regionalGlyphMerges'])
                assert not pairs['臺台']['same_glyph'] and not pairs['裏裡']['same_glyph']
            uvss=[]
            for table in font['cmap'].tables:
                if table.format==14:
                    uvss += [{'base':f'U+{base:04X}','selector':f'U+{vs:04X}',
                              'glyph':glyph or cmap.get(base)} for vs,entries in table.uvsDict.items() for base,glyph in entries]
            assert len(uvss)==41
            unsupported=[{'base':f'U+{cp:04X}','selector':'U+E0100'} for cp in (0x8FBB,0x845B)
                         if not any(v['base']==f'U+{cp:04X}' and v['selector']=='U+E0100' for v in uvss)]
            assert len(unsupported)==2
            packaged = selected['delivery'] == 'bundled'
            asset = ROOT/'app/src/main/assets'/selected['asset']
            if packaged: assert hashlib.sha256(asset.read_bytes()).hexdigest() == selected['sha256']
            else: assert not asset.exists()
            if args.stage_device_assets:
                target = ROOT/'build/font-foundation-20261205/device-assets/font-probe'/selected['file']
                target.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(record['path'], target)
                license_file = (args.gb_manifest.parent/'LxgwWenkaiGB-OFL.txt' if selected['id'].endswith('gb')
                                else args.tc_manifest.parent/'LXGWWenKaiTC-OFL.txt')
                assert 'SIL OPEN FONT LICENSE' in license_file.read_text(encoding='utf-8').upper()
                shutil.copyfile(license_file,target.with_suffix('.OFL.txt'))
            rows.append({'id':selected['id'],'file':selected['file'],'sha256':selected['sha256'],'bytes':len(raw),
                         'weight':400,'fullwidth_l':'present','regional_pairs':pairs,'explicit_uvs':uvss,
                         'selected_unsupported_uvs':unsupported,'app_state':'bundled' if packaged else 'planned_not_packaged'})
    assert len(rows)==2
    medium = source['LXGWWenKaiTC-Medium.ttf']
    assert hashlib.sha256(Path(medium['path']).read_bytes()).hexdigest()==medium['sha256']
    with TTFont(medium['path']) as font:
        assert font.getBestCmap().get(0xFF4C) in (None,'.notdef')
    result={'selected_fonts':rows,'excluded_file':'LXGWWenKaiTC-Medium.ttf',
            'reason':'U+FF4C maps to .notdef in the tested 1.530 binary',
            'source_unchanged':['真眞','為爲','緒緖','辻\U000e0100','葛\U000e0100'],
            'font_bytes_packaged_this_stage':sum(f['bytes'] for f in rows if f['app_state']=='bundled'),'runtime_network_requests':0}
    (args.output/'results.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(json.dumps({'selected_regular_files':len(rows),'hashes':'passed','fullwidth_l':'passed',
                      'tc_regional_merges':'confirmed','uvs_per_file':41,'medium':'excluded','font_bytes_packaged':result['font_bytes_packaged_this_stage']}))

if __name__=='__main__':main()
