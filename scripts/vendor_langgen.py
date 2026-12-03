"""Bundle the previously verified langgen ESM release, or verify bundled hashes offline."""
import argparse
import base64
import hashlib
import io
import json
from pathlib import Path
import tarfile

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / 'app/src/main/assets/text-generators/langgen-0.7.1'
INTEGRITY = 'sha512-QOlRhsRu3ri/ybPTYDrt1ITMBJzbMO+XAEzSLxluZct9YKrKmPElTi2sYqCrQ2KjChLqlEfnNxFkkmn4Kj2YXg=='

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--stage', action='store_true')
    args = parser.parse_args()
    if args.stage:
        staging = ROOT / 'build/text-generators-20261203'
        data = (staging / 'archives/@dropecho-langgen-0.7.1.tgz').read_bytes()
        assert 'sha512-' + base64.b64encode(hashlib.sha512(data).digest()).decode() == INTEGRITY
        archive = tarfile.open(fileobj=io.BytesIO(data), mode='r:gz')
        files = []
        for entry in archive.getmembers():
            name = entry.name.removeprefix('package/')
            if not name.startswith('dist/js/esm/') or not name.endswith('.js'):
                continue
            assert entry.isfile() and '..' not in Path(name).parts
            data = archive.extractfile(entry).read()
            relative = name.removeprefix('dist/js/esm/')
            dest = TARGET / relative
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)
            files.append({'path': relative, 'sha256': hashlib.sha256(data).hexdigest(), 'bytes': len(data)})
        package_data = archive.extractfile('package/package.json').read()
        assert json.loads(package_data)['version'] == '0.7.1'
        (TARGET / 'package.json').write_bytes(package_data)
        license_data = archive.extractfile('package/LICENSE.md').read()
        assert b'MIT License' in license_data and b'Benjamin Van Treese' in license_data
        (TARGET / 'LICENSE.md').write_bytes(license_data)
        files.append({'path': 'LICENSE.md', 'sha256': hashlib.sha256(license_data).hexdigest(), 'bytes': len(license_data)})
        manifest = {'package': '@dropecho/langgen', 'version': '0.7.1', 'format': 'esm', 'license': 'MIT',
                    'source': 'https://registry.npmjs.org/@dropecho/langgen/-/langgen-0.7.1.tgz', 'integrity': INTEGRITY, 'files': files}
        (TARGET / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    manifest = json.loads((TARGET / 'manifest.json').read_text())
    assert manifest['version'] == '0.7.1' and manifest['integrity'] == INTEGRITY
    for entry in manifest['files']:
        assert hashlib.sha256((TARGET / entry['path']).read_bytes()).hexdigest() == entry['sha256'], entry['path']
    print(json.dumps({'verifiedFiles': len(manifest['files']), 'bytes': sum(x['bytes'] for x in manifest['files'])}))

if __name__ == '__main__':
    main()
