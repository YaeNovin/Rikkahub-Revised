"""Validate icon controls in production fullscreen previews using isolated synthetic data."""
from __future__ import annotations
import argparse
import json
import hashlib
from pathlib import Path
import subprocess
import time
from android_qa import Adb, ROOT
from qa_offline_renderers import PACKAGE, ACTIVITY

CASES=[('svg',True,'controls'),('mermaid',False,'controls'),('railroad',True,'controls'),
    ('graphviz',False,'controls'),('smiles',True,'controls'),('math_plot',True,'controls'),
    ('pattern',True,'controls'),('pattern',False,'controls'),('sigil',True,'controls'),
    ('abc-long',False,'controls'),('mei',True,'controls'),('echarts',True,'controls'),
    ('vega',False,'controls'),('leaflet',True,'controls'),('tracery',True,'controls'),
    ('celestial',True,'controls'),('celestial',False,'chat'),('maplibre',True,'controls'),
    ('terminal',True,'controls'),('ruby_annotation',False,'controls'),
    ('mermaid',True,'chat'),('pattern',False,'chat')]

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True)
    parser.add_argument('--adb',default='adb')
    parser.add_argument('--install',action='store_true')
    parser.add_argument('--case',help='Run only this fixture')
    parser.add_argument('--resume',action='store_true',help='Reuse passed cases only when the APK digest matches')
    parser.add_argument('--rerun',action='store_true',help='With --resume and --case, repeat selected passed cases')
    parser.add_argument('--output',type=Path,default=ROOT/'build/reports/render-controls-device')
    args=parser.parse_args()
    if args.rerun and not (args.resume and args.case):parser.error('--rerun requires --resume and --case')
    a=Adb(args.adb,args.serial);out=args.output.resolve();out.mkdir(parents=True,exist_ok=True)
    if args.install:
        folder=ROOT/'app/build/outputs/apk/debug'
        metadata=json.loads((folder/'output-metadata.json').read_text(encoding='utf-8'))
        if metadata['applicationId']!=PACKAGE:raise ValueError('Expected isolated offline renderer Debug APK')
        element=next(e for e in metadata['elements'] if any(f.get('value')=='arm64-v8a' for f in e.get('filters',[])))
        response=a.run('install','-r','--user','0',str(folder/element['outputFile']),timeout=150)
        if 'Success' not in response:raise RuntimeError('Installation failed: '+response)
    before=a.run('shell','settings','get','system','screen_off_timeout')
    connection='wireless' if ':' in args.serial or args.serial.endswith('._adb-tls-connect._tcp') else 'USB'
    folder=ROOT/'app/build/outputs/apk/debug'
    metadata=json.loads((folder/'output-metadata.json').read_text(encoding='utf-8'))
    element=next(e for e in metadata['elements'] if any(f.get('value')=='arm64-v8a' for f in e.get('filters',[])))
    apk_digest=hashlib.sha256((folder/element['outputFile']).read_bytes()).hexdigest()
    results=[];forward=None
    if args.resume:
        previous=json.loads((out/'device.json').read_text(encoding='utf-8'))
        if previous.get('apkSha256')!=apk_digest:raise ValueError('APK changed; run without --resume')
        results=[r for r in json.loads((out/'results.json').read_text(encoding='utf-8'))['results'] if r['passed'] and not (args.rerun and r['case'].startswith(args.case+'-'))]
    try:
        a.run('shell','settings','put','system','screen_off_timeout','1800000')
        (out/'device.json').write_text(json.dumps({'model':a.run('shell','getprop','ro.product.model'),
            'android':a.run('shell','getprop','ro.build.version.release'),'webview':a.run('shell','dumpsys','webviewupdate'),
            'connection':connection,'package':PACKAGE,'apkSha256':apk_digest},ensure_ascii=False,indent=2),encoding='utf-8')
        for fixture,dark,mode in CASES:
            if args.case and args.case!=fixture:continue
            label=f'{fixture}-{"dark" if dark else "light"}-{mode}'
            if any(r['case']==label for r in results):continue
            folder=out/label;folder.mkdir(exist_ok=True)
            a.run('shell','am','start','-S','-W','-n',f'{PACKAGE}/{ACTIVITY}',
                '--es','fixture',fixture,'--ez','dark',str(dark).lower(),'--es','mode',mode)
            pid=a.run('shell','pidof','-s',PACKAGE);deadline=time.monotonic()+30
            while time.monotonic()<deadline:
                if f'webview_devtools_remote_{pid}' in a.run('shell','cat','/proc/net/unix'):break
                time.sleep(.2)
            else:raise RuntimeError('No isolated WebView; keep the phone unlocked')
            forward=a.run('forward','tcp:0',f'localabstract:webview_devtools_remote_{pid}')
            completed=subprocess.run(['node',str(ROOT/'scripts/verify-render-controls-device.cjs'),forward,
                a.command[0],args.serial,fixture,mode,str(folder)],cwd=ROOT,capture_output=True,text=True,
                encoding='utf-8',errors='replace',timeout=210)
            (folder/'driver.txt').write_text(completed.stdout+completed.stderr,encoding='utf-8')
            result=json.loads((folder/'result.json').read_text(encoding='utf-8')) if (folder/'result.json').exists() else {'passed':False,'failure':completed.stderr[-2000:]}
            results.append({'case':label,'passed':result.get('passed',False),'actions':result.get('actions',[]),'failure':result.get('failure')})
            print(json.dumps(results[-1],ensure_ascii=False),flush=True)
            (out/'results.json').write_text(json.dumps({'package':PACKAGE,'connection':connection,'results':results},ensure_ascii=False,indent=2),encoding='utf-8')
            (folder/'meminfo.txt').write_text(a.run('shell','dumpsys','meminfo',PACKAGE),encoding='utf-8')
            (folder/'logcat.txt').write_text(a.run('logcat','-d','--pid',pid,'-t','600'),encoding='utf-8')
            a.run('forward','--remove','tcp:'+forward);forward=None
            if not result.get('passed'):return 1
        return 0 if results else 1
    finally:
        if forward:a.run('forward','--remove','tcp:'+forward)
        a.run('shell','settings','delete' if before=='null' else 'put','system','screen_off_timeout',*(() if before=='null' else (before,)))

if __name__=='__main__':raise SystemExit(main())
