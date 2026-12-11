"""Offline GPU color accuracy, native/compatibility scrolling and WebView quote checks."""
from __future__ import annotations
import argparse
import json
from pathlib import Path
import subprocess
import time
from local_build_resources import load_resources

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.debug'

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--reference', type=Path)
    args = parser.parse_args()
    out = ROOT / 'build/quote-color-precision-20261211'
    out.mkdir(parents=True, exist_ok=True)
    adb = str(Path(load_resources(ROOT)['androidSdk']) / 'platform-tools/adb.exe')
    def device(*command, timeout=60):
        return subprocess.check_output([adb, '-s', args.serial, *command], timeout=timeout)
    def screenshot(name):
        raw = device('exec-out', 'screencap', '-p')
        (out / (name + '.png')).write_bytes(raw[raw.index(b'\x89PNG\r\n\x1a\n'):])
    def launch(activity, *extras):
        device('shell', 'am', 'force-stop', PACKAGE)
        value = device('shell', 'am', 'start', '-W', '-n', PACKAGE + '/me.rerere.rikkahub.' + activity, *extras).decode()
        assert 'Status: ok' in value, value
    before = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
    results = []
    forward = None
    try:
        device('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
        if args.reference:
            device('push', str(args.reference), '/data/local/tmp/quote-reference.jpeg')
            device('shell', 'run-as', PACKAGE, 'cp', '/data/local/tmp/quote-reference.jpeg', 'files/quote-reference.jpeg')
        device('shell', 'run-as', PACKAGE, 'rm', '-f', 'files/quote-shader-results.json')
        launch('QuoteShaderRegressionActivity')
        report = None
        for _ in range(40):
            r = subprocess.run([adb,'-s',args.serial,'shell','run-as',PACKAGE,'cat','files/quote-shader-results.json'],capture_output=True)
            if r.returncode == 0: report = json.loads(r.stdout); break
            time.sleep(.5)
        assert report and report['passed'], report
        (out / 'gpu-results.json').write_text(json.dumps(report,indent=2))
        screenshot('gpu-reference')
        results.append({'case':'gpu-reference','passed':True,'maxRgbError':report['maxRgbError']})
        for label, compat, scenario, mode in [('native',False,'quotes','APP_BACKGROUND'),
                ('compat',True,'quotes','APP_BACKGROUND'), ('static',False,'quotes-static','APP_BACKGROUND'),
                ('theme',False,'quotes','THEME'), ('disabled',False,'quotes','APP_BACKGROUND'),
                ('web',False,'web-quotes','APP_BACKGROUND')]:
            launch('BackdropAppearanceRegressionActivity','--es','scenario',scenario,'--es','mode',mode,
                '--ez','compatQuotes',str(compat).lower(),'--ez','real',str(bool(args.reference)).lower(),
                '--ez','highlightsOff',str(label == 'disabled').lower())
            time.sleep(4)
            if label != 'web':
                device('shell','uiautomator','dump','/data/local/tmp/quote-color.xml')
                xml = device('shell','cat','/data/local/tmp/quote-color.xml').decode()
                (out / (label+'.xml')).write_text(xml,encoding='utf-8')
                assert ('QUOTE FIELD / READY' in xml) == (label in ['native','compat']), label
                if label == 'native': assert 'READY / AGSL' in xml, 'Native shader unexpectedly fell back'
                if label == 'compat': assert 'READY / TEXTURE' in xml, 'Compatibility path not active'
            screenshot(label+'-before')
            device('shell','dumpsys','gfxinfo',PACKAGE,'reset')
            for _ in range(4):
                device('shell','input','swipe','700','1800','700','600','220')
                device('shell','input','swipe','700','600','700','1800','220')
            time.sleep(.3)
            screenshot(label+'-after')
            (out/(label+'-gfxinfo.txt')).write_bytes(device('shell','dumpsys','gfxinfo',PACKAGE))
            if label == 'web':
                pid=device('shell','pidof','-s',PACKAGE).decode().strip()
                forward=device('forward','tcp:0','localabstract:webview_devtools_remote_'+pid).decode().strip()
                subprocess.run(['node',str(ROOT/'scripts/verify-quote-color-device.cjs'),forward,str(out/'web-css.json')],check=True,timeout=60)
                device('forward','--remove','tcp:'+forward); forward=None
            results.append({'case':label,'passed':True})
            (out/'device-results.json').write_text(json.dumps(results,indent=2))
            print(json.dumps(results[-1]),flush=True)
    finally:
        if forward: device('forward','--remove','tcp:'+forward)
        if before == 'null': device('shell','settings','delete','system','screen_off_timeout')
        else: device('shell','settings','put','system','screen_off_timeout',before)
        restored = device('shell','settings','get','system','screen_off_timeout').decode().strip() == before
        (out/'settings-restored.json').write_text(json.dumps({'restored':restored}))

if __name__ == '__main__': main()
