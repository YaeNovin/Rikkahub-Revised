"""Build bounded offline civil-time tables from pinned IANA TZif data, never host tzdata.

The pure Python parser supplies explicit/POSIX candidates; CPython's independent C
ZoneInfo implementation verifies every emitted boundary and interval. Private
zoneinfo fields are build-time only and checked, never shipped as a runtime API.
"""
from __future__ import annotations
import argparse
import bisect
import datetime as dt
import gzip
import hashlib
import io
import json
from pathlib import Path
import struct
import urllib.request
import zipfile
from zoneinfo import ZoneInfo
from zoneinfo._zoneinfo import ZoneInfo as PythonZoneInfo
from prepare_entertainment_auxiliary import WHEEL_URL, WHEEL_SHA

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'app/src/main/resources/timezones'
EPOCH=dt.datetime(1970,1,1,tzinfo=dt.timezone.utc)
START=int(dt.datetime(1899,1,1,tzinfo=dt.timezone.utc).timestamp())
END=int(dt.datetime(2102,1,1,tzinfo=dt.timezone.utc).timestamp())

def generate(wheel:Path):
    blob=wheel.read_bytes();assert hashlib.sha256(blob).hexdigest()==WHEEL_SHA
    archive=zipfile.ZipFile(io.BytesIO(blob))
    assert b'IANA_VERSION = "2026f"' in archive.read('tzdata/__init__.py')
    names=sorted(archive.read('tzdata/zones').decode().splitlines())
    rules=[];rule_ids={};zones={};golden=[];boundary_checks=0
    for name in names:
        data=archive.read('tzdata/zoneinfo/'+name)
        c=ZoneInfo.from_file(io.BytesIO(data),key=name)
        py=PythonZoneInfo.from_file(io.BytesIO(data),key=name)
        def offset(t):return int((EPOCH+dt.timedelta(seconds=t)).astimezone(c).utcoffset().total_seconds())
        candidates=set(py._trans_utc)
        tail=py._tz_after
        if hasattr(tail,'transitions'):
            for year in range(1898,2104):
                a,b=tail.transitions(year)
                for t in (int(a-tail.std.utcoff.total_seconds()),int(b-tail.dst.utcoff.total_seconds())):
                    if not py._trans_utc or t>py._trans_utc[-1]:candidates.add(t)
        candidates=sorted(t for t in candidates if START<t<END and offset(t-1)!=offset(t))
        transitions=tuple((t,offset(t)) for t in candidates)
        key=(offset(START),transitions)
        if key not in rule_ids:rule_ids[key]=len(rules);rules.append(key)
        zones[name]=rule_ids[key]
        def lookup(t):
            i=bisect.bisect_right(candidates,t)-1
            return transitions[i][1] if i>=0 else key[0]
        # Exhaustive transition edges and interval midpoints against the C reader.
        for t in candidates:
            for point in (t-1,t,t+1):assert lookup(point)==offset(point),(name,point)
            boundary_checks+=3
        edges=[START,*candidates,END]
        for a,b in zip(edges,edges[1:]):assert lookup((a+b)//2)==offset((a+b)//2)
        # Independent daily sweep detects missing future transitions/candidate bugs.
        for t in range(START,END,86400):assert lookup(t)==offset(t),(name,t)
        # Compact cross-runtime oracle includes each zone, historical/future dates,
        # first/last and recent transitions. UTC -> local -> valid-offset inversion.
        points={START+86400,END-86401,0,1796299200}
        if candidates:
            selected={candidates[0],candidates[-1],min(candidates,key=lambda x:abs(x-1796299200))}
            points.update(t+d for t in selected for d in (-1,0,1))
        for t in sorted(points):
            local=(EPOCH+dt.timedelta(seconds=t)).astimezone(c)
            golden.append([name,t,offset(t),local.replace(tzinfo=None).isoformat()])
    def utf(text):
        b=text.encode('ascii');return struct.pack('>H',len(b))+b
    stream=io.BytesIO();stream.write(b'RKTZ1'+utf('2026f')+struct.pack('>qqH',START,END,len(rules)))
    for initial,transitions in rules:
        stream.write(struct.pack('>iH',initial,len(transitions)))
        for t,o in transitions:stream.write(struct.pack('>qi',t,o))
    stream.write(struct.pack('>H',len(zones)))
    for name,index in zones.items():stream.write(utf(name)+struct.pack('>H',index))
    raw=stream.getvalue();compressed=gzip.compress(raw,mtime=0)
    OUT.mkdir(parents=True,exist_ok=True)
    (OUT/'iana-2026f.bin.gz').write_bytes(compressed)
    metadata={'format':1,'ianaVersion':'2026f','tzdataVersion':'2026.6','utcStart':START,'utcEndExclusive':END,
              'zones':len(zones),'ruleGroups':len(rules),'offsetTransitions':sum(len(t) for _,t in rules),
              'dataSha256':hashlib.sha256(compressed).hexdigest(),'bytes':len(compressed),'decodedBytes':len(raw),
              'source':WHEEL_URL,'sourceSha256':WHEEL_SHA,'ianaSource':'https://data.iana.org/time-zones/tzdata2026f.tar.gz',
              'notes':'Finite transitions for 1899..2101 UTC, explicit TZif plus POSIX tail, including aliases; no leap-second scale conversion.'}
    (OUT/'manifest.json').write_text(json.dumps(metadata,indent=2)+'\n',encoding='utf-8')
    (OUT/'LICENSE').write_bytes(archive.read('tzdata-2026.6.dist-info/licenses/LICENSE'))
    (OUT/'LICENSE-APACHE').write_bytes(archive.read('tzdata-2026.6.dist-info/licenses/licenses/LICENSE_APACHE'))
    fixture=gzip.compress((json.dumps({'version':'2026f','cases':golden},separators=(',',':'))+'\n').encode(),mtime=0)
    for target in ('app/src/test/resources/timezones/oracle.json.gz','app/src/androidTest/assets/timezones/oracle.json.gz'):
        path=ROOT/target;path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(fixture)
    report=ROOT/'build/timezones';report.mkdir(parents=True,exist_ok=True)
    (report/'preparation.json').write_text(json.dumps({**metadata,'boundaryAssertions':boundary_checks,'oracleCases':len(golden),'dailySweepDaysPerZone':len(range(START,END,86400))},indent=2)+'\n')
    print(json.dumps({**metadata,'oracleCases':len(golden),'boundaryAssertions':boundary_checks},indent=2))

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--wheel',type=Path,default=ROOT/'build/entertainment-aux-20261203/archives/tzdata-2026.6.whl')
    parser.add_argument('--fetch',action='store_true')
    args=parser.parse_args()
    if not args.wheel.exists() and args.fetch:
        args.wheel.parent.mkdir(parents=True,exist_ok=True)
        with urllib.request.urlopen(WHEEL_URL,timeout=45) as response:args.wheel.write_bytes(response.read(2_000_000))
    generate(args.wheel)
