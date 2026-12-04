"""Prepare source-backed offline data for optional entertainment reference QA.

Downloads and generated files stay in ignored build/. No application dependencies
are changed and no downloaded install hooks or HTML scripts are executed.
"""
from __future__ import annotations
import argparse
import base64
import datetime as dt
import hashlib
from html.parser import HTMLParser
import io
import json
from pathlib import Path, PurePosixPath
import re
import tarfile
import urllib.request
import zipfile
from zoneinfo import ZoneInfo

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/entertainment-aux-20261203'
SOURCE=OUT/'sources'
CORPORA='1109305242d08d851a50f929792a0e7caa7a655b'
WHEEL_URL='https://files.pythonhosted.org/packages/0a/66/9a06c2227fedfd4919f0eaaa8b94377d9730882a7e4f95823c9a331ab5e1/tzdata-2026.6-py2.py3-none-any.whl'
WHEEL_SHA='0a10eec6e13ef16b627fabed9a5f2ba61a62b1c67f327305f4e7e412a70b4aec'
TEMPORAL_SRI='sha512-hloP58zRVCRSpgDxmqCWJNlizAlUgJFqG2ypq79DCvyv9tHjRYMDOcPFjzfl/A1/YxDvRCZz8wvZvmapQnKwFQ=='
SOURCES={
 'hko-2023.txt':'https://www.hko.gov.hk/en/gts/time/calendar/text/files/T2023e.txt',
 'hko-2024.txt':'https://www.hko.gov.hk/en/gts/time/calendar/text/files/T2024e.txt',
 'ipip-sample.html':'https://ipip.ori.org/new_ipip-50-item-scale.htm',
 'ipip-key.html':'https://ipip.ori.org/newBigFive5broadKey.htm',
 'ipip-scoring.html':'https://ipip.ori.org/newScoringInstructions.htm',
 'ipip-permission.html':'https://ipip.ori.org/newPermission.htm',
 'unicode-17.txt':'https://www.unicode.org/Public/17.0.0/ucd/UnicodeData.txt',
 'unicode-license.txt':'https://www.unicode.org/license.txt',
}
TIME_CASES=[
 {'id':'mexico','local':'2026-07-01T12:00:00','zone':'America/Mexico_City'},
 {'id':'cuba','local':'2026-12-03T12:00:00','zone':'America/Havana'},
 {'id':'new-york-gap','local':'2026-03-08T02:30:00','zone':'America/New_York'},
 {'id':'new-york-overlap','local':'2026-11-01T01:30:00','zone':'America/New_York'},
 {'id':'kathmandu','local':'2026-12-03T12:00:00','zone':'Asia/Kathmandu'},
 {'id':'shanghai-gap','local':'1991-04-14T02:30:00','zone':'Asia/Shanghai'},
 {'id':'shanghai-overlap','local':'1991-09-15T01:30:00','zone':'Asia/Shanghai'},
]

def body(path:Path,url:str,fetch:bool,limit=6*1024*1024)->bytes:
    if not path.exists():
        if not fetch:raise FileNotFoundError(f'{path}; rerun with --fetch')
        req=urllib.request.Request(url,headers={'User-Agent':'RikkaHub-offline-reference-evaluation/1'})
        with urllib.request.urlopen(req,timeout=40) as response:data=response.read(limit+1)
        if len(data)>limit:raise ValueError('Reference exceeds size budget')
        path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(data)
    return path.read_bytes()

def decode(data:bytes)->str:
    if data.startswith((b'\xff\xfe',b'\xfe\xff')):return data.decode('utf-16')
    try:return data.decode('utf-8-sig')
    except UnicodeDecodeError:return data.decode('windows-1252')

class Rows(HTMLParser):
    def __init__(self):super().__init__(convert_charrefs=True);self.rows=[];self.row=None;self.cell=None
    def handle_starttag(self,tag,attrs):
        if tag=='tr':self.row=[]
        elif tag in ('td','th') and self.row is not None:self.cell=[]
    def handle_data(self,data):
        if self.cell is not None:self.cell.append(data)
    def handle_endtag(self,tag):
        if tag in ('td','th') and self.cell is not None:
            self.row.append(' '.join(' '.join(self.cell).split()));self.cell=None
        elif tag=='tr' and self.row is not None:self.rows.append(self.row);self.row=None

def calendar(text:str,year:int)->list:
    parsed=[]
    for line in text.splitlines():
        m=re.match(r'^(\d{4})/(\d{1,2})/(\d{1,2})\s{2,}(.+?)\s{2,}(\w+)(?:\s{2,}(.*?))?\s*$',line)
        if not m:continue
        y,mo,d=map(int,m.group(1,2,3));value=m.group(4).strip()
        marker=re.match(r'(\d+)(?:st|nd|rd|th) Lunar Month',value)
        parsed.append({'date':f'{y:04d}-{mo:02d}-{d:02d}','value':value,'monthStart':int(marker[1]) if marker else None,'solarTerm':(m[6]or'').strip()})
    assert len(parsed)==(366 if year%4==0 else 365),(year,len(parsed))
    first=next(r['monthStart'] for r in parsed if r['monthStart'])
    month=12 if first==1 else first-1;lunar_year=year-1
    for row in parsed:
        if row['monthStart']:
            n=row['monthStart']
            if n==1 and abs(month)!=1:lunar_year=year
            month=-n if n==month else n;day=1
        else:day=int(row['value'])
        row['lunar']=[lunar_year,month,day]
        assert 1<=day<=30
    dates=[dt.date.fromisoformat(r['date']) for r in parsed]
    assert all((b-a).days==1 for a,b in zip(dates,dates[1:]))
    return parsed

def stage_npm(name,version,fetch,expected=None):
    meta_path=SOURCE/(name.replace('/','-').replace('@','')+'-'+version+'-metadata.json')
    meta=json.loads(body(meta_path,f'https://registry.npmjs.org/{name}/{version}',fetch))
    assert meta['version']==version
    sri=meta['dist']['integrity']
    if expected:assert sri==expected
    data=body(OUT/'archives'/(name.replace('/','-')+'-'+version+'.tgz'),meta['dist']['tarball'],fetch)
    assert sri=='sha512-'+base64.b64encode(hashlib.sha512(data).digest()).decode()
    files=[]
    with tarfile.open(fileobj=io.BytesIO(data),mode='r:gz') as archive:
        for member in archive.getmembers():
            p=PurePosixPath(member.name)
            assert not p.is_absolute() and '..' not in p.parts and '\\' not in member.name and p.parts[0]=='package'
            if member.isdir():continue
            assert member.isfile() and member.size<5*1024*1024
            target=OUT/'node_modules'/name/Path(*p.parts[1:]);target.parent.mkdir(parents=True,exist_ok=True)
            data=archive.extractfile(member).read();target.write_bytes(data)
            files.append({'path':str(target.relative_to(OUT)).replace('\\','/'),'sha256':hashlib.sha256(data).hexdigest()})
    return {'name':name,'version':version,'integrity':sri,'files':files}

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--fetch',action='store_true');args=parser.parse_args()
    SOURCE.mkdir(parents=True,exist_ok=True);manifest=[]
    for name,url in SOURCES.items():
        data=body(SOURCE/name,url,args.fetch)
        manifest.append({'path':'sources/'+name,'url':url,'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)})
    # GitHub's immutable Contents API avoids raw.githubusercontent.com DNS failures.
    for remote,name in [('data/divination/tarot_interpretations.json','tarot.json'),('README.md','corpora-readme.md')]:
        url=f'https://api.github.com/repos/dariusk/corpora/contents/{remote}?ref={CORPORA}'
        payload=json.loads(body(SOURCE/(name+'.api.json'),url,args.fetch))
        data=base64.b64decode(payload['content']);assert hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()==payload['sha']
        (SOURCE/name).write_bytes(data);manifest.append({'path':'sources/'+name,'url':url,'revision':CORPORA,'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)})
    tarot=json.loads((SOURCE/'tarot.json').read_bytes());assert len(tarot['tarot_interpretations'])==78
    hko=calendar(decode((SOURCE/'hko-2023.txt').read_bytes()),2023)+calendar(decode((SOURCE/'hko-2024.txt').read_bytes()),2024)
    rows=Rows();rows.feed(decode((SOURCE/'ipip-sample.html').read_bytes()));items=[]
    for cells in rows.rows:
        if len(cells)<3:continue
        n=re.fullmatch(r'(\d+)\.',cells[0]);key=re.fullmatch(r'\(([1-5])([+-])\)',cells[-1])
        if n and key:items.append({'id':int(n[1]),'text':cells[1],'domain':int(key[1]),'direction':key[2]})
    assert [i['id']for i in items]==list(range(1,51)),len(items)
    key_text=re.sub('<[^>]+>',' ',decode((SOURCE/'ipip-key.html').read_bytes()));key_text=' '.join(key_text.split())
    assert all(item['text'] in key_text for item in items)
    assert [sum(i['direction']=='+'for i in items if i['domain']==n)for n in range(1,6)]==[5,6,6,2,7]
    wheel=body(OUT/'archives/tzdata-2026.6.whl',WHEEL_URL,args.fetch)
    assert hashlib.sha256(wheel).hexdigest()==WHEEL_SHA
    zones={}
    with zipfile.ZipFile(io.BytesIO(wheel)) as z:
        version=re.search(r'IANA_VERSION\s*=\s*["\']([^"\']+)',z.read('tzdata/__init__.py').decode())[1];assert version=='2026f'
        for name in {r['zone']for r in TIME_CASES}:
            data=z.read('tzdata/zoneinfo/'+name);assert data.startswith(b'TZif')
            zones[name]=ZoneInfo.from_file(io.BytesIO(data),key=name)
    times=[]
    for case in TIME_CASES:
        naive=dt.datetime.fromisoformat(case['local']);zone=zones[case['zone']];valid={}
        for fold in [0,1]:
            aware=naive.replace(tzinfo=zone,fold=fold);utc=aware.astimezone(dt.timezone.utc)
            if utc.astimezone(zone).replace(tzinfo=None)==naive:
                valid[utc.isoformat().replace('+00:00','Z')]=str(aware.utcoffset())
        times.append({**case,'referenceVersion':version,'validInstants':sorted(valid),'status':{0:'gap',1:'normal',2:'overlap'}[len(valid)]})
    symbols=[];ucd={line.split(';')[0]:line.split(';')for line in (SOURCE/'unicode-17.txt').read_text().splitlines()}
    names=['白羊座','金牛座','双子座','巨蟹座','狮子座','处女座','天秤座','天蝎座','射手座','摩羯座','水瓶座','双鱼座']
    for n in range(12):
        cp=0x2648+n;record=ucd[f'{cp:04X}'];symbols.append({'label':names[n],'codepoint':f'U+{cp:04X}','unicodeName':record[1],'symbol':chr(cp),'textSymbol':chr(cp)+'\ufe0e','tropicalStartDegrees':n*30})
    references={'calendar':hko,'ipip':{'items':items,'domains':['Extraversion','Agreeableness','Conscientiousness','Emotional Stability','Intellect / Imagination'],'source':SOURCES['ipip-sample.html'],'license':'Public domain'},'timezones':times,'unicode':{'version':'17.0.0','symbols':symbols},'corpora':{'revision':CORPORA,'license':'CC0 per repository; see source description','description':tarot['description'],'cards':tarot['tarot_interpretations']}}
    (OUT/'reference-data.json').write_text(json.dumps(references,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (OUT/'source-manifest.json').write_text(json.dumps({'sources':manifest,'tzdata':{'version':'2026.6','iana':version,'url':WHEEL_URL,'sha256':WHEEL_SHA},'npm':[stage_npm('@js-temporal/polyfill','0.5.1',args.fetch,TEMPORAL_SRI),stage_npm('jsbi','4.3.2',args.fetch)]},indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'calendarDays':len(hko),'ipipItems':len(items),'timeCases':times,'tarotCards':len(tarot['tarot_interpretations']),'tarotDescription':tarot['description'],'symbols':len(symbols)},ensure_ascii=False),flush=True)
    return 0

if __name__=='__main__':raise SystemExit(main())
