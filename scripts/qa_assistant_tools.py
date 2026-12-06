"""Install and check the isolated assistant-tool Debug package on an explicit ADB target."""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tarfile

from local_build_resources import load_resources, resolve_adb

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.assistanttoolsqa'
TEST_PACKAGE = PACKAGE + '.test'
TEST_CLASSES = ('me.rerere.rikkahub.AssistantToolsDeviceTest,'
                'me.rerere.rikkahub.CreativeTextDeviceTest')
EVIDENCE_DIRS = ('files/assistant-tools', 'files/creative-text')
EXPECTED_TESTS = 5
TEST_DESCRIPTION = 'Running settings, native engines, descriptions, history and candidate touch checks'


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--adb', default='adb')
    parser.add_argument('--server-port', type=int, default=5037)
    parser.add_argument('--install', action='store_true', help='Validate and install both APKs; do not run tests')
    parser.add_argument('--apk', type=Path)
    parser.add_argument('--test-apk', type=Path)
    parser.add_argument('--output', type=Path, default=ROOT / 'build/assistant-tools-device')
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_.:\-]+', args.serial):
        parser.error('An explicit USB serial or wireless IP:port is required')
    output = args.output.resolve()
    if not output.is_relative_to((ROOT / 'build').resolve()):
        parser.error('Evidence must stay under ignored build/')
    output.mkdir(parents=True, exist_ok=True)
    command = [resolve_adb(args.adb, ROOT), '-P', str(args.server_port), '-s', args.serial]

    def adb(*parts: object, timeout: int = 60) -> bytes:
        result = subprocess.run([*command, *map(str, parts)], capture_output=True, timeout=timeout)
        if result.returncode:
            raise RuntimeError((result.stderr + result.stdout).decode('utf-8', 'replace')[:2000])
        return result.stdout

    if adb('get-state').decode().strip() != 'device':
        raise RuntimeError('ADB device is not ready or authorized')

    if args.install:
        if not all(path and path.is_file() for path in (args.apk, args.test_apk)):
            parser.error('Both --apk and --test-apk must be existing files')
        resources = load_resources(ROOT)
        if resources is None:
            raise RuntimeError('Configure build resources for SDK package and certificate validation')
        sdk = Path(resources['androidSdk'])
        build_tools = sorted((sdk / 'build-tools').iterdir(),
                             key=lambda path: tuple(int(n) for n in re.findall(r'\d+', path.name)))
        signers = [path / 'apksigner.bat' for path in build_tools if (path / 'apksigner.bat').is_file()]
        if not signers:
            raise RuntimeError('SDK apksigner.bat is missing')
        env = os.environ.copy()
        env['JAVA_HOME'] = resources['javaHome']
        env['PATH'] = str(Path(resources['javaHome']) / 'bin') + os.pathsep + env['PATH']

        def certificate(path: Path) -> str:
            result = subprocess.run([str(signers[-1]), 'verify', '--print-certs', str(path)],
                                    capture_output=True, text=True, encoding='utf-8', errors='replace', env=env, check=True)
            certs = set(re.findall(r'(?:Signer #\d+|V\d+(?:\.\d+)? Signer):? certificate SHA-256 digest: ([0-9a-fA-F]+)', result.stdout))
            if len(certs) != 1:
                raise RuntimeError('Expected one APK signing certificate')
            return next(iter(certs)).lower()

        packages = []
        for path, expected in ((args.apk, PACKAGE), (args.test_apk, TEST_PACKAGE)):
            path = path.resolve()
            badging = subprocess.check_output([resources['aapt2'], 'dump', 'badging', str(path)],
                                             text=True, encoding='utf-8', errors='replace')
            info = re.search(r"package: name='([^']+)' versionCode='([^']*)' versionName='([^']*)'", badging)
            if not info or info[1] != expected:
                raise RuntimeError('Refusing an APK outside the isolated assistant-tools package')
            cert = certificate(path)
            present = 'package:' + expected in adb('shell', 'pm', 'list', 'packages', expected).decode().splitlines()
            if present:
                installed = adb('shell', 'pm', 'path', expected).decode().strip().splitlines()
                remote = installed[0].removeprefix('package:')
                if not remote.startswith('/data/app/') or not remote.endswith('.apk'):
                    raise RuntimeError('Unexpected installed APK location')
                previous = output / (expected + '-before.apk')
                adb('pull', remote, previous)
                if certificate(previous) != cert:
                    raise RuntimeError('Installed isolated package has a different signer; it will not be removed')
                details = adb('shell', 'dumpsys', 'package', expected).decode('utf-8', 'replace')
                code = re.search(r'\bversionCode=(\d+)', details)
                if code and info[2] and int(code[1]) > int(info[2]):
                    raise RuntimeError('Refusing to downgrade the isolated package')
            packages.append({'path': str(path), 'package': expected, 'versionCode': info[2],
                             'versionName': info[3], 'certificateSha256': cert,
                             'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})
        if packages[0]['certificateSha256'] != packages[1]['certificateSha256']:
            raise RuntimeError('App and instrumentation signatures differ')
        (output / 'apk-validation.json').write_text(json.dumps(packages, indent=2) + '\n', encoding='utf-8')
        for package in packages:
            print('Installing ' + package['package'], flush=True)
            message = adb('install', '-r', '-t', '--no-streaming', package['path'], timeout=1200).decode('utf-8', 'replace')
            print(message.strip(), flush=True)
            if 'Success' not in message:
                raise RuntimeError(message)
        return 0

    policy = adb('shell', 'dumpsys', 'window', 'policy').decode('utf-8', 'replace')
    if re.search(r'\bmIsShowing=true|^\s+showing=true', policy, re.M):
        raise RuntimeError('Device is locked; unlock manually before testing')
    before = adb('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
    started = adb('shell', 'date', '+%m-%d_%H:%M:%S.000').decode().strip().replace('_', ' ')
    report = {'transport': 'wireless' if ':' in args.serial else 'usb', 'package': PACKAGE,
              'passed': False, 'screenTimeoutBefore': before}
    try:
        adb('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
        adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP')
        print(TEST_DESCRIPTION, flush=True)
        result = adb('shell', 'am', 'instrument', '-w', '-r', '-e', 'class', TEST_CLASSES,
                     TEST_PACKAGE + '/androidx.test.runner.AndroidJUnitRunner', timeout=600)
        text = result.decode('utf-8', 'replace')
        (output / 'instrumentation.txt').write_text(text, encoding='utf-8')
        print(text, flush=True)
        report['passed'] = (f'OK ({EXPECTED_TESTS} tests)' in text and 'FAILURES!!!' not in text
                            and 'INSTRUMENTATION_FAILED' not in text)
        archive_bytes = adb('exec-out', 'run-as', PACKAGE, 'tar', '-cf', '-', *EVIDENCE_DIRS)
        with tarfile.open(fileobj=io.BytesIO(archive_bytes), mode='r:') as archive:
            for member in archive.getmembers():
                destination = (output / member.name).resolve()
                allowed = any(destination.is_relative_to(output / prefix) for prefix in EVIDENCE_DIRS)
                if not allowed or not member.isfile() or member.size > 32 * 1024 * 1024:
                    continue
                destination.parent.mkdir(parents=True, exist_ok=True)
                destination.write_bytes(archive.extractfile(member).read())
        memory = adb('shell', 'dumpsys', 'meminfo', PACKAGE)
        (output / 'meminfo.txt').write_bytes(memory)
        report['memorySnapshotAvailable'] = b'No process found' not in memory
        crash = adb('logcat', '-b', 'crash', '-d', '-T', started).decode('utf-8', 'replace')
        # Keep only this test package's crash sections, never clear or collect all device logs.
        sections = re.split(r'(?=\d\d-\d\d[^\n]*FATAL EXCEPTION:)', crash)
        relevant = '\n'.join(section for section in sections if PACKAGE in section)
        (output / 'crash.txt').write_text(relevant, encoding='utf-8')
        report['crashDetected'] = bool(relevant.strip())
    except Exception as error:
        report['error'] = str(error)[:1000]
        raise
    finally:
        if before == 'null':
            adb('shell', 'settings', 'delete', 'system', 'screen_off_timeout')
        else:
            adb('shell', 'settings', 'put', 'system', 'screen_off_timeout', before)
        after = adb('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
        report['screenTimeoutAfter'] = after
        report['settingsRestored'] = before == after
        (output / 'result.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(report), flush=True)
    return 0 if report['passed'] and report['settingsRestored'] and not report.get('crashDetected') else 1


if __name__ == '__main__':
    raise SystemExit(main())
