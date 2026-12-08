"""Stage pinned Bazi candidates in ignored build/; no install hooks or app changes."""
from __future__ import annotations

import argparse
import base64
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import tarfile
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/bazi-libraries-20261208'
PACKAGES = [
    ('lunar-javascript', '1.7.8', 'T79Lq2t5zjPu7nnkuUn3xFqIMIB5LCVSn6uJXQLvgWEqUGdE4KQXqQOVBaoYsVHY/8MIwFd7ol9dJ5bP2ItXUQ=='),
    ('lunisolar', '2.6.0', 'Q2Ph0MtYDovbX5lvvo2FvM+bFzZVZaIb70q+FyQLheZ4xuL5tvCBP/uEU5KwG+vfo0ztzGPrlIitOcGhltfwvQ=='),
    ('@lunisolar/plugin-char8ex', '0.2.5', 'CM3ZAeOC6C4qFFBmXn9t2WrwzIcMN10GZKNsq8PtrnCaiZ8AEsR4i98MXsrb51bZjA88VvI1XvHSZS3yxXRghg=='),
    ('@lunisolar/plugin-takesound', '0.1.2', 'W/hmXbK0MLsNToE4s2xbwVpFQwniSGTwLSnmCFZsABc4pNwgvvwzZjL1HVjAkkhH+5FmPsR8D60hAjk+6m+PLQ=='),
    # ^0.0.2 does NOT permit the current 0.6.x utils API.
    ('@lunisolar/utils', '0.0.2', 'ZJ9s+1GzimHQPMyihiShXfdW9zw0rF2PKikMUB5eO+K+Hl87vpbhM/lrWgYN4wtYPxFZ2uqpQ2i2zvbkD0/5Tg=='),
]
BAZI_REPO = 'ruanxiaoer888/bazi-engine'
BAZI_REF = 'f0d976c67e3d785cd5f3b6533a172dccdd05a9f9'


def resource(path: Path, url: str, fetch: bool, limit: int = 12 * 1024 * 1024) -> bytes:
    if not path.exists():
        if not fetch:
            raise FileNotFoundError(f'{path}; prepare with --fetch')
        request = urllib.request.Request(url, headers={'User-Agent': 'RikkaHub-local-bazi-probe/1'})
        last = None
        for _ in range(2):
            try:
                with urllib.request.urlopen(request, timeout=25) as response:
                    data = response.read(limit + 1)
                if len(data) > limit:
                    raise ValueError('Resource exceeds budget: ' + url)
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(data)
                break
            except (OSError, TimeoutError) as error:
                last = error
        else:
            raise last
    return path.read_bytes()


def unpack(data: bytes, target: Path, prefix: str):
    with tarfile.open(fileobj=io.BytesIO(data), mode='r:gz') as archive:
        total = 0
        for member in archive.getmembers():
            path = PurePosixPath(member.name)
            if path.is_absolute() or '..' in path.parts or '\\' in member.name or ':' in member.name or path.parts[0] != prefix:
                raise ValueError('Unsafe archive path: ' + member.name)
            if member.isdir():
                continue
            if not member.isfile() or member.size > 12 * 1024 * 1024:
                raise ValueError('Unsupported archive member: ' + member.name)
            total += member.size
            if total > 40 * 1024 * 1024:
                raise ValueError('Expanded archive exceeds budget')
            dest = target.joinpath(*path.parts[1:])
            if not dest.resolve().is_relative_to(target.resolve()):
                raise ValueError('Archive escapes probe directory')
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(archive.extractfile(member).read())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch', action='store_true')
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    records = []
    for name, version, digest in PACKAGES:
        slug = name.replace('/', '-').replace('@', '')
        meta = json.loads(resource(OUT / 'metadata' / (slug + '.json'),
            f'https://registry.npmjs.org/{urllib.parse.quote(name, safe="")}/{version}', args.fetch))
        assert meta['name'] == name and meta['version'] == version
        assert meta['dist']['integrity'] == 'sha512-' + digest
        data = resource(OUT / 'archives' / (slug + '.tgz'), meta['dist']['tarball'], args.fetch)
        assert base64.b64encode(hashlib.sha512(data).digest()).decode() == digest
        unpack(data, OUT / 'node_modules' / name, 'package')
        records.append({'name': name, 'version': version, 'license': meta.get('license'),
            'integrity': meta['dist']['integrity'], 'url': meta['dist']['tarball'], 'archiveBytes': len(data),
            'dependencies': meta.get('dependencies', {}), 'peerDependencies': meta.get('peerDependencies', {})})
        print('Staged', name, version, flush=True)

    # Use the named GitHub project, never the unrelated npm package with the same name.
    for name in ['engine/engine.dist.js', 'LICENSE', 'LICENSE-DATA', 'README.md']:
        url = f'https://api.github.com/repos/{BAZI_REPO}/contents/{name}?ref={BAZI_REF}'
        meta = json.loads(resource(OUT / 'metadata' / ('bazi-engine-' + Path(name).name + '.json'), url, args.fetch))
        data = base64.b64decode(meta['content'])
        assert hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest() == meta['sha']
        target = OUT / 'vendor/bazi-engine' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        records.append({'name': BAZI_REPO + '/' + name, 'ref': BAZI_REF, 'gitBlob': meta['sha'],
            'sha256': hashlib.sha256(data).hexdigest(), 'bytes': len(data), 'url': url})
    print('Staged GitHub bazi-engine', BAZI_REF, flush=True)

    meta = json.loads(resource(OUT / 'metadata/sxtwl.json', 'https://pypi.org/pypi/sxtwl/2.0.7/json', args.fetch))
    item = next(x for x in meta['urls'] if x['filename'] == 'sxtwl-2.0.7.tar.gz')
    assert item['digests']['sha256'] == '38b24472389f7f6f3521c2c99e4b5e86c0184c7d6eb02e5409c239d21f0a6512'
    data = resource(OUT / 'archives' / item['filename'], item['url'], args.fetch)
    assert hashlib.sha256(data).hexdigest() == item['digests']['sha256']
    unpack(data, OUT / 'vendor/sxtwl', 'sxtwl-2.0.7')
    records.append({'name': 'sxtwl', 'version': '2.0.7', 'url': item['url'], 'sha256': item['digests']['sha256'],
        'bytes': len(data), 'licenseMetadata': meta['info'].get('license'), 'mode': 'C++ source probe'})
    (OUT / 'vendor-manifest.json').write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print('Staged sxtwl 2.0.7 sources; no system packages installed', flush=True)


if __name__ == '__main__':
    main()
