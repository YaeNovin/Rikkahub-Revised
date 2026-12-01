"""Real-device validation of synthetic Tracery, celestial and MapLibre renderers."""
from __future__ import annotations
import argparse
import json
from pathlib import Path
import re
import subprocess
import time
from android_qa import Adb, ROOT

PACKAGE='me.rerere.rikkahub.revised.offlinerenderqa'
ACTIVITY='me.rerere.rikkahub.OfflineRenderingQaActivity'

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True)
    parser.add_argument('--adb',default='adb')
    parser.add_argument('--install',action='store_true')
    parser.add_argument('--allow-usb',action='store_true',help='Explicitly allow an authorized USB device')
    parser.add_argument('--smoke',action='store_true')
    parser.add_argument('--output',type=Path,default=ROOT/'build/reports/offline-render-device')
    args=parser.parse_args()
    wireless=bool(re.fullmatch(r'\d{1,3}(?:\.\d{1,3}){3}:\d+',args.serial) or args.serial.endswith('._adb-tls-connect._tcp'))
    if not wireless and not args.allow_usb:
        parser.error('Use --allow-usb to explicitly select an authorized USB device')
    a=Adb(args.adb,args.serial);out=args.output.resolve();out.mkdir(parents=True,exist_ok=True)
    if args.install:
        folder=ROOT/'app/build/outputs/apk/debug';metadata=json.loads((folder/'output-metadata.json').read_text(encoding='utf-8'))
        if metadata['applicationId']!=PACKAGE:raise ValueError('Not the isolated offline renderer QA build')
        element=next(e for e in metadata['elements'] if any(f.get('value')=='arm64-v8a' for f in e.get('filters',[])))
        response=a.run('install','-r','--user','0',str(folder/element['outputFile']),timeout=150)
        if 'Success' not in response:raise RuntimeError('Installation failed: '+response)
    before=a.run('shell','settings','get','system','screen_off_timeout')
    results=[];forward=None
    try:
        a.run('shell','settings','put','system','screen_off_timeout','1800000')
        (out/'device.json').write_text(json.dumps({'model':a.run('shell','getprop','ro.product.model'),
            'android':a.run('shell','getprop','ro.build.version.release'),'webview':a.run('shell','dumpsys','webviewupdate'),
            'connection':'wireless' if wireless else 'USB','wifiRetainedForAdb':wireless,'package':PACKAGE},ensure_ascii=False,indent=2),encoding='utf-8')
        fixtures=[('tracery',True,1,'full','assistant'),('celestial',True,1,'full','assistant'),('maplibre',True,1,'full','assistant')]
        if not args.smoke:
            fixtures += [('tracery',False,1,'full','assistant'),('tracery',True,2,'full','assistant'),
                ('tracery-poem',True,1,'full','assistant'),('tracery-recursive',True,1,'full','assistant'),
                ('tracery-literal',True,1,'full','assistant'),('celestial',False,1,'full','assistant'),
                ('polar',True,1,'full','assistant'),('maplibre',False,1,'full','assistant'),('chart',True,1,'full','assistant'),
                ('tracery',True,1,'chat','user'),('tracery',True,1,'chat','assistant'),
                ('celestial',True,1,'chat','assistant'),('maplibre',True,1,'chat','assistant'),
                ('chart',False,1,'full','assistant'),('maplibre',True,2,'full','assistant'),
                ('chart',True,1,'chat','assistant'),('celestial',True,1,'chat','user')]
        for fixture,dark,scale,mode,role in fixtures:
            label=f'{fixture}-{"dark" if dark else "light"}-{scale}-{mode}-{role}'
            folder=out/label;folder.mkdir(exist_ok=True)
            a.run('shell','am','start','-S','-W','-n',f'{PACKAGE}/{ACTIVITY}',
                '--es','fixture',fixture,'--ez','dark',str(dark).lower(),'--ef','scale',str(scale),
                '--es','mode',mode,'--es','role',role,'--ez','gated',str(mode=='full').lower())
            pid=a.run('shell','pidof','-s',PACKAGE)
            deadline=time.monotonic()+25
            while time.monotonic()<deadline:
                sockets=a.run('shell','cat','/proc/net/unix')
                if f'webview_devtools_remote_{pid}' in sockets:break
                time.sleep(.2)
            else:raise RuntimeError('No debug WebView; unlock phone and keep the QA activity in front')
            forward=a.run('forward','tcp:0',f'localabstract:webview_devtools_remote_{pid}')
            command=['node',str(ROOT/'scripts/verify-offline-render-device.cjs'),forward,a.command[0],args.serial,fixture,mode,str(folder)]
            completed=subprocess.run(command,cwd=ROOT,capture_output=True,text=True,encoding='utf-8',errors='replace',timeout=150)
            (folder/'driver.txt').write_text(completed.stdout+completed.stderr,encoding='utf-8')
            result=json.loads((folder/'result.json').read_text(encoding='utf-8')) if (folder/'result.json').exists() else {'passed':False,'failure':completed.stderr[-2000:]}
            results.append({'case':label,'passed':result.get('passed',False),'failure':result.get('failure')})
            print(json.dumps(results[-1],ensure_ascii=False),flush=True)
            (folder/'meminfo.txt').write_text(a.run('shell','dumpsys','meminfo',PACKAGE),encoding='utf-8')
            (folder/'logcat.txt').write_text(a.run('logcat','-d','--pid',pid,'-t','600'),encoding='utf-8')
            a.run('forward','--remove','tcp:'+forward);forward=None
        (out/'results.json').write_text(json.dumps({'package':PACKAGE,'connection':'wireless' if wireless else 'USB','results':results},ensure_ascii=False,indent=2),encoding='utf-8')
        return 0 if all(r['passed'] for r in results) else 1
    finally:
        if forward:a.run('forward','--remove','tcp:'+forward)
        a.run('shell','settings','delete' if before=='null' else 'put','system','screen_off_timeout',*(() if before=='null' else (before,)))

if __name__=='__main__':raise SystemExit(main())
