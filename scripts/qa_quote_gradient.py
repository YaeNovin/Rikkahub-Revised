"""Synthetic/photographic quote-mask checks and actual Markdown scrolling on adb."""
from pathlib import Path
import argparse,json,re,subprocess,time,xml.etree.ElementTree as ET
from local_build_resources import load_resources

ROOT=Path(__file__).resolve().parents[1]
PACKAGE='me.rerere.rikkahub.revised.debug'

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial',required=True)
    p.add_argument('--reference',type=Path)
    p.add_argument('--only',choices=['probe','scroll','all'],default='all')
    p.add_argument('--output',type=Path,default=ROOT/'build/quote-gradient-device')
    a=p.parse_args();out=a.output.resolve()
    if not out.is_relative_to((ROOT/'build').resolve()):p.error('Keep private evidence under build/')
    out.mkdir(parents=True,exist_ok=True)
    adb=str(Path(load_resources(ROOT)['androidSdk'])/'platform-tools/adb.exe')
    def device(*cmd,timeout=60):return subprocess.check_output([adb,'-s',a.serial,*cmd],timeout=timeout)
    def launch(activity,*extras):
        device('shell','am','force-stop',PACKAGE)
        r=device('shell','am','start','-W','-n',PACKAGE+'/me.rerere.rikkahub.'+activity,*extras).decode()
        assert 'Status: ok' in r,r
        return device('shell','pidof','-s',PACKAGE).decode().strip()
    def shot(name):
        data=device('exec-out','screencap','-p');start=data.index(b'\x89PNG\r\n\x1a\n')
        (out/(name+'.png')).write_bytes(data[start:])
    def diagnostics(name,pid):
        (out/(name+'-logcat.txt')).write_bytes(device('logcat','-d','--pid='+pid,'-t','1000'))
        (out/(name+'-meminfo.txt')).write_bytes(device('shell','dumpsys','meminfo',PACKAGE))
        (out/(name+'-gfxinfo.txt')).write_bytes(device('shell','dumpsys','gfxinfo',PACKAGE,'framestats'))
    before=device('shell','settings','get','system','screen_off_timeout').decode().strip()
    results=[];forward=None
    try:
        device('shell','settings','put','system','screen_off_timeout','1800000')
        if a.reference:
            device('push',str(a.reference),'/data/local/tmp/quote-reference.jpeg')
            device('shell','run-as',PACKAGE,'cp','/data/local/tmp/quote-reference.jpeg','files/quote-reference.jpeg')
        if a.only in ['probe','all']:
            for name,photo in [('synthetic',False)]+([('photo',True)] if a.reference else []):
                device('shell','run-as',PACKAGE,'rm','-f','files/quote-gradient-results.json')
                pid=launch('QuoteGradientRegressionActivity','--ez','photo',str(photo).lower())
                report=None
                for _ in range(180):
                    r=subprocess.run([adb,'-s',a.serial,'shell','run-as',PACKAGE,'cat','files/quote-gradient-results.json'],capture_output=True)
                    if r.returncode==0:report=json.loads(r.stdout);break
                    alive=subprocess.run([adb,'-s',a.serial,'shell','pidof',PACKAGE],capture_output=True)
                    if alive.returncode:break
                    time.sleep(.5)
                diagnostics(name,pid)
                for suffix in ['color','original','mask','field']:
                    r=subprocess.run([adb,'-s',a.serial,'exec-out','run-as',PACKAGE,'cat',f'files/quote-gradient-{suffix}.png'],capture_output=True)
                    if r.stdout.startswith(b'\x89PNG\r\n\x1a\n'):(out/f'{name}-{suffix}.png').write_bytes(r.stdout)
                assert report,'No quote result; inspect '+name+'-logcat.txt'
                (out/(name+'-results.json')).write_text(json.dumps(report,indent=2))
                print(json.dumps({'case':name,**report}),flush=True)
                assert report['passed'],report
                results.append({'case':name,'passed':True,'samples':sum(c['samples'] for c in report['cases'])})
        if a.only in ['scroll','all']:
            for name,scenario,mode,off in [('native','quotes','APP_BACKGROUND',False),
                ('native-solid','quotes','APP_BACKGROUND',False),
                ('static','quotes-static','APP_BACKGROUND',False),('theme','quotes','THEME',False),
                ('disabled','quotes','APP_BACKGROUND',True),('web','web-quotes','APP_BACKGROUND',False),
                ('web-solid','web-quotes','APP_BACKGROUND',False)]:
                pid=launch('BackdropAppearanceRegressionActivity','--es','scenario',scenario,'--es','mode',mode,
                    '--ez','real',str(bool(a.reference)).lower(),'--ez','highlightsOff',str(off).lower(),
                    '--ez','solidQuotes',str(name.endswith('-solid')).lower())
                time.sleep(4);shot(name+'-before')
                device('shell','uiautomator','dump','/data/local/tmp/quote-gradient.xml')
                xml=device('shell','cat','/data/local/tmp/quote-gradient.xml')
                (out/(name+'.xml')).write_bytes(xml)
                scrollable=[n for n in ET.fromstring(xml).iter('node') if n.get('scrollable')=='true']
                assert scrollable,'No scrollable fixture'
                bounds=max((list(map(int,re.findall(r'\d+',n.get('bounds','')))) for n in scrollable),
                    key=lambda b:(b[2]-b[0])*(b[3]-b[1]))
                x1,y1,x2,y2=bounds;x=(x1+x2)//2;top=y1+(y2-y1)*3//10;bottom=y1+(y2-y1)*8//10
                device('shell','dumpsys','gfxinfo',PACKAGE,'reset')
                for _ in range(4):
                    device('shell','input','swipe',str(x),str(bottom),str(x),str(top),'240')
                    device('shell','input','swipe',str(x),str(top),str(x),str(bottom),'240')
                shot(name+'-after');diagnostics(name,pid)
                assert 'FATAL EXCEPTION' not in (out/(name+'-logcat.txt')).read_text(errors='replace')
                if name.startswith('web'):
                    forward=device('forward','tcp:0','localabstract:webview_devtools_remote_'+pid).decode().strip()
                    subprocess.run(['node',str(ROOT/'scripts/verify-quote-color-device.cjs'),forward,str(out/(name+'-css.json')),
                        'solid' if name.endswith('-solid') else 'gradient'],check=True,timeout=60)
                    device('forward','--remove','tcp:'+forward);forward=None
                else:assert ('QUOTE FIELD / READY' in xml.decode())==(name=='native'),name
                results.append({'case':name,'passed':True});print(json.dumps(results[-1]),flush=True)
        (out/'results.json').write_text(json.dumps(results,indent=2))
    finally:
        if forward:device('forward','--remove','tcp:'+forward)
        if before=='null':device('shell','settings','delete','system','screen_off_timeout')
        else:device('shell','settings','put','system','screen_off_timeout',before)
        restored=device('shell','settings','get','system','screen_off_timeout').decode().strip()==before
        (out/'settings-restored.json').write_text(json.dumps({'restored':restored}))

if __name__=='__main__':main()
