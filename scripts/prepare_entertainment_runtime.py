"""Vendor the previously evaluated, pinned original artifacts; never runs at app runtime."""
from pathlib import Path
import hashlib
import json

ROOT = Path(__file__).resolve().parents[1]

def main():
    entries = [
        ('build/entertainment-eval-20261203/tyme/tyme4kt-jvm-1.5.2.jar', 'third_party/tyme4kt/tyme4kt-jvm-1.5.2.jar', 'ed920ecf112009aec7e46116062115ce80ec6324fafaad257f64a36cbd91063b'),
        ('build/reports/astronomy-engine-evaluation/astronomy.browser.min.js', 'app/src/main/assets/html/renderers/entertainment-v1/astronomy-2.1.19.min.js', 'f41139a87941ea017ab902b954c9389fa27ea72083d7fab4971756d7769d14e6'),
        ('build/reports/astronomy-engine-evaluation/LICENSE', 'app/src/main/assets/html/renderers/entertainment-v1/Astronomy-LICENSE', '31e913dcab32e6e5d0aa1b5f32ab350a6ab91b273f7f38d4de83b54ee644de41'),
    ]
    astro = ROOT / 'build/entertainment-eval-20261203/node_modules/@astrodraw/astrochart'
    for source, target, digest in [('dist/astrochart.js','astrochart-3.0.2.js','6d8759b6592b77de5eee21fd57c65d6508f438840a010e0be407cd658e4564a2'),('LICENSE','AstroChart-LICENSE','1936050f11a59e600e63bbbaa2d1ed6e06cc4bd7a47db56a4c7e0f1724480d7e')]:
        path = astro / source
        entries.append((str(path.relative_to(ROOT)), 'app/src/main/assets/html/renderers/entertainment-v1/'+target, digest))
    manifest = []
    for source, target, expected in entries:
        data = (ROOT/source).read_bytes()
        assert hashlib.sha256(data).hexdigest() == expected, source
        dest = ROOT/target
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
        manifest.append(dict(path=target, sha256=expected, bytes=len(data)))
    license_data=(ROOT/'third_party/tyme4kt/LICENSE').read_bytes()
    (ROOT/'app/src/main/assets/html/renderers/entertainment-v1/Tyme-LICENSE').write_bytes(license_data)
    (ROOT/'third_party/tyme4kt/manifest.json').write_text(json.dumps({'version':'1.5.2', 'source':'https://repo.maven.apache.org/maven2/cn/6tail/tyme4kt-jvm/1.5.2/', 'license':'MIT', 'files':manifest[:1]}, indent=2)+'\n')
    (ROOT/'app/src/main/assets/html/renderers/entertainment-v1/manifest.json').write_text(json.dumps({'astronomy':'https://github.com/cosinekitty/astronomy/tree/v2.1.19', 'astrochart':'https://www.npmjs.com/package/@astrodraw/astrochart/v/3.0.2', 'files':manifest[1:]}, indent=2)+'\n')
    print('Vendored pinned artifacts:', sum(x['bytes'] for x in manifest), 'bytes')

if __name__ == '__main__':
    main()
