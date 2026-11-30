"""Compile scientific rendering, run focused JVM tests and real offline browser checks."""
from pathlib import Path
import argparse
import os
import subprocess
import sys

ROOT=Path(__file__).resolve().parents[1]
TESTS=['ScientificRenderSpecTest','ScientificRendererTest','OfflineSkySpecTest','RenderingToolsTest','SessionCapabilitiesToolTest',
       'WebViewAssetPolicyTest','WebViewPageTest','HtmlPreviewDependenciesTest','HtmlLoadingRegressionTest',
       'LinguisticRendererTest','RendererSourceHighlightTest','DiagramSourceTest','InteractiveCodeBlockTest']

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--skip-gradle',action='store_true')
    parser.add_argument('--skip-browser',action='store_true')
    args=parser.parse_args()
    env=os.environ.copy();env['ANDROID_USER_HOME']=str(ROOT/'build/scientific-android-home')
    if not args.skip_gradle:
        command=[sys.executable,str(ROOT/'scripts/build_qa.py'),'--offline','--max-attempts','1','--init-script',str(ROOT/'scripts/scientific-qa.init.gradle'),
                 '--',':app:testReleaseUnitTest','--no-problems-report','-Pkotlin.compiler.execution.strategy=in-process',
                 '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=1280m -XX:ReservedCodeCacheSize=192m -Dfile.encoding=UTF-8']
        for test in TESTS:command.extend(['--tests','*'+test])
        result=subprocess.call(command,cwd=ROOT,env=env)
        if result:return result
    if not args.skip_browser:
        for script in ['verify-scientific-renderers.cjs','verify-offline-sky.cjs']:
            result=subprocess.call(['node',str(ROOT/'scripts'/script)],cwd=ROOT,env=env)
            if result:return result
    return 0

if __name__=='__main__':raise SystemExit(main())
