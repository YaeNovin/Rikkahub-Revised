"""Pin and vendor offline sky assets. Downloads are build-time only; no npm lifecycle scripts."""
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
CACHE = ROOT / 'build/offline-sky-vendor'
ASSETS = ROOT / 'app/src/main/assets/html/renderers/sky-v1'
PACKAGES = {
    'd3-celestial': ('0.7.35', 'sha512-cURxIl0E+FGWnYj6gTDt80SjuiM9lklcGykj/skVy7glDg5nj/QxTUoPPArU+bpEQ+1fLy5hi920OvJ/TgliRw=='),
    'maplibre-gl': ('6.4.1', 'sha512-KzxQKtfBu/pSz1C+yW1hNS9eyj2h2lC7ufdAi6/SEt177n3oAfDfmUmslRfJdXY7ReAFBcnvwsqmiyoDhtA9GQ=='),
}
FILES = {
    'd3-celestial': {
        'celestial.min.js': 'vendor/d3-celestial-0.7.35/celestial.min.js',
        'lib/d3.min.js': 'vendor/d3-celestial-0.7.35/d3-3.5.17.min.js',
        'LICENSE': 'licenses/d3-celestial-0.7.35-BSD-3-Clause.txt',
        'readme.md': 'licenses/d3-celestial-0.7.35-README.md',
        'data/readme.md': 'licenses/d3-celestial-data-README.md',
        'data/stars.6.json': 'data/stars.6.json',
        'data/constellations.lines.json': 'data/constellations.lines.json',
        'data/mw.json': 'data/mw.json',
    },
    'maplibre-gl': {**{f'dist/{name}': f'vendor/maplibre-gl-6.4.1/{name}' for name in
        ['maplibre-gl.mjs', 'maplibre-gl-shared.mjs', 'maplibre-gl-worker.mjs', 'maplibre-gl.css']},
        'LICENSE.txt': 'licenses/maplibre-gl-6.4.1-LICENSE.txt'},
}

def archive(name, fetch=False):
    version, integrity = PACKAGES[name]
    target = CACHE / f'{name}-{version}.tgz'
    if fetch and not target.exists():
        target.parent.mkdir(parents=True, exist_ok=True)
        request = urllib.request.Request(f'https://registry.npmjs.org/{name}/-/{name}-{version}.tgz',
                                         headers={'User-Agent': 'RikkaHub-offline-sky-vendor/1'})
        with urllib.request.urlopen(request, timeout=40) as response:
            content = response.read(32 * 1024 * 1024 + 1)
        if len(content) > 32 * 1024 * 1024:
            raise ValueError('Package exceeds 32 MiB')
        if 'sha512-' + base64.b64encode(hashlib.sha512(content).digest()).decode() != integrity:
            raise ValueError('Package integrity mismatch: ' + name)
        target.write_bytes(content)
    content = target.read_bytes()
    if 'sha512-' + base64.b64encode(hashlib.sha512(content).digest()).decode() != integrity:
        raise ValueError('Cached package integrity mismatch: ' + name)
    return tarfile.open(fileobj=io.BytesIO(content), mode='r:gz')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch', action='store_true')
    parser.add_argument('--inspect', action='store_true')
    args = parser.parse_args()
    entries = []
    for name in PACKAGES if args.fetch or args.inspect else []:
        with archive(name, args.fetch) as package:
            if args.inspect:
                print(name, json.dumps([{'name': m.name, 'bytes': m.size} for m in package.getmembers()
                    if m.isfile() and (not name == 'maplibre-gl' or m.name.startswith('package/dist/') or 'LICENSE' in m.name)], indent=2))
            if args.fetch:
                for source, destination in FILES[name].items():
                    content = package.extractfile('package/' + source).read()
                    target = ASSETS / destination
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(content)
                    entries.append(dict(path=destination, bytes=len(content), sha256=hashlib.sha256(content).hexdigest(),
                                        package=name, member=source))
    if args.fetch:
        license_url = 'https://raw.githubusercontent.com/d3/d3/v3.5.17/LICENSE'
        target = ASSETS / 'licenses/d3-3.5.17-BSD-3-Clause.txt'
        if target.exists():
            content = target.read_bytes()
        else:
            with urllib.request.urlopen(license_url, timeout=25) as response:
                content = response.read(10000)
        if b'Michael Bostock' not in content or b'Redistribution and use' not in content:
            raise ValueError('Unexpected D3 license')
        target.write_bytes(content)
        entries.append(dict(path=str(target.relative_to(ASSETS)).replace('\\', '/'), bytes=len(content),
                            sha256=hashlib.sha256(content).hexdigest(), source=license_url))
        manifest = dict(schemaVersion=1, runtimeNetwork=False, packages={name:dict(version=v, integrity=h,
            source=f'https://registry.npmjs.org/{name}/-/{name}-{v}.tgz') for name,(v,h) in PACKAGES.items()}, files=entries)
        (ASSETS / 'manifest.json').write_text(json.dumps(manifest, indent=2)+'\n', encoding='utf-8', newline='\n')
    manifest = json.loads((ASSETS / 'manifest.json').read_text(encoding='utf-8'))
    for entry in manifest['files']:
        content = (ASSETS / entry['path']).read_bytes()
        if hashlib.sha256(content).hexdigest() != entry['sha256']:
            raise ValueError('Asset mismatch: ' + entry['path'])
    print(json.dumps(dict(verifiedFiles=len(manifest['files']), totalBytes=sum(f['bytes'] for f in manifest['files']))))
    return 0

if __name__ == '__main__':
    raise SystemExit(main())
