"""Verify actual glyph paint and coordinate changes in the independent Debug app."""
from pathlib import Path
import argparse
import json
import subprocess
import time
from local_build_resources import load_resources

ROOT=Path(__file__).resolve().parents[1]
PACKAGE='me.rerere.rikkahub.revised.debug'
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True)
    parser.add_argument('--reference',type=Path,required=True)
    args=parser.parse_args()
    out=ROOT/'build/quote-glyph-20261211'; out.mkdir(parents=True,exist_ok=True)
    experiments=ROOT/'build/experiments/quote-glyph-20261211'; experiments.mkdir(parents=True,exist_ok=True)
    adb=str(Path(load_resources(ROOT)['androidSdk'])/'platform-tools/adb.exe')
    def device(*cmd,timeout=60):
        return subprocess.check_output([adb,'-s',args.serial,*cmd],timeout=timeout)
    def launch(activity,*extras):
        device('shell','am','force-stop',PACKAGE)
        result=device('shell','am','start','-W','-n',PACKAGE+'/me.rerere.rikkahub.'+activity,*extras).decode()
        assert 'Status: ok' in result,result
    def capture(name):
        raw=device('exec-out','screencap','-p');(out/(name+'.png')).write_bytes(raw[raw.index(b'\x89PNG\r\n\x1a\n'):])
    before=device('shell','settings','get','system','screen_off_timeout').decode().strip()
    results=[];forward=None
    try:
        device('shell','settings','put','system','screen_off_timeout','1800000')
        device('push',str(args.reference),'/data/local/tmp/quote-reference.jpeg')
        device('shell','run-as',PACKAGE,'cp','/data/local/tmp/quote-reference.jpeg','files/quote-reference.jpeg')
        for name,compat,real in [('glyph-native',False,False),('glyph-compat',True,False),('glyph-photo',False,True)]:
            device('shell','run-as',PACKAGE,'rm','-f','files/quote-glyph-results.json')
            launch('QuoteGlyphRegressionActivity','--ez','compat',str(compat).lower(),'--ez','real',str(real).lower())
            report=None
            for _ in range(120):
                probe=subprocess.run([adb,'-s',args.serial,'shell','run-as',PACKAGE,'cat','files/quote-glyph-results.json'],capture_output=True)
                if probe.returncode==0:
                    report=json.loads(probe.stdout);break
                time.sleep(.3)
            assert report, 'No glyph test report: '+name
            (out/(name+'.json')).write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
            capture(name)
            assert report['passed'],report
            assert report['backend']==('TEXTURE' if compat else 'AGSL')
            results.append({'case':name,'passed':True,'samples':sum(c['samples'] for c in report['cases']),
                'maxRgbError':max(c['maxRgbError'] for c in report['cases'])})
            if real:
                for file in ['quote-experiment-source.png','quote-experiment-points.png','quote-experiment-mask.png','quote-experiment-layout.json']:
                    (experiments/file).write_bytes(device('exec-out','run-as',PACKAGE,'cat','files/'+file))
            print(json.dumps(results[-1]),flush=True)
        for name,scenario,compat,off,mode in [('native','quotes',False,False,'APP_BACKGROUND'),
                ('compat','quotes',True,False,'APP_BACKGROUND'),('static','quotes-static',False,False,'APP_BACKGROUND'),
                ('theme','quotes',False,False,'THEME'),('disabled','quotes',False,True,'APP_BACKGROUND'),
                ('web','web-quotes',False,False,'APP_BACKGROUND')]:
            launch('BackdropAppearanceRegressionActivity','--es','scenario',scenario,'--es','mode',mode,
                '--ez','real','true','--ez','compatQuotes',str(compat).lower(),'--ez','highlightsOff',str(off).lower())
            time.sleep(3)
            capture(name+'-before')
            device('shell','dumpsys','gfxinfo',PACKAGE,'reset')
            for _ in range(3):
                device('shell','input','swipe','700','1800','700','600','240')
                device('shell','input','swipe','700','600','700','1800','240')
            capture(name+'-after')
            (out/(name+'-gfxinfo.txt')).write_bytes(device('shell','dumpsys','gfxinfo',PACKAGE))
            (out/(name+'-meminfo.txt')).write_bytes(device('shell','dumpsys','meminfo',PACKAGE))
            if name=='web':
                pid=device('shell','pidof','-s',PACKAGE).decode().strip()
                forward=device('forward','tcp:0','localabstract:webview_devtools_remote_'+pid).decode().strip()
                subprocess.run(['node',str(ROOT/'scripts/verify-quote-color-device.cjs'),forward,str(out/'web.json')],check=True,timeout=40)
                device('forward','--remove','tcp:'+forward);forward=None
            else:
                device('shell','uiautomator','dump','/data/local/tmp/quote-glyph.xml')
                xml=device('shell','cat','/data/local/tmp/quote-glyph.xml').decode()
                assert ('QUOTE FIELD / READY' in xml)==(name in ['native','compat']),name
                (out/(name+'.xml')).write_text(xml,encoding='utf-8')
            results.append({'case':name,'passed':True});print(json.dumps(results[-1]),flush=True)
        (out/'results.json').write_text(json.dumps(results,indent=2))
    finally:
        if forward:device('forward','--remove','tcp:'+forward)
        if before=='null':device('shell','settings','delete','system','screen_off_timeout')
        else:device('shell','settings','put','system','screen_off_timeout',before)
        restored=device('shell','settings','get','system','screen_off_timeout').decode().strip()==before
        (out/'settings-restored.json').write_text(json.dumps({'restored':restored}))
if __name__=='__main__':main()
