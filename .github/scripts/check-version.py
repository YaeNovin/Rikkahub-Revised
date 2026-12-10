"""Validate release metadata without evaluating Gradle or executing PR code."""
import argparse
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
POLICY = json.loads((ROOT / '.github/ci-policy.json').read_text(encoding='utf-8'))['versions']
NUMERIC = re.compile(r'(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)(?:\.(?:[1-9]\d*))?')

def metadata(text):
    names = re.findall(r'^\s*val releaseVersionName\s*=\s*"([^"\n]+)"\s*$', text, re.M)
    codes = re.findall(r'^\s*versionCode\s*=\s*(\d+)\s*$', text, re.M)
    if len(names) != 1 or len(codes) != 1:
        raise ValueError('Expected one literal releaseVersionName and one literal versionCode.')
    code = int(codes[0])
    if not 0 < code <= 2_100_000_000:
        raise ValueError('versionCode must be between 1 and 2100000000.')
    return names[0], code

def parts(name):
    if not NUMERIC.fullmatch(name):
        raise ValueError('Release version must use sync.feature.fix[.hotfix], without prefixes or suffixes; .0 hotfix is omitted.')
    return tuple(int(x) for x in name.split('.')) + (0,) * (4 - len(name.split('.')))

def validate(current, base=None, tag=None):
    name, code = current
    legacy = name == POLICY['legacyVersionName'] and code == POLICY['legacyVersionCode']
    current_parts = None if legacy else parts(name)
    if not legacy and code <= POLICY['legacyVersionCode']:
        raise ValueError('Numeric releases must also advance beyond the legacy Android versionCode.')
    if current_parts is not None and current_parts < parts(POLICY['minimumNumericVersion']):
        raise ValueError('The numeric version must be at least 3.0.0 so legacy clients detect the upgrade.')
    if tag is not None and tag != name:
        raise ValueError('Release tag must exactly match releaseVersionName.')
    if base is None or current == base:
        return
    old_name, old_code = base
    if legacy:
        raise ValueError('The frozen legacy version cannot be reused for a new release.')
    if name == old_name or code <= old_code:
        raise ValueError('Changing release metadata requires a newer name and a strictly increasing versionCode.')
    if old_name == POLICY['legacyVersionName']:
        return
    old = parts(old_name)
    if current_parts <= old:
        raise ValueError('Release version must strictly increase.')
    first = next(i for i in range(4) if current_parts[i] != old[i])
    if current_parts[first] != old[first] + 1 or any(current_parts[first + 1:]):
        raise ValueError('Increment one component once and reset every lower component to zero.')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base')
    parser.add_argument('--tag')
    args = parser.parse_args()
    current = metadata((ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8'))
    base = None
    if args.base:
        if not re.fullmatch(r'[0-9a-fA-F]{40}', args.base):
            raise ValueError('Base must be a full commit SHA.')
        base = metadata(subprocess.check_output(['git', 'show', f'{args.base}:app/build.gradle.kts'], cwd=ROOT, text=True, encoding='utf-8'))
    validate(current, base, args.tag)
    print(f'Version check passed: {current[0]} / {current[1]}. Legacy metadata is allowed only unchanged.')

if __name__ == '__main__':
    main()
