"""Verify real-window materials and spatial quote paint in the independent Debug app."""
from __future__ import annotations
import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from PIL import Image
from local_build_resources import load_resources

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.debug'
OUTPUT = ROOT / 'build' / 'backdrop-appearance-20261211'

def main():
    global OUTPUT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['sign', 'install', 'test'])
    parser.add_argument('--serial', required=True)
    parser.add_argument('--scenarios', nargs='*', default=['dialog', 'dialog-effects-off', 'menu', 'sheet', 'drawer', 'nested', 'fullscreen'])
    parser.add_argument('--reference', type=Path)
    parser.add_argument('--output', type=Path, default=OUTPUT)
    args = parser.parse_args()
    OUTPUT = args.output.resolve()
    if not OUTPUT.is_relative_to((ROOT / 'build').resolve()):
        parser.error('Keep private device evidence under build/')
    OUTPUT.mkdir(parents=True, exist_ok=True)
    resources = load_resources(ROOT)
    adb = str(Path(resources['androidSdk']) / 'platform-tools/adb.exe')
    env = {**os.environ, 'JAVA_HOME':resources['javaHome']}
    env['PATH'] = str(Path(resources['javaHome']) / 'bin') + os.pathsep + env['PATH']
    apk = OUTPUT / 'fixture.apk'
    def device(*command, timeout=60):
        return subprocess.check_output([adb, '-s', args.serial, *command], timeout=timeout)
    if args.action == 'sign':
        signer = str(Path(resources['androidSdk']) / 'build-tools/37.0.0/apksigner.bat')
        subprocess.run([signer, 'sign', '--ks', str(Path.home() / '.android/debug.keystore'),
            '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
            '--out', str(apk), str(ROOT / 'app/build/outputs/apk/debug/app-arm64-v8a-debug.apk')],
            env=env, check=True, capture_output=True)
        certificate = subprocess.check_output([signer, 'verify', '--print-certs', str(apk)], env=env).decode()
        assert '162baa6d5944b7b3e914d206ade182612610116fb306c553fbff3db7b32ab1f5' in certificate
        print('Verified matching independent Debug certificate')
        return
    if args.action == 'install':
        result = device('install', '-r', '--no-streaming', str(apk), timeout=900).decode()
        (OUTPUT / 'install.txt').write_text(result)
        assert 'Success' in result, result
        print(result)
        return
    previous = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
    results = []
    def launch(scenario, material='MICA', mode='APP_BACKGROUND', real=False, effects_off=False):
        device('shell', 'am', 'force-stop', PACKAGE)
        result = device('shell', 'am', 'start', '-W', '-n', PACKAGE + '/me.rerere.rikkahub.BackdropAppearanceRegressionActivity',
            '--es', 'scenario', scenario, '--es', 'material', material, '--es', 'mode', mode,
            '--ez', 'real', str(real).lower(), '--ez', 'effectsOff', str(effects_off).lower()).decode()
        assert 'Status: ok' in result, result
        time.sleep(3)
    def capture(name, strict=True):
        try:
            device('shell', 'uiautomator', 'dump', '/data/local/tmp/backdrop-appearance.xml')
            tree = device('shell', 'cat', '/data/local/tmp/backdrop-appearance.xml')
        except subprocess.CalledProcessError:
            # Some device UiAutomation services fail with a Binder descriptor
            # error on embedded WebViews. Reference screenshots also have CDP
            # verification; core material/mode assertions must still be strict.
            if strict: raise
            tree = b'<hierarchy/>'
        (OUTPUT / (name + '.xml')).write_bytes(tree)
        image = device('exec-out', 'screencap', '-p')
        (OUTPUT / (name + '.png')).write_bytes(image[image.index(b'\x89PNG\r\n\x1a\n'):])
        return ET.fromstring(tree)
    try:
        device('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
        for material in ['MICA', 'ACRYLIC']:
            for case in args.scenarios:
                scenario = case.removesuffix('-effects-off')
                launch(scenario, material, effects_off=case.endswith('-effects-off'))
                name = material + '-' + case
                tree = capture(name)
                markers = [n for n in tree.iter('node') if n.get('content-desc') == 'overlay-check']
                assert markers, 'Overlay sample absent: ' + name
                box = tuple(map(int, re.findall(r'\d+', markers[-1].get('bounds'))))
                with Image.open(OUTPUT / (name + '.png')) as img:
                    center = ((box[0]+box[2])//2, (box[1]+box[3])//2)
                    crop = img.convert('RGB').crop((center[0]-8,center[1]-8,center[0]+8,center[1]+8))
                    rgb = Counter(crop.get_flattened_data()).most_common(1)[0][0]
                passed = rgb[1] - rgb[0] > 30 if scenario == 'nested' else rgb[0] - max(rgb[1],rgb[2]) > 35
                results.append(dict(material=material, scenario=case, rgb=rgb, passed=passed))
                (OUTPUT / 'results.json').write_text(json.dumps(results, indent=2))
                print(json.dumps(results[-1]), flush=True)
                assert passed, 'Sampled wallpaper/wrong window or opaque fallback: ' + name
        for mode in ['APP_BACKGROUND', 'THEME', 'AUTO_CLEAR', 'SYSTEM_WALLPAPER', 'BASELINE']:
            launch('quotes-static' if mode == 'BASELINE' else 'quotes', mode='APP_BACKGROUND' if mode == 'BASELINE' else mode)
            name = 'quotes-' + mode
            tree = capture(name)
            ready = any('QUOTE FIELD / READY' in n.get('text', '') for n in tree.iter('node'))
            assert ready == (mode == 'APP_BACKGROUND'), name
            results.append(dict(scenario=name, palette=ready, passed=True))
            (OUTPUT / 'results.json').write_text(json.dumps(results, indent=2))
            if ready or mode == 'BASELINE':
                device('shell', 'dumpsys', 'gfxinfo', PACKAGE, 'reset')
                for _ in range(4):
                    device('shell', 'input', 'swipe', '700', '1800', '700', '600', '220')
                    device('shell', 'input', 'swipe', '700', '600', '700', '1800', '220')
                capture(name + '-after-scroll')
                (OUTPUT / (name + '-gfxinfo.txt')).write_bytes(device('shell', 'dumpsys', 'gfxinfo', PACKAGE))
        if args.reference:
            assert args.reference.is_file()
            device('push', str(args.reference), '/data/local/tmp/quote-reference.jpeg')
            device('shell', 'run-as', PACKAGE, 'cp', '/data/local/tmp/quote-reference.jpeg', 'files/quote-reference.jpeg')
            for scenario in ['quotes', 'web-quotes']:
                launch(scenario, real=True)
                capture(scenario + '-reference', strict=False)
                for _ in range(3): device('shell', 'input', 'swipe', '700', '1700', '700', '600', '300')
                capture(scenario + '-reference-scroll', strict=False)
        (OUTPUT / 'results.json').write_text(json.dumps(results, indent=2))
    finally:
        if previous == 'null': device('shell', 'settings', 'delete', 'system', 'screen_off_timeout')
        else: device('shell', 'settings', 'put', 'system', 'screen_off_timeout', previous)
        restored = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip() == previous
        (OUTPUT / 'settings-restored.json').write_text(json.dumps({'restored':restored}))

if __name__ == '__main__': main()
