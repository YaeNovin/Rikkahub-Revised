"""Capture a focused foreground synthetic-font scroll flow, not an exited test process."""
import argparse
import base64
import json
from pathlib import Path
import re
import time
from android_qa import Adb, bounds, frame_summary

ROOT=Path(__file__).resolve().parents[1]
PACKAGE='me.rerere.rikkahub.revised.fontfoundationqa'

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--serial',required=True)
    parser.add_argument('--summarize-existing',action='store_true',help='Summarize saved captures without repeating the device flow')
    parser.add_argument('--control',action='store_true',help='Same text without the local-font directive')
    args=parser.parse_args();adb=Adb('adb',args.serial)
    out=ROOT/'build/font-foundation-20261205/device'/('foreground-control' if args.control else 'foreground-budget');out.mkdir(parents=True,exist_ok=True)
    def summarize():
        samples=[]
        for label in ['first','cycle-0','cycle-1','cycle-2']:
            raw=(out/f'meminfo-{label}.txt').read_text(encoding='utf-8')
            found=re.search(r'TOTAL PSS:\s*(\d+)',raw)
            if not found:raise RuntimeError('No valid saved PSS capture')
            samples.append({'label':label,'pss_kib':int(found[1])})
        summary=frame_summary((out/'gfxinfo-framestats.txt').read_text(encoding='utf-8'))
        webview=adb.run('shell','dumpsys','webviewupdate')
        current=next((line.strip() for line in webview.splitlines() if 'Current WebView package' in line),'not reported')
        report={'flow':'40 synthetic paragraphs; 18 short swipes; isolated Debug foreground','local_font_enabled':not args.control,
                'serial':args.serial,'android':adb.run('shell','getprop','ro.build.version.release'),
                'sdk':adb.run('shell','getprop','ro.build.version.sdk'),'webview':current,
                'frames':summary,'memory':samples,'one_run_not_a_leak_diagnosis':True}
        (out/'summary.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        print(json.dumps(report,ensure_ascii=False),flush=True)
    if args.summarize_existing:
        summarize();return
    before={key:adb.run('shell','settings','get',namespace,key) for namespace,key in
            [('system','screen_off_timeout'),('global','stay_on_while_plugged_in')]}
    sample='\n\n'.join(f'{i+1}. 普通正文，<span data-font="caveat">Handwritten Café, bold wrapping words and flourishes.</span> 𠮷 é → 𝓐。' for i in range(40))
    if args.control:sample=sample.replace('<span data-font="caveat">','').replace('</span>','')
    payload=base64.b64encode(json.dumps([sample],ensure_ascii=False).encode()).decode()
    samples=[]
    def active():
        current=adb.run('shell','dumpsys','activity','activities')
        resumed='\n'.join(line for line in current.splitlines() if 'topResumedActivity=' in line or 'mResumedActivity=' in line)
        if PACKAGE not in resumed:raise RuntimeError('Font fixture is no longer in the foreground; no input was sent')
    def snapshot(label):
        raw=adb.run('shell','dumpsys','meminfo',PACKAGE);(out/f'meminfo-{label}.txt').write_text(raw,encoding='utf-8')
        pss=re.search(r'TOTAL PSS:\s*(\d+)',raw)
        if not pss:raise RuntimeError('No valid foreground PSS snapshot')
        samples.append({'label':label,'pss_kib':int(pss[1])})
    try:
        adb.run('shell','settings','put','system','screen_off_timeout','1800000')
        adb.run('shell','settings','put','global','stay_on_while_plugged_in','3')
        adb.run('shell','am','force-stop',PACKAGE)
        start=adb.run('shell','am','start','-W','-n',PACKAGE+'/me.rerere.rikkahub.BaselineAlignmentActivity','--es','samples_base64',payload,timeout=60)
        (out/'launch.txt').write_text(start,encoding='utf-8')
        node=adb.wait_node(lambda n:n.get('scrollable')=='true',out/'ready.xml',PACKAGE,timeout=30)
        active();snapshot('first')
        left,top,right,bottom=bounds(node);x=(left+right)//2
        high=top+(bottom-top)*3//4;low=top+(bottom-top)//4
        adb.run('shell','dumpsys','gfxinfo',PACKAGE,'reset')
        for cycle in range(3):
            active()
            for _ in range(3):adb.run('shell','input','swipe',str(x),str(high),str(x),str(low),'180')
            for _ in range(3):adb.run('shell','input','swipe',str(x),str(low),str(x),str(high),'180')
            snapshot('cycle-'+str(cycle))
        active();frames=adb.run('shell','dumpsys','gfxinfo',PACKAGE,'framestats')
        (out/'gfxinfo-framestats.txt').write_text(frames,encoding='utf-8')
        summary=frame_summary(frames)
        adb.screenshot(out/'foreground-font-prose.png')
        tree=adb.ui(out/'theme-before.xml')
        theme=next((n for n in tree.iter('node') if n.get('package')==PACKAGE and n.get('text')=='主题切换'),None)
        if theme is not None:
            active();adb.tap(theme);time.sleep(.5);adb.screenshot(out/'foreground-font-prose-dark.png')
        summarize()
    finally:
        for namespace,key in [('system','screen_off_timeout'),('global','stay_on_while_plugged_in')]:
            value=before[key];adb.run('shell','settings','delete' if value=='null' else 'put',namespace,key,*([] if value=='null' else [value]))

if __name__=='__main__':main()
