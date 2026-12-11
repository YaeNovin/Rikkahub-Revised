"""Real-device image-details backdrops and production chat-content controls."""
from pathlib import Path
from collections import Counter
import argparse,io,json,re,subprocess,time,xml.etree.ElementTree as ET
from PIL import Image
from local_build_resources import load_resources
ROOT=Path(__file__).resolve().parents[1];PACKAGE='me.rerere.rikkahub.revised.debug'

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True)
    p.add_argument('--output',type=Path,default=ROOT/'build/content-preferences-device')
    p.add_argument('--only',choices=['all','preview','settings'],default='all')
    p.add_argument('--effects',action='store_true',help='Enable overlay effects; the source-color probe keeps blur radius at zero')
    a=p.parse_args();out=a.output.resolve()
    if not out.is_relative_to((ROOT/'build').resolve()):p.error('Keep device evidence under build/')
    out.mkdir(parents=True,exist_ok=True)
    adb=str(Path(load_resources(ROOT)['androidSdk'])/'platform-tools/adb.exe')
    def device(*cmd,timeout=60):return subprocess.check_output([adb,'-s',a.serial,*cmd],timeout=timeout)
    def launch(scenario,material='ACRYLIC',dark=False,imported=False):
        device('shell','am','force-stop',PACKAGE)
        r=device('shell','am','start','-W','-n',PACKAGE+'/me.rerere.rikkahub.ContentPreferencesRegressionActivity',
            '--es','scenario',scenario,'--es','material',material,'--ez','dark',str(dark).lower(),
            '--ez','imported',str(imported).lower(),'--ez','effects',str(a.effects).lower()).decode()
        assert 'Status: ok' in r,r
        time.sleep(1)
    def tree(name):
        device('shell','uiautomator','dump','/data/local/tmp/content-preferences.xml')
        data=device('shell','cat','/data/local/tmp/content-preferences.xml');(out/(name+'.xml')).write_bytes(data)
        return ET.fromstring(data)
    def bounds(n):return list(map(int,re.findall(r'\d+',n.get('bounds',''))))
    def tap(n):
        l,t,r,b=bounds(n);device('shell','input','tap',str((l+r)//2),str((t+b)//2));time.sleep(.3)
    def find(root,text):return next(n for n in root.iter('node') if n.get('text')==text)
    def screenshot(name):
        raw=device('exec-out','screencap','-p');raw=raw[raw.index(b'\x89PNG\r\n\x1a\n'):]
        (out/(name+'.png')).write_bytes(raw);return Image.open(io.BytesIO(raw)).convert('RGB')
    def switch(root,label):
        parent={c:n for n in root.iter() for c in n};n=find(root,label)
        while n in parent:
            n=parent[n];targets=[c for c in n.iter('node') if c.get('checkable')=='true' and c.get('class')!='android.widget.RadioButton']
            if len(targets)==1:return targets[0]
        raise AssertionError('No switch: '+label)
    def state():return json.loads(device('shell','run-as',PACKAGE,'cat','files/content-preferences-results.json'))
    old=device('shell','settings','get','system','screen_off_timeout').decode().strip();results=[]
    try:
        device('shell','settings','put','system','screen_off_timeout','1800000')
        for imported in ([False,True] if a.only in ['all','preview'] else []):
            for material in ['MICA','ACRYLIC']:
                for dark in [False,True]:
                    name=f'preview-{imported}-{material}-{dark}';launch('preview',material,dark,imported)
                    root=tree(name+'-preview')
                    info=next(n for n in root.iter('node') if n.get('content-desc')=='图片详细信息')
                    tap(info);time.sleep(.5);root=tree(name+'-details');image=screenshot(name)
                    title=find(root,'图片详细信息');l,t,r,b=bounds(title)
                    # Text-free strip immediately below the title, located from
                    # the real UI tree. Red page vs green image are unambiguous.
                    pixels=Counter(image.crop((l,b+2,r,b+12)).getdata());color,count=pixels.most_common(1)[0]
                    assert color[1]>color[0]+40 and color[1]>color[2]+25,(name,color)
                    tap(find(root,'关闭'));root=tree(name+'-closed')
                    assert any(n.get('content-desc')=='图片详细信息' for n in root.iter('node'))
                    device('shell','input','keyevent','4')
                    results.append({'case':name,'effects':a.effects,'backdropRgb':color,'passed':True});print(json.dumps(results[-1]),flush=True)
        for dark in ([False,True] if a.only in ['all','settings'] else []):
            launch('settings',dark=dark);root=tree('settings-'+str(dark))
            tap(find(root,'纯色'));assert state()['quoteHighlightStyle']=='SOLID'
            root=tree('settings-solid-'+str(dark));tap(switch(root,'引号文字高亮'))
            assert state()['highlightQuotedText'] is False
            root=tree('settings-off-'+str(dark))
            disabled=find(root,'渐变色');parent={c:n for n in root.iter() for c in n}
            assert disabled.get('enabled')=='false' or parent[disabled].get('enabled')=='false'
            tap(switch(root,'Gemini 音频预处理'));assert state()['preprocessGeminiAudio'] is False
            root=tree('settings-audio-off-'+str(dark));tap(switch(root,'引号文字高亮'))
            assert state()['highlightQuotedText'] is True and state()['quoteHighlightStyle']=='SOLID'
            root=tree('settings-on-'+str(dark));tap(find(root,'渐变色'))
            assert state()['quoteHighlightStyle']=='GRADIENT'
            screenshot('settings-final-'+str(dark));results.append({'case':'settings-'+str(dark),'passed':True})
            print(json.dumps(results[-1]),flush=True)
        (out/'results.json').write_text(json.dumps(results,indent=2))
    finally:
        if old=='null':device('shell','settings','delete','system','screen_off_timeout')
        else:device('shell','settings','put','system','screen_off_timeout',old)
        (out/'settings-restored.json').write_text(json.dumps({'restored':device('shell','settings','get','system','screen_off_timeout').decode().strip()==old}))

if __name__=='__main__':main()
