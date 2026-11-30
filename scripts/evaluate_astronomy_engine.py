"""Optional local evaluation: pin Astronomy Engine 2.1.19 and JPL reference fixtures.

Downloads go to ignored build/reports, never APK assets. Node runs the actual JS API.
The default run is offline; --fetch obtains the pinned package. --refresh-references
optionally fetches live JPL data instead of using the reviewed reference fixtures.
"""
from __future__ import annotations
import argparse
import base64
import datetime
import hashlib
import io
import json
from pathlib import Path
import subprocess
import tarfile
import urllib.parse
import urllib.request

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/reports/astronomy-engine-evaluation'
VERSION='2.1.19'
INTEGRITY='sha512-8yWKNf7UeNbH458h3sAJ6ZgAjE5jTXp/mNNRFoC20j2SHwZIjAQeEsBB2Q3uCFRaTCCJRv33K2XhkhZQMXoX6w=='

def fetch(url):
    request=urllib.request.Request(url,headers={'User-Agent':'RikkaHub-astronomy-evaluation/1'})
    with urllib.request.urlopen(request,timeout=60) as response:
        body=response.read(5*1024*1024+1)
        if len(body)>5*1024*1024:raise ValueError('Evaluation resource exceeds 5 MiB')
        return body

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch',action='store_true')
    parser.add_argument('--refresh-references',action='store_true',help='Optional live JPL fetch; reviewed fixtures are used by default')
    args=parser.parse_args()
    OUT.mkdir(parents=True,exist_ok=True)
    if args.fetch:
        metadata=json.loads(fetch('https://registry.npmjs.org/astronomy-engine/'+VERSION))
        assert metadata['version']==VERSION and metadata['license']=='MIT'
        distribution=metadata['dist'];archive=fetch(distribution['tarball'])
        assert distribution['integrity']==INTEGRITY=='sha512-'+base64.b64encode(hashlib.sha512(archive).digest()).decode(), 'npm integrity mismatch'
        with tarfile.open(fileobj=io.BytesIO(archive),mode='r:gz') as package:
            for entry,target in [('package/astronomy.js','astronomy.js'),('package/astronomy.browser.min.js','astronomy.browser.min.js')]:
                source=package.extractfile(entry)
                assert source is not None
                (OUT/target).write_bytes(source.read())
        # This npm release embeds its full MIT notice in the source header, not a LICENSE member.
        license_data=(OUT/'astronomy.js').read_bytes().split(b'*/',1)[0]+b'*/\n'
        assert b'MIT License' in license_data
        (OUT/'LICENSE').write_bytes(license_data)
        manifest={'version':VERSION,'license':'MIT','registryIntegrity':distribution['integrity'],
            'fetchedAt':datetime.datetime.now(datetime.timezone.utc).isoformat(),
            'files':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in [OUT/'astronomy.js',OUT/'astronomy.browser.min.js',OUT/'LICENSE']},
            'runtimeBundled':False}
        (OUT/'manifest.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
    if args.refresh_references:
        fixtures=[]
        for name,body in [('Sun','10'),('Moon','301'),('Mars','499')]:
            query={'format':'json','COMMAND':"'"+body+"'",'EPHEM_TYPE':"'OBSERVER'",'CENTER':"'500@399'",
                'START_TIME':"'2026-11-29 00:00'",'STOP_TIME':"'2026-11-30 00:00'",'STEP_SIZE':"'1 d'",
                'QUANTITIES':"'1'",'CSV_FORMAT':"'YES'",'ANG_FORMAT':"'DEG'",'REF_SYSTEM':"'ICRF'",'EXTRA_PREC':"'YES'"}
            url='https://ssd.jpl.nasa.gov/api/horizons.api?'+urllib.parse.urlencode(query)
            result=json.loads(fetch(url));assert 'error' not in result and '$$SOE' in result.get('result',''),name
            (OUT/('horizons-'+name+'.json')).write_text(json.dumps(result,indent=2),encoding='utf-8')
            rows=result['result'].split('$$SOE',1)[1].split('$$EOE',1)[0].strip().splitlines()
            fields=[s.strip() for s in rows[0].split(',')]
            # CSV: calendar timestamp, solar-presence, lunar-presence, RA degrees, Dec degrees.
            fixtures.append({'body':name,'date':'2026-11-29T00:00:00Z','raDeg':float(fields[3]),'decDeg':float(fields[4]),
                'reference':'JPL Horizons geocentric astrometric ICRF, quantity 1','url':url})
        (OUT/'horizons-reference.json').write_text(json.dumps(fixtures,indent=2),encoding='utf-8')
    manifest=json.loads((OUT/'manifest.json').read_text(encoding='utf-8'))
    assert manifest['version']==VERSION and manifest['registryIntegrity']==INTEGRITY
    for name,digest in manifest['files'].items():
        assert hashlib.sha256((OUT/name).read_bytes()).hexdigest()==digest,name
    return subprocess.call(['node',str(ROOT/'scripts/evaluate-astronomy-engine.cjs'),str(OUT)],cwd=ROOT)

if __name__=='__main__':raise SystemExit(main())
