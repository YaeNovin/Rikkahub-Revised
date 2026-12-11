"""Install a matching independent Debug APK and run synthetic, offline Android audio checks."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import subprocess
import time

from local_build_resources import load_resources

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.debug'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['sign', 'install', 'test'])
    parser.add_argument('--serial', required=True)
    args = parser.parse_args()
    resources = load_resources(ROOT)
    if not resources:
        raise SystemExit('Configure local build resources first')
    output = ROOT / 'build' / 'gemini-sub2api-audio-20261211'
    output.mkdir(parents=True, exist_ok=True)
    adb = Path(resources['androidSdk']) / 'platform-tools' / 'adb.exe'
    environment = {**os.environ, 'JAVA_HOME': resources['javaHome']}
    environment['PATH'] = str(Path(resources['javaHome']) / 'bin') + os.pathsep + environment['PATH']

    def device(*command, timeout=60):
        return subprocess.check_output([str(adb), '-s', args.serial, *command], timeout=timeout)

    apk = output / 'fixture.apk'
    if args.action == 'sign':
        signer = Path(resources['androidSdk']) / 'build-tools' / '37.0.0' / 'apksigner.bat'
        subprocess.run([str(signer), 'sign', '--ks', str(Path.home() / '.android' / 'debug.keystore'),
                        '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
                        '--out', str(apk), str(ROOT / 'app/build/outputs/apk/debug/app-arm64-v8a-debug.apk')],
                       env=environment, check=True, capture_output=True)
        certificate = subprocess.check_output([str(signer), 'verify', '--print-certs', str(apk)], env=environment).decode()
        if '162baa6d5944b7b3e914d206ade182612610116fb306c553fbff3db7b32ab1f5' not in certificate:
            raise SystemExit('Debug certificate mismatch; do not overwrite the existing test application')
        print('Matched existing independent Debug certificate')
    elif args.action == 'install':
        result = device('install', '-r', '--no-streaming', str(apk), timeout=900).decode()
        (output / 'install.txt').write_text(result, encoding='utf-8')
        if 'Success' not in result:
            raise SystemExit(result)
        print(result)
    else:
        previous = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
        try:
            device('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
            device('shell', 'am', 'force-stop', PACKAGE)
            device('shell', 'run-as', PACKAGE, 'rm', '-f', 'files/sub2-audio-results.json')
            started = device('shell', 'am', 'start', '-W', '-n',
                             PACKAGE + '/me.rerere.rikkahub.Sub2ApiAudioRegressionActivity').decode()
            if 'Status: ok' not in started:
                raise SystemExit(started)
            report = None
            for _ in range(45):
                read = subprocess.run([str(adb), '-s', args.serial, 'shell', 'run-as', PACKAGE,
                                       'cat', 'files/sub2-audio-results.json'], capture_output=True)
                if read.returncode == 0:
                    report = json.loads(read.stdout)
                    break
                time.sleep(1)
            if report is None:
                raise SystemExit('Synthetic device test timed out')
            (output / 'device-results.json').write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding='utf-8')
            image = device('exec-out', 'screencap', '-p')
            begin = image.find(b'\x89PNG\r\n\x1a\n')
            if begin >= 0:
                (output / 'device.png').write_bytes(image[begin:])
            print(json.dumps(report, indent=2, ensure_ascii=False))
            if not report.get('passed'):
                raise SystemExit(1)
        finally:
            if previous == 'null':
                device('shell', 'settings', 'delete', 'system', 'screen_off_timeout')
            else:
                device('shell', 'settings', 'put', 'system', 'screen_off_timeout', previous)
            restored = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip() == previous
            (output / 'settings-restored.json').write_text(json.dumps({'restored': restored}), encoding='utf-8')


if __name__ == '__main__':
    main()
