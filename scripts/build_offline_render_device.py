"""Build the isolated Debug APK for synthetic sky/Tracery device verification."""
from pathlib import Path
import os
import subprocess
import sys

ROOT=Path(__file__).resolve().parents[1]
if __name__=='__main__':
    env=os.environ.copy();env['ANDROID_USER_HOME']=str(ROOT/'build/offline-render-android-home')
    raise SystemExit(subprocess.call([sys.executable,str(ROOT/'scripts/build_qa.py'),'--offline','--max-attempts','1',
        '--init-script',str(ROOT/'scripts/offline-render-device.init.gradle'),'--',':app:assembleDebug',
        '-Pkotlin.compiler.execution.strategy=in-process',
        '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=1280m -XX:ReservedCodeCacheSize=192m -Dfile.encoding=UTF-8'],cwd=ROOT,env=env))
