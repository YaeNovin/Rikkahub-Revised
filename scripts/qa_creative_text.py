"""Wireless-only QA for the isolated native creative-text test package."""
import argparse
import io
import json
from pathlib import Path
import re
import subprocess
import tarfile
from local_build_resources import resolve_adb

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.creativetextqa'

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--server-port', type=int, default=5037)
    parser.add_argument('--adb', default='adb')
    parser.add_argument('--install', action='store_true')
    parser.add_argument('--apk', type=Path)
    parser.add_argument('--test-apk', type=Path)
    parser.add_argument('--output', type=Path, default=ROOT / 'build/creative-text-device')
    args = parser.parse_args()
    if not re.fullmatch(r'(?:\d{1,3}\.){3}\d{1,3}:\d{2,5}', args.serial):
        parser.error('Use an explicit wireless IP:port, never a USB serial')
    command = [resolve_adb(args.adb, ROOT), '-P', str(args.server_port), '-s', args.serial]
    def adb(*parts, timeout=60):
        result = subprocess.run([*command, *map(str, parts)], capture_output=True, timeout=timeout)
        if result.returncode:
            raise RuntimeError((result.stderr + result.stdout).decode('utf-8', 'replace')[:2000])
        return result.stdout
    if args.install:
        for apk in [args.apk, args.test_apk]:
            if not apk or not apk.is_file(): parser.error('Both --apk and --test-apk are required')
            print('Installing ' + apk.name, flush=True)
            result = adb('install', '-r', '-t', '--no-streaming', apk, timeout=1200).decode('utf-8', 'replace')
            if 'Success' not in result: raise RuntimeError(result)
            print(result.strip(), flush=True)
        return 0
    output = args.output.resolve()
    if not output.is_relative_to((ROOT / 'build').resolve()): parser.error('Evidence must stay under ignored build/')
    output.mkdir(parents=True, exist_ok=True)
    before = adb('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
    policy = adb('shell', 'dumpsys', 'window', 'policy').decode('utf-8', 'replace')
    if re.search(r'\bmIsShowing=true|^\s+showing=true', policy, re.M):
        raise RuntimeError('Device is locked; unlock manually before testing')
    report = {'transport': 'wireless', 'passed': False, 'screenTimeoutBefore': before}
    try:
        adb('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
        adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP')
        print('Running native engine, candidate touch and persistence checks', flush=True)
        result = adb('shell', 'am', 'instrument', '-w', '-r', '-e', 'class',
                     'me.rerere.rikkahub.CreativeTextDeviceTest',
                     PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner', timeout=360)
        text = result.decode('utf-8', 'replace')
        (output / 'instrumentation.txt').write_text(text, encoding='utf-8')
        print(text, flush=True)
        report['passed'] = 'OK (3 tests)' in text and 'FAILURES!!!' not in text and 'INSTRUMENTATION_FAILED' not in text
        try:
            archive_bytes = adb('exec-out', 'run-as', PACKAGE, 'tar', '-cf', '-', 'files/creative-text')
            with tarfile.open(fileobj=io.BytesIO(archive_bytes), mode='r:') as archive:
                for member in archive.getmembers():
                    destination = (output / member.name).resolve()
                    if not destination.is_relative_to(output) or not member.isfile(): continue
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    destination.write_bytes(archive.extractfile(member).read())
        except Exception as error:
            report['evidenceError'] = str(error)[:300]
        (output / 'meminfo.txt').write_bytes(adb('shell', 'dumpsys', 'meminfo', PACKAGE))
    finally:
        if before == 'null': adb('shell', 'settings', 'delete', 'system', 'screen_off_timeout')
        else: adb('shell', 'settings', 'put', 'system', 'screen_off_timeout', before)
        after = adb('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
        report['screenTimeoutAfter'] = after
        report['settingsRestored'] = before == after
        (output / 'result.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(report), flush=True)
    return 0 if report['passed'] and report['settingsRestored'] else 1

if __name__ == '__main__':
    raise SystemExit(main())
