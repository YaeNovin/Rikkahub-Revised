"""Compile production renderers, run focused regressions, then test all web preview routes."""
import argparse
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
TESTS = [
    'RendererInteractionTest', 'WebViewPageTest', 'WebViewGestureTest', 'WebViewAssetPolicyTest',
    'HtmlPreviewDependenciesTest', 'HtmlLoadingRegressionTest', 'InteractiveCodeBlockTest',
    'AdditionalRendererTest', 'MusicScoreRenderingTest', 'ScientificRendererTest', 'TraceryRendererTest',
    'LinguisticRendererTest', 'GeometryPreviewTest', 'PatternPreviewTest', 'MermaidTest', 'TerminalPreviewTest',
    'MarkdownTableTest', 'MarkdownCitationTest', 'ReferenceBubbleTest', 'LinkActionsTest',
    'ZoomableAsyncImageTest', 'AcademicProseTest', 'LatexNormalizationTest', 'MarkdownIntegrationTest',
]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--skip-gradle', action='store_true')
    parser.add_argument('--skip-browser', action='store_true')
    args = parser.parse_args()
    env = os.environ.copy()
    env['ANDROID_USER_HOME'] = str(ROOT / 'build/renderer-interactions-android-home')
    if not args.skip_gradle:
        command = [sys.executable, str(ROOT / 'scripts/build_qa.py'), '--offline', '--max-attempts', '1',
            '--init-script', str(ROOT / 'scripts/scientific-qa.init.gradle'), '--', ':app:testReleaseUnitTest',
            '--no-problems-report', '-Pkotlin.compiler.execution.strategy=in-process',
            '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=1280m -XX:ReservedCodeCacheSize=192m -Dfile.encoding=UTF-8']
        for test in TESTS:
            command.extend(['--tests', '*' + test])
        status = subprocess.call(command, cwd=ROOT, env=env)
        if status:
            return status
    if not args.skip_browser:
        for script in ['verify-renderer-interactions.cjs', 'verify-fullscreen-pan.cjs', 'verify-music-renderers.cjs', 'verify-canvas-snapshot.cjs']:
            status = subprocess.call(['node', str(ROOT / 'scripts' / script)], cwd=ROOT, env=env)
            if status:
                return status
    return 0

if __name__ == '__main__':
    raise SystemExit(main())
