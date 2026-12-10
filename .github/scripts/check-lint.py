"""Reject new Lint errors by exact diagnostic fingerprints, not aggregate counts."""
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
SNAPSHOT = ROOT / '.github/lint-known-errors.json'

def normalize(path):
    value = re.sub(r'/+', '/', path.replace('\\', '/'))
    # Release evidence was built in an isolated source/ checkout on Windows.
    if '/source/' in value:
        value = value.rsplit('/source/', 1)[1]
    root = str(ROOT).replace('\\', '/') + '/'
    if value.startswith(root):
        value = value[len(root):]
    if value.startswith('/') or (len(value) > 1 and value[1] == ':') or '..' in value.split('/'):
        raise ValueError(f'Unrecognized Lint location: {value}')
    return value.removeprefix('./')

def diagnostics(report):
    root = ET.parse(report).getroot()
    if root.tag != 'issues':
        raise ValueError('Expected an Android Lint issues report.')
    found = []
    for issue in root.findall('issue'):
        if issue.get('severity') not in {'Error', 'Fatal'}:
            continue
        locations = [normalize(x.get('file', '')) for x in issue.findall('location')]
        signature = [issue.get('id'), issue.get('severity'), issue.get('message'), locations,
                     issue.get('errorLine1', '').strip()]
        digest = hashlib.sha256(json.dumps(signature, ensure_ascii=False, separators=(',', ':')).encode()).hexdigest()
        found.append((digest, issue.get('id'), locations))
    return found

def check(report, snapshot):
    known = Counter(snapshot['fingerprints'])
    entries = diagnostics(report)
    current = Counter(x[0] for x in entries)
    added = current - known
    if added:
        details = [(kind, paths) for digest, kind, paths in entries if digest in added]
        raise ValueError(f'{sum(added.values())} new Lint errors: {details[:25]}')
    print(f'Lint: {len(entries)} existing errors; 0 new errors. Full XML is retained as an artifact.')

if __name__ == '__main__':
    if len(sys.argv) not in (2, 3):
        raise SystemExit('Usage: check-lint.py REPORT.xml [TRUSTED_SNAPSHOT.json]')
    snapshot_path = Path(sys.argv[2]) if len(sys.argv) == 3 else SNAPSHOT
    check(Path(sys.argv[1]), json.loads(snapshot_path.read_text(encoding='utf-8')))
