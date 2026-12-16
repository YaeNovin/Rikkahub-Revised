"""Wireless/device regression of production settings widgets, background painters and balance headers."""
from pathlib import Path
import argparse
import io
import json
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from PIL import Image
from local_build_resources import resolve_adb

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'me.rerere.rikkahub.revised.debug'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--output', type=Path, default=ROOT / 'build/settings-interactions-device')
    parser.add_argument('--only', choices=['all', 'controls', 'background', 'balance'], default='all')
    args = parser.parse_args()
    out = args.output.resolve()
    if not out.is_relative_to((ROOT / 'build').resolve()):
        parser.error('Store synthetic test evidence under build/')
    out.mkdir(parents=True, exist_ok=True)
    adb = resolve_adb(None, ROOT)
    results = []

    def device(*cmd, timeout=60):
        return subprocess.check_output([adb, '-s', args.serial, *cmd], timeout=timeout)

    def record(value):
        results.append(value)
        (out / 'results.json').write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(value, ensure_ascii=False), flush=True)

    def launch(activity='SettingsInteractionRegressionActivity', **extras):
        device('shell', 'am', 'force-stop', PACKAGE)
        command = ['shell', 'am', 'start', '-W', '-n', PACKAGE + '/me.rerere.rikkahub.' + activity]
        for key, value in extras.items():
            command += ['--ez' if isinstance(value, bool) else '--es', key, str(value).lower() if isinstance(value, bool) else value]
        response = device(*command).decode()
        assert 'Status: ok' in response, response
        time.sleep(1)

    def tree(name):
        device('shell', 'uiautomator', 'dump', '/data/local/tmp/settings-interactions.xml')
        data = device('shell', 'cat', '/data/local/tmp/settings-interactions.xml')
        (out / (name + '.xml')).write_bytes(data)
        return ET.fromstring(data)

    def bounds(node):
        return list(map(int, re.findall(r'\d+', node.get('bounds', ''))))

    def find(root, text=None, desc=None):
        return next(node for node in root.iter('node')
                    if (text is None or node.get('text') == text) and (desc is None or node.get('content-desc') == desc))

    def tap(node, count=1):
        left, top, right, bottom = bounds(node)
        command = 'input tap %d %d' % ((left + right) // 2, (top + bottom) // 2)
        device('shell', '; '.join([command] * count))

    def state():
        payload = device('shell', 'run-as', PACKAGE, 'cat', 'files/interaction-fixture-result.json')
        try:
            return json.loads(payload)
        except json.JSONDecodeError:
            # SideEffect rewrites this small fixture file while rapid UI events are settling.
            # A device read can land between truncate and write; retry on the next poll.
            return None

    def settled():
        limit = time.monotonic() + 45
        while time.monotonic() < limit:
            value = state()
            if value is not None and value['settled']:
                return value
            time.sleep(.2)
        raise AssertionError('Preference queue did not settle')

    def screenshot(name):
        raw = device('exec-out', 'screencap', '-p')
        raw = raw[raw.index(b'\x89PNG\r\n\x1a\n'):]
        (out / (name + '.png')).write_bytes(raw)
        return Image.open(io.BytesIO(raw)).convert('RGB')

    old_timeout = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip()
    try:
        device('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000')
        for dark in ([False, True] if args.only in ['all', 'controls'] else []):
            name = 'controls-' + str(dark)
            launch(scenario='controls', dark=dark, reset=True)
            root = tree(name)
            tap(find(root, desc='compact-switch'), 11)
            first = settled()
            assert first['events'] == 11 and first['saved']['showUserAvatar'] is True, first
            tap(find(root, desc='material-switch'), 12)
            second = settled()
            assert second['events'] == 23 and second['saved']['showModelIcon'] is False, second
            chip_coords = [find(root, text='纯色'), find(root, text='渐变色')]
            commands = []
            for index in range(11):
                l, t, r, b = bounds(chip_coords[index % 2])
                commands.append(f'input tap {(l+r)//2} {(t+b)//2}')
            device('shell', '; '.join(commands))
            third = settled()
            assert third['events'] == 34 and third['saved']['quoteHighlightStyle'] == 'SOLID', third
            l, t, r, b = bounds(find(root, desc='font-slider'))
            y = (t + b) // 2
            device('shell', 'input', 'swipe', str(l + (r-l)*3//4), str(y), str(l + (r-l)//4), str(y), '150')
            device('shell', 'input', 'swipe', str(l + (r-l)//4), str(y), str(l + (r-l)*4//5), str(y), '150')
            fourth = settled()
            assert fourth['saved']['fontSizeRatio'] > 1.5, fourth
            before = fourth['events']
            tap(find(root, text='Run queued burst'))
            final = settled()
            assert final['events'] == before + 121, final
            assert final['saved']['showUserAvatar'] is False and final['saved']['showModelIcon'] is False, final
            assert final['saved']['fontSizeRatio'] == 1.75 and final['saved']['quoteHighlightStyle'] == 'SOLID', final
            screenshot(name)
            launch(scenario='controls', dark=dark, reset=False)
            restored = settled()
            assert restored['saved'] == final['saved'] and restored['live'] == final['saved'], restored
            record(dict(case=name, events=final['events'], persisted_after_process_restart=True, passed=True))

        light_samples = {}
        sources = [(218, 162, 124), (48, 127, 170), (37, 59, 117), (246, 193, 135)]
        for dark in ([False, True] if args.only in ['all', 'background'] else []):
            for scene in ['assistant', 'global']:
                name = f'background-{scene}-{dark}'
                launch(scenario=scene, dark=dark)
                root = tree(name)
                time.sleep(1)
                img = screenshot(name)
                l, t, r, b = bounds(find(root, desc='background-sample'))
                positions = [(l + (r-l)*x//4, t + (b-t)*y//4) for y in [1, 3] for x in [1, 3]]
                sampled = [img.getpixel(pos) for pos in positions]
                if not dark:
                    deviations = [max(abs(a-b) for a, b in zip(rgb, raw)) for rgb, raw in zip(sampled, sources)]
                    assert max(deviations) <= 30, (name, sampled, deviations)
                    light_samples[scene] = sampled
                meta = json.loads(device('shell', 'run-as', PACKAGE, 'cat', 'files/interaction-background-result.json'))
                assert meta['samples'] > 1, meta
                record(dict(case=name, sampled_rgb=sampled, foreground=meta['foreground'], passed=True))
        if light_samples:
            assert light_samples['assistant'] == light_samples['global'], light_samples

        for image in ([False, True] if args.only in ['all', 'balance'] else []):
            for dark in [False, True]:
                name = f'balance-{image}-{dark}'
                launch('BalanceDisplayRegressionActivity', image=image, dark=dark)
                root = tree(name)
                rows = [node for node in root.iter('node') if re.fullmatch(r'(balance|override)-row-\d', node.get('content-desc', ''))]
                assert len(rows) == 5, (name, len(rows))
                for row in rows:
                    balance = find(row, text='75 USD')
                    bl, bt, br, bb = bounds(balance)
                    rl, rt, rr, rb = bounds(row)
                    assert rr - br < 40 and bl > rl + (rr-rl)//2, (name, bounds(row), bounds(balance))
                screenshot(name)
                record(dict(case=name, protocols=3, experimental_overrides=2, trailing_balances=True, passed=True))
        device('shell', 'am', 'force-stop', PACKAGE)
    finally:
        device('shell', 'settings', 'put', 'system', 'screen_off_timeout', old_timeout)
        restored = device('shell', 'settings', 'get', 'system', 'screen_off_timeout').decode().strip() == old_timeout
        (out / 'settings-restored.json').write_text(json.dumps({'screen_timeout_restored': restored}))


if __name__ == '__main__':
    main()
