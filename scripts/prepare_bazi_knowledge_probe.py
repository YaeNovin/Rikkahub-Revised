"""Stage fixed offline knowledge candidates in build/; never install plugin hooks."""
from __future__ import annotations
import argparse
import base64
import hashlib
import json
from pathlib import Path
import urllib.parse
from prepare_bazi_library_probe import resource, unpack

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/bazi-knowledge-20261208'
PACKAGES = [
    ('dsh-metaphysics', '0.86.4', 'jLLG3n3cG9B1MJVWY/4ZG3Mv2FLn4CVZXeh+TuJh8MOuLJoddqEmF9EAtqMo6jwo0RMMIxHC4ZScjQh6RrE5Eg=='),
    ('fuse.js', '7.5.0', 'sQtrEfA+ez/3G0cCZecF70oqpCRttCexYUG4mUrtWL49ULUzUyxokt5kyqwtKzj1270RaKih+hcP3qLcumccow=='),
    ('opencc-js', '1.4.2', 'EdcspgdROiCCZDM+jZR6Pa670xW+EW2QhctPBQ8gRjg6lrx4IHEl+2s+kt5izk/TkxVRgdWuFgaGkaEdIUfdaw=='),
]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fetch', action='store_true')
    args = parser.parse_args()
    records = []
    for name, version, digest in PACKAGES:
        meta = json.loads(resource(OUT / 'metadata' / (name + '.json'),
            f'https://registry.npmjs.org/{urllib.parse.quote(name, safe="")}/{version}', args.fetch))
        assert meta['name'] == name and meta['version'] == version
        integrity = meta['dist']['integrity']
        assert integrity == 'sha512-' + digest
        data = resource(OUT / 'archives' / (name + '.tgz'), meta['dist']['tarball'], args.fetch)
        assert base64.b64encode(hashlib.sha512(data).digest()).decode() == integrity.removeprefix('sha512-')
        unpack(data, OUT / 'node_modules' / name, 'package')
        records.append({'name': name, 'version': version, 'integrity': integrity,
            'license': meta.get('license'), 'url': meta['dist']['tarball'], 'archiveBytes': len(data),
            'dependencies': meta.get('dependencies', {}), 'gitHead': meta.get('gitHead')})
    (OUT / 'manifest.json').write_text(json.dumps(records, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(records, ensure_ascii=True, indent=2))


if __name__ == '__main__':
    main()
