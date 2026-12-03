"""Verify or stage the pinned, explicitly patched Lexiconlang distribution offline."""
import argparse
import base64
import difflib
import hashlib
import importlib.util
import io
import json
import posixpath
from pathlib import Path, PurePosixPath
import re
import tarfile
from prepare_text_generator_probe import PACKAGES

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / 'app/src/main/assets/text-generators/lexicon-v1'
PATCHES = Path(__file__).parent / 'lexicon-patches'
SOURCE = ROOT / 'build/text-generators-20261203/archives'

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--stage', action='store_true')
    args = parser.parse_args()
    if args.stage:
        spec = importlib.util.spec_from_file_location('lexicon_patches', PATCHES / 'apply.py')
        patcher = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(patcher)
        records, diffs = [], []
        for package, version, integrity in PACKAGES:
            if not package.startswith('@lexiconlang/'):
                continue
            short = package.split('/')[-1]
            archive_bytes = (SOURCE / f'{package.replace("/", "-")}-{version}.tgz').read_bytes()
            if base64.b64encode(hashlib.sha512(archive_bytes).digest()).decode() != integrity:
                raise ValueError('Archive integrity mismatch: ' + package)
            files = []
            with tarfile.open(fileobj=io.BytesIO(archive_bytes), mode='r:gz') as archive:
                for member in archive.getmembers():
                    name = member.name.removeprefix('package/')
                    if not ((name.startswith('dist/') and name.endswith('.js')) or name in ('LICENSE', 'package.json')):
                        continue
                    if not member.isfile() or '..' in PurePosixPath(name).parts or '\\' in name:
                        raise ValueError('Unsafe archive entry')
                    original = archive.extractfile(member).read()
                    result = original
                    if name.endswith('.js'):
                        before = original.decode('utf-8')
                        after = patcher.patch(short, name, before)
                        if after != before:
                            diffs.extend(difflib.unified_diff(before.splitlines(True), after.splitlines(True), fromfile=f'a/{short}/{name}', tofile=f'b/{short}/{name}'))
                        def resolve(match):
                            dep = match.group(1)
                            entry = f'{dep}/dist/index.js'
                            relative = posixpath.relpath(entry, posixpath.dirname(f'{short}/{name}'))
                            return 'from "' + relative + '"'
                        after = re.sub(r'from [\'"]@lexiconlang/([a-z]+)[\'"]', resolve, after)
                        result = after.encode('utf-8')
                    destination = TARGET / short / name
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    destination.write_bytes(result)
                    files.append({'path': f'{short}/{name}', 'bytes': len(result), 'upstreamSha256': hashlib.sha256(original).hexdigest(), 'sha256': hashlib.sha256(result).hexdigest()})
            records.append({'package': package, 'version': version, 'integrity': 'sha512-' + integrity, 'license': 'MIT', 'files': files})
        (TARGET / 'changes.patch').write_text(''.join(diffs), encoding='utf-8', newline='\n')
        manifest = {'adapter': 'rikkahub-lexicon-1', 'upstream': 'https://github.com/ianlintner/lexiconlang', 'packages': records,
                    'patches': ['exclusive-upper-bounds', 'whole-word-bounded-constraints', 'shared-explicit-lexicon', 'single-npc-culture', 'meaning-identifiers'],
                    'importResolution': 'Only pinned sibling ESM paths; no Node or network resolver'}
        (TARGET / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    manifest = json.loads((TARGET / 'manifest.json').read_text())
    files = [entry for package in manifest['packages'] for entry in package['files']]
    for entry in files:
        data = (TARGET / entry['path']).read_bytes()
        if hashlib.sha256(data).hexdigest() != entry['sha256']:
            raise ValueError('Asset mismatch: ' + entry['path'])
        if entry['path'].endswith('.js'):
            for dep in re.findall(r'from [\'"]([^\'"]+)[\'"]', data.decode()):
                if not dep.startswith('.') or not (TARGET / entry['path']).parent.joinpath(dep).resolve().is_relative_to(TARGET.resolve()) or not (TARGET / entry['path']).parent.joinpath(dep).is_file():
                    raise ValueError('Unresolved/remote import: ' + dep)
    print(json.dumps({'adapter': manifest['adapter'], 'verifiedFiles': len(files), 'bytes': sum(entry['bytes'] for entry in files)}))

if __name__ == '__main__':
    main()
