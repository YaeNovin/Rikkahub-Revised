"""Check apksigner certificate output across Android SDK versions."""
from pathlib import Path
import re
import sys


def check(output, expected):
    if not re.fullmatch(r'[0-9a-fA-F]{64}', expected):
        raise ValueError('Expected one SHA-256 certificate fingerprint.')
    # Older tools print "Signer #1"; SDK 37 prints "V2 Signer:".
    # Require every reported APK signer to use the official certificate.
    fingerprints = set(re.findall(
        r'^(?:V\d+(?:\.\d+)? )?Signer(?: #\d+)?:? certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$',
        output, re.M))
    fingerprints = {value.lower() for value in fingerprints}
    if fingerprints != {expected.lower()}:
        raise ValueError(f'Release certificate mismatch: {sorted(fingerprints) or "missing certificate digest"}')
    print(f'Release certificate verified: {expected.lower()}')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit('Usage: check-apk-certificate.py APKSIGNER_OUTPUT EXPECTED_SHA256')
    check(Path(sys.argv[1]).read_text(encoding='utf-8'), sys.argv[2])
