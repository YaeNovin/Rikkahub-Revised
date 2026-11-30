"""Vendor the pinned Tracery grammar engine; offline verification is the default."""
from __future__ import annotations
import argparse
import base64
import hashlib
import io
import json
from pathlib import Path
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets/html/renderers/tracery-v1'
CACHE = ROOT / 'build/tracery-vendor/tracery-grammar-2.8.4.tgz'
URL = 'https://registry.npmjs.org/tracery-grammar/-/tracery-grammar-2.8.4.tgz'
INTEGRITY = 'sha512-jUo1Qn1BY6dmlidn8pvbEiVOGVPcw19Qi+6CC+DrS4uJYFfVYLA//KguHU2bDfZrOFxlPkZfN7qf63elYm2pSQ=='
UPSTREAM_COMMIT = '11db07cb8e3564477de7b9d1eef0b5bb5bd6f391'

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch', action='store_true')
    parser.add_argument('--inspect', action='store_true')
    args = parser.parse_args()
    if args.fetch and not CACHE.exists():
        with urllib.request.urlopen(URL, timeout=30) as response:
            content = response.read(2 * 1024 * 1024 + 1)
        if len(content) > 2 * 1024 * 1024:
            raise ValueError('Tracery archive exceeds limit')
        if 'sha512-' + base64.b64encode(hashlib.sha512(content).digest()).decode() != INTEGRITY:
            raise ValueError('Tracery archive integrity mismatch')
        CACHE.parent.mkdir(parents=True, exist_ok=True)
        CACHE.write_bytes(content)
    if args.fetch or args.inspect:
        content = CACHE.read_bytes()
        if 'sha512-' + base64.b64encode(hashlib.sha512(content).digest()).decode() != INTEGRITY:
            raise ValueError('Tracery archive integrity mismatch')
        with tarfile.open(fileobj=io.BytesIO(content), mode='r:gz') as archive:
            if args.inspect:
                for entry in archive.getmembers():
                    if entry.isfile():
                        print(entry.name, entry.size)
                return 0
            files = []
            ASSETS.mkdir(parents=True, exist_ok=True)
            for source, target in [('tracery.js','tracery-grammar-2.8.4.js'),('package.json','package-2.8.4.json'),('README.md','README-2.8.4.md')]:
                body = archive.extractfile('package/' + source).read()
                (ASSETS / target).write_bytes(body)
                files.append(dict(path=target,sha256=hashlib.sha256(body).hexdigest(),bytes=len(body),member=source))
            license_target = ASSETS / 'galaxykate-Apache-2.0.txt'
            if not license_target.exists():
                request = urllib.request.Request(f'https://api.github.com/repos/galaxykate/tracery/contents/LICENSE.MD?ref={UPSTREAM_COMMIT}',
                                                 headers={'User-Agent':'RikkaHub-tracery-vendor/1'})
                with urllib.request.urlopen(request,timeout=25) as response:
                    record = json.load(response)
                body = base64.b64decode(record['content'])
                if b'Apache License' not in body:
                    raise ValueError('Unexpected upstream license')
                license_target.write_bytes(body)
            body = license_target.read_bytes()
            files.append(dict(path=license_target.name,sha256=hashlib.sha256(body).hexdigest(),bytes=len(body),upstreamCommit=UPSTREAM_COMMIT))
            manifest = dict(package='tracery-grammar',version='2.8.4',source=URL,integrity=INTEGRITY,
                npmLicenseMetadata='ISC',originalProject='https://github.com/galaxykate/tracery',originalLicense='Apache-2.0',
                licenseNote='npm tarball contains no LICENSE. Original Apache notice and npm package metadata are retained separately; no claim of dual licensing.',files=files)
            (ASSETS / 'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8',newline='\n')
    manifest = json.loads((ASSETS / 'manifest.json').read_text(encoding='utf-8'))
    if manifest['integrity'] != INTEGRITY or manifest['version'] != '2.8.4':
        raise ValueError('Tracery version/integrity mismatch')
    for entry in manifest['files']:
        if hashlib.sha256((ASSETS / entry['path']).read_bytes()).hexdigest() != entry['sha256']:
            raise ValueError('Tracery asset mismatch: '+entry['path'])
    print(json.dumps(dict(verifiedFiles=len(manifest['files']),bytes=sum(e['bytes'] for e in manifest['files']))))
    return 0

if __name__ == '__main__':
    raise SystemExit(main())
