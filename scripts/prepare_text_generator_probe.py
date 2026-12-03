"""Stage pinned naming libraries for local evaluation, without npm install hooks.

Downloads require --fetch. Only build/text-generators-20261203 is populated;
Android assets and the project's dependency manifests are never changed.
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
OUT = ROOT / 'build/text-generators-20261203'
PACKAGES = [
    ('@dropecho/langgen', '0.7.1', 'QOlRhsRu3ri/ybPTYDrt1ITMBJzbMO+XAEzSLxluZct9YKrKmPElTi2sYqCrQ2KjChLqlEfnNxFkkmn4Kj2YXg=='),
    ('@lexiconlang/core', '0.2.0', 'sw2aSUAhCzi6W4XxK6GF/Hvh73/cMR/YyACtKnxDlzf9P3jQliBPqonSu5RMbYapk4LHkW331U5hxZLdnN4ZLA=='),
    ('@lexiconlang/language', '0.3.0', 'PG8FYsZVxeRnqTkoLDsT1PNvOuMqt3ybyTCiQMc4d325WT8dIZv+xeJ15zSXzuTXhqUvEHbe1CAOfAqDkXvIYg=='),
    ('@lexiconlang/grammar', '0.2.0', 'MK/cJwae9SDFj3J6CYHpI5I7ZkdvAMRSNnUbAyBXOmGWQWi+zz/rLRS7s5Bvb8xsms1yOKDFr/rTan7g/rtm/Q=='),
    ('@lexiconlang/markov', '0.2.0', 'n6rBBxjHUxqmdRHWEBZfWX6DFJpf3JaDt5h4kFZgFn8VPwt0YjGK79ADmqCrQCz12VG3Nc1qHh/0OflW3/zCTA=='),
    ('@lexiconlang/fantasy', '0.4.0', '+FJ6mGCQtSAG/rt4L1mi8XYYnnvR/uKHfWq5/sGj2AGtDBKgPJpZulN9D6Gse9rMA2aXGMqmjYWT19Nr26j1eQ=='),
]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch', action='store_true')
    args = parser.parse_args()
    records = []
    locked = {name: version for name, version, _ in PACKAGES}
    for name, version, integrity in PACKAGES:
        short = name.split('/')[-1]
        url = f'https://registry.npmjs.org/{name}/-/{short}-{version}.tgz'
        cache = OUT / 'archives' / f'{name.replace("/", "-")}-{version}.tgz'
        if not cache.exists():
            if not args.fetch:
                raise FileNotFoundError(f'{cache}; rerun with --fetch')
            request = urllib.request.Request(url, headers={'User-Agent': 'RikkaHub-local-text-probe/1'})
            with urllib.request.urlopen(request, timeout=30) as response:
                data = response.read(4 * 1024 * 1024 + 1)
            if len(data) > 4 * 1024 * 1024:
                raise ValueError('Archive exceeds local probe budget')
            if base64.b64encode(hashlib.sha512(data).digest()).decode() != integrity:
                raise ValueError(f'Integrity mismatch: {name}@{version}')
            cache.parent.mkdir(parents=True, exist_ok=True)
            cache.write_bytes(data)
        data = cache.read_bytes()
        if base64.b64encode(hashlib.sha512(data).digest()).decode() != integrity:
            raise ValueError(f'Cached archive integrity mismatch: {name}@{version}')
        files = []
        target = OUT / 'node_modules' / name
        with tarfile.open(fileobj=io.BytesIO(data), mode='r:gz') as archive:
            total = 0
            for member in archive.getmembers():
                path = PurePosixPath(member.name)
                if path.is_absolute() or '..' in path.parts or '\\' in member.name or not path.parts or path.parts[0] != 'package':
                    raise ValueError(f'Unsafe archive path: {member.name}')
                if member.isdir():
                    continue
                if not member.isfile():
                    raise ValueError(f'Unsupported archive entry: {member.name}')
                total += member.size
                if total > 16 * 1024 * 1024 or len(files) >= 1000:
                    raise ValueError('Unpacked archive exceeds budget')
                relative = Path(*path.parts[1:])
                destination = target / relative
                if not destination.resolve().is_relative_to(target.resolve()):
                    raise ValueError('Archive escaped staging directory')
                body = archive.extractfile(member).read()
                destination.parent.mkdir(parents=True, exist_ok=True)
                destination.write_bytes(body)
                files.append({'path': relative.as_posix(), 'bytes': len(body), 'sha256': hashlib.sha256(body).hexdigest()})
        package = json.loads((target / 'package.json').read_text(encoding='utf-8'))
        if package['name'] != name or package['version'] != version:
            raise ValueError('Unexpected package identity')
        for dependency, required in package.get('dependencies', {}).items():
            if locked.get(dependency) != required:
                raise ValueError(f'Unpinned dependency: {dependency}@{required}')
        records.append({'package': name, 'version': version, 'url': url,
                        'integrity': 'sha512-' + integrity, 'archiveBytes': len(data),
                        'unpackedBytes': total, 'files': files, 'dependencies': package.get('dependencies', {})})
    manifest = {'scope': 'local evaluation only; not bundled in Android', 'packages': records}
    (OUT / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({'packages': len(records), 'archiveBytes': sum(p['archiveBytes'] for p in records),
                      'unpackedBytes': sum(p['unpackedBytes'] for p in records), 'output': str(OUT)}))
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
