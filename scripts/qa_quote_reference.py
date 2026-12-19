"""Install the standalone Debug fixture and test its bundled photo without a gallery."""
from pathlib import Path
import argparse
import json
import subprocess
import time
from local_build_resources import load_resources

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.debug'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--skip-install', action='store_true')
    parser.add_argument('--light', action='store_true')
    args = parser.parse_args()
    adb = str(Path(load_resources(ROOT)['androidSdk']) / 'platform-tools/adb.exe')
    output = ROOT / 'build/quote-production-device'
    if args.light:
        output = output / 'light'
    output.mkdir(parents=True, exist_ok=True)

    def device(*cmd, timeout=60):
        return subprocess.check_output([adb, '-s', args.serial, *cmd], timeout=timeout)

    for name in ('instrumentation.txt', 'quote-reference-production.json', 'quote-reference-gradient.png', 'settings-restored.json'):
        previous = output / name
        if previous.is_file():
            archive = output / 'previous' / str(time.time_ns())
            archive.mkdir(parents=True)
            previous.rename(archive / name)
    expected_version = json.loads((ROOT / 'app/build/outputs/apk/debug/output-metadata.json').read_text())['elements'][0]['versionName']
    before = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
    (output / 'settings-before.json').write_text(json.dumps({'screen_off_timeout': before}))
    try:
        device('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
        if not args.skip_install:
            for apk in ('app/build/outputs/apk/debug/app-arm64-v8a-debug.apk',
                        'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'):
                print(device('install', '-r', '-t', str(ROOT / apk), timeout=120).decode(), flush=True)
        info = device('shell', 'dumpsys', 'package', PACKAGE).decode('utf-8', errors='replace')
        assert 'versionName=' + expected_version in info, 'Installed package does not match the current build: ' + expected_version
        device('shell', 'run-as', PACKAGE, 'rm', '-f', 'files/qa/quote-reference-production.json', 'files/qa/quote-reference-gradient.png')
        result = device('shell', 'am', 'instrument', '-w', '-r', '-e', 'class',
                        'me.rerere.rikkahub.QuoteReferenceBackgroundDeviceTest',
                        '-e', 'light', str(args.light).lower(),
                        PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner', timeout=120).decode('utf-8', errors='replace')
        (output / 'instrumentation.txt').write_text(result, encoding='utf-8')
        print(result, flush=True)
        if 'OK (1 test)' not in result:
            # Preserve diagnostics when the activity ran, but never consume a
            # previous successful screenshot/report as this run's evidence.
            probe = subprocess.run([adb, '-s', args.serial, 'exec-out', 'run-as', PACKAGE,
                                    'cat', 'files/qa/quote-reference-production.json'], capture_output=True)
            if probe.returncode == 0:
                (output / 'failed-production.json').write_bytes(probe.stdout)
            raise AssertionError('Device regression failed; inspect ' + str(output / 'instrumentation.txt'))
        for name in ('quote-reference-production.json', 'quote-reference-gradient.png'):
            data = device('exec-out', 'run-as', PACKAGE, 'cat', 'files/qa/' + name)
            (output / name).write_bytes(data)
        report = json.loads((output / 'quote-reference-production.json').read_bytes())
        assert report['versionName'] == expected_version, report
        print(json.dumps(report, ensure_ascii=False), flush=True)
        assert all(s['active'] >= 2 and s['layoutMismatch'] == 0 for s in report['snapshots']), report
    finally:
        restored = False
        try:
            if before == 'null':
                device('shell', 'settings', 'delete', 'system', 'screen_off_timeout')
            else:
                device('shell', 'settings', 'put', 'system', 'screen_off_timeout', before)
            restored = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip() == before
        finally:
            (output / 'settings-restored.json').write_text(json.dumps({'restored': restored, 'original': before}))


if __name__ == '__main__':
    main()
