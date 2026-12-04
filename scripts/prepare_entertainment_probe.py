"""Stage unmodified, pinned public libraries for optional local entertainment QA.

Only writes build/entertainment-eval-20261203. Does not run npm hooks or modify
Android dependencies/assets. Without --fetch all resources must already exist.
"""
from __future__ import annotations
import argparse
import base64
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/entertainment-eval-20261203'
PACKAGES = [
    ('circular-natal-horoscope-js', '1.1.0', 'MsOrwRa6pgDpv9tgnhB7sKhjQcWInSW0DnbF9XFnByKLFBJGHyLZOZGBS3JBDUvL1Ot+8eotqWMx9D3VxpkqxA=='),
    ('@astrodraw/astrochart', '3.0.2', 'LopHZSXjL4FZm5xLeti6kp9z+x08vte8yA+imstZu5c1XpGyU0YR7cdML56FY594AWvNfafN8fkt2YNtwo2pzQ=='),
    ('lunar-javascript', '1.7.8', 'T79Lq2t5zjPu7nnkuUn3xFqIMIB5LCVSn6uJXQLvgWEqUGdE4KQXqQOVBaoYsVHY/8MIwFd7ol9dJ5bP2ItXUQ=='),
    ('survey-core', '3.3.0', 'eQdJxiuxI4Cs3kpSX/IBCjPtdd4rHzOEUjLetVL68PSMMjUjUpVK+VLCQ8PfI3D9ZlAKBPFymwqFunXbL0xVsA=='),
    ('survey-js-ui', '3.3.0', 'XYyYmvj73pQwP5loDHOU4wdu5QiR/yq+YjrExNxoSvviFOhekQPVIjW0rfu+RYM8v1OpUSQhr1X/HMz4NdELrw=='),
]

def download(url: str, budget: int) -> bytes:
    request = urllib.request.Request(url, headers={'User-Agent':'RikkaHub-local-entertainment-probe/1'})
    with urllib.request.urlopen(request, timeout=45) as response:
        data = response.read(budget + 1)
    if len(data) > budget:
        raise ValueError('Resource exceeds probe budget')
    return data

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch', action='store_true')
    args = parser.parse_args()
    records = []
    for name,version,digest in PACKAGES:
        short = name.split('/')[-1]
        url = f'https://registry.npmjs.org/{name}/-/{short}-{version}.tgz'
        cache = OUT/'archives'/f'{name.replace("/","-")}-{version}.tgz'
        if not cache.exists():
            if not args.fetch:
                raise FileNotFoundError(cache)
            data = download(url, 24*1024*1024)
            assert base64.b64encode(hashlib.sha512(data).digest()).decode() == digest, name
            cache.parent.mkdir(parents=True, exist_ok=True)
            cache.write_bytes(data)
        data = cache.read_bytes()
        assert base64.b64encode(hashlib.sha512(data).digest()).decode() == digest, name
        target = OUT/'node_modules'/name
        files = []
        with tarfile.open(fileobj=io.BytesIO(data),mode='r:gz') as archive:
            for member in archive.getmembers():
                path = PurePosixPath(member.name)
                if path.is_absolute() or '..' in path.parts or '\\' in member.name or not path.parts or path.parts[0] != 'package':
                    raise ValueError('Invalid archive entry: '+member.name)
                if member.isdir():
                    continue
                if not member.isfile():
                    raise ValueError('Unsupported archive member: '+member.name)
                relative = PurePosixPath(*path.parts[1:])
                # Survey packages contain source maps, hundreds of themes/locales, etc.
                # Preserve only original browser bundles, styles, license and metadata.
                if name.startswith('survey-') and not (
                    len(relative.parts)==1 and (relative.name.endswith(('.min.js','.min.css')) or relative.name in ('package.json','LICENSE','LICENSE.md','README.md'))
                    or str(relative) in ('i18n/simplified-chinese.min.js','themes/default-dark.min.js')
                ):
                    continue
                if member.size > 18*1024*1024:
                    raise ValueError('Selected file exceeds probe budget: '+member.name)
                file = target.joinpath(*relative.parts)
                body = archive.extractfile(member).read()
                file.parent.mkdir(parents=True,exist_ok=True)
                file.write_bytes(body)
                files.append({'path':str(file.relative_to(OUT)).replace('\\','/'),'bytes':len(body),'sha256':hashlib.sha256(body).hexdigest()})
        records.append({'name':name,'version':version,'url':url,'integrity':'sha512-'+digest,'archiveBytes':len(data),'files':files})
        print(f'Staged {name}@{version}: {len(files)} files',flush=True)
    (OUT/'vendor-manifest.json').write_text(json.dumps(records,indent=2)+'\n',encoding='utf-8')
    maven=[]
    for name,digest in [
        ('tyme4kt-jvm-1.5.2.jar','ed920ecf112009aec7e46116062115ce80ec6324fafaad257f64a36cbd91063b'),
        ('tyme4kt-jvm-1.5.2.pom','ff67a364a75e634470d39620de8e886cbfb8cd962812e63c65071d0147723c37'),
        ('tyme4kt-jvm-1.5.2-sources.jar','e46696b064f1c842ec1d8cff3e6d77755fa83d1112c08801a0573197f1e2dcc4'),
    ]:
        file=OUT/'tyme'/name
        url='https://repo.maven.apache.org/maven2/cn/6tail/tyme4kt-jvm/1.5.2/'+name
        if not file.exists():
            if not args.fetch: raise FileNotFoundError(file)
            body=download(url,8*1024*1024)
            assert hashlib.sha256(body).hexdigest()==digest
            file.parent.mkdir(parents=True,exist_ok=True)
            file.write_bytes(body)
        assert hashlib.sha256(file.read_bytes()).hexdigest()==digest
        maven.append({'file':name,'sha256':digest,'url':url})
    (OUT/'tyme/manifest.json').write_text(json.dumps(maven,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'archivesBytes':sum(r['archiveBytes'] for r in records),'selectedSourceBytes':sum(f['bytes'] for r in records for f in r['files'])}))
    return 0

if __name__ == '__main__':
    raise SystemExit(main())
