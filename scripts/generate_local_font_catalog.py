"""Generate and verify the shared local-font metadata/CSS. Never downloads fonts."""
import argparse
import hashlib
import json
from pathlib import Path
import re
from font_cmap import read_cmap, ranges

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / 'app/src/main/assets/html/renderers/local-fonts-manifest.json'
KOTLIN = ROOT / 'app/src/main/java/me/rerere/rikkahub/data/render/LocalFontCatalog.kt'
CSS = ROOT / 'app/src/main/assets/html/renderers/local-fonts-v1.css'
POLICY = ROOT / 'app/src/main/assets/html/renderers/local-font-catalog-v1.js'
COVERAGE = ROOT / 'app/src/main/java/me/rerere/rikkahub/data/render/LocalFontCoverageData.kt'

def literal(value):
    return json.dumps(value, ensure_ascii=False).replace('$', '\\$')

def render():
    manifest = json.loads(MANIFEST.read_text(encoding='utf-8'))
    assert manifest['schemaVersion'] == 1
    entries = manifest['fonts']
    assert len({f['id'] for f in entries}) == len(entries)
    stamp = hashlib.sha256(MANIFEST.read_bytes()).hexdigest()
    rows = []; coverage_rows = []; web_coverage = {}
    css = ['/* Generated from local-fonts-manifest.json; run generate_local_font_catalog.py. */', '/* Catalog SHA-256: '+stamp+' */']
    for font in entries:
        assert re.fullmatch(r'[a-z][a-z0-9-]{0,63}', font['id'])
        assert re.fullmatch(r'[A-Z_]+', font['enum'])
        assert font['delivery'] in ('bundled', 'planned')
        assert re.fullmatch(r'html/renderers/fonts/[A-Za-z0-9_.-]+\.ttf', font['asset'])
        assert re.fullmatch(r'[a-f0-9]{64}', font['sha256'])
        assert 100 <= font['weightMin'] <= font['weightMax'] <= 900
        assert font['languageScope'] in ('unrestricted', 'zh', 'ja')
        assert font['shapingLocale'] in ('', 'zh-Hans', 'zh-Hant', 'ja')
        assert font['openTypeLanguage'] in ('', 'ZHS', 'ZHT', 'JAN')
        if font['delivery'] == 'bundled':
            file = ROOT / 'app/src/main/assets' / font['asset']
            assert file.stat().st_size == font['bytes'] and hashlib.sha256(file.read_bytes()).hexdigest() == font['sha256'], file
            if 'licenseAsset' in font:
                assert re.fullmatch(r'html/renderers/fonts/[A-Za-z0-9_.-]+\.txt', font['licenseAsset'])
                license_file = ROOT / 'app/src/main/assets' / font['licenseAsset']
                assert hashlib.sha256(license_file.read_bytes()).hexdigest() == font['licenseSha256']
                assert 'SIL OPEN FONT LICENSE' in license_file.read_text(encoding='utf-8').upper()
            if not font['cssDeclaredElsewhere']:
                css.append('@font-face{font-family:' + font['cssFamily'] + ";src:url('fonts/" + Path(font['asset']).name + "');font-weight:" + str(font['weightMin']) + ' ' + str(font['weightMax']) + ';font-display:block}')
            declarations = 'font-family:' + font['cssFamily'] + ',system-ui,RikkaEmoji,sans-serif'
            if font['languageScope'] != 'unrestricted':
                declarations += ';font-weight:400;font-style:normal;font-synthesis:none;font-feature-settings:"locl" 1;font-language-override:"' + font['openTypeLanguage'] + '"'
                cmap, variations = read_cmap(file.read_bytes())
                intervals = ranges(cmap)
                encoded = ','.join(f'{a:x}' + (f'-{b:x}' if a != b else '') for a, b in intervals)
                assert len(encoded) < 60000, 'Split a changed font coverage constant before JVM limits'
                pieces = [literal(encoded[i:i + 120]) for i in range(0, len(encoded), 120)]
                packed = sorted((base << 21) | selector for base, selector in variations)
                coverage_rows.append('    private val ' + font['enum'] + ' by lazy { LocalFontCoverage(\n        ' +
                                     ' +\n        '.join(pieces) + ',\n        setOf(' + ','.join(str(pair) + 'L' for pair in packed) + ')) }')
                web_coverage[font['id']] = {'ranges': [cp for interval in intervals for cp in interval],
                                          'variations': packed}
            css.append('.rikka-local-font-' + font['id'] + '{' + declarations + '}')
        args = [literal(font[k]) for k in ('id','name','version','description','asset','cssFamily','sha256')]
        args += [str(font['bytes'])+'L',str(font['weightMin']),str(font['weightMax']),str(font['delivery']=='bundled').lower()]
        args += ['listOf('+', '.join(literal(s) for s in font['limitations'])+')', literal(font['languageScope']),
                 literal(font['shapingLocale']), literal(font['openTypeLanguage'])]
        rows.append('    '+font['enum']+'('+', '.join(args)+')')
    css.append('[data-font] ruby,[data-font] rt{font-family:var(--rikka-prose-font,system-ui)}')
    kotlin = '''// Generated from local-fonts-manifest.json; do not edit this metadata by hand.
// Catalog SHA-256: STAMP
package me.rerere.rikkahub.data.render

enum class LocalFontStyle(
    val id: String, val title: String, val version: String, val description: String,
    val asset: String, val cssFamily: String, val sha256: String, val bytes: Long,
    val weightMin: Int, val weightMax: Int, val bundled: Boolean, val limitations: List<String>,
    val languageScope: String,
    val shapingLocale: String, val openTypeLanguage: String,
) {
'''.replace('STAMP',stamp)+',\n'.join(rows)+';\n}\n'
    coverage = '// Generated from the original TTF cmap (glyph zero excluded); do not edit.\n// Catalog SHA-256: ' + stamp + '\npackage me.rerere.rikkahub.data.render\n\ninternal object LocalFontCoverageData {\n' + '\n'.join(coverage_rows) + '\n    fun forFont(font: LocalFontStyle): LocalFontCoverage? = when (font) {\n' + '\n'.join('        LocalFontStyle.' + f['enum'] + ' -> ' + f['enum'] for f in entries if f['id'] in web_coverage) + '\n        else -> null\n    }\n}\n'
    policy = '// Generated from local-fonts-manifest.json and original TTF cmap. Catalog SHA-256: '+stamp+'\n'
    for name, data in [('Languages', {f['id']:f['languageScope'] for f in entries if f['delivery']=='bundled'}),
                       ('Locales', {f['id']:f['shapingLocale'] for f in entries if f['delivery']=='bundled'}),
                       ('Families', {f['id']:f['cssFamily'] for f in entries if f['delivery']=='bundled'}),
                       ('Coverage', web_coverage)]:
        policy += 'window.rikkaLocalFont' + name + '=Object.freeze(' + json.dumps(data,separators=(',',':')) + ');\n'
    return {KOTLIN:kotlin, CSS:'\n'.join(css)+'\n', POLICY:policy, COVERAGE:coverage}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for path, content in render().items():
        if args.check:
            assert path.read_text(encoding='utf-8') == content, f'{path}: regenerate local font catalog'
        else:
            path.write_text(content, encoding='utf-8', newline='\n')
    print(json.dumps({'catalog':'verified' if args.check else 'generated','network_requests':0}))

if __name__ == '__main__':
    main()
