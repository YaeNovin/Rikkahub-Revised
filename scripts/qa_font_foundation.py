"""Reuse the signed isolated-package install/test harness for font foundation QA."""
import json
from pathlib import Path
import sys
import qa_assistant_tools as harness
from android_qa import Adb, frame_summary

ROOT=Path(__file__).resolve().parents[1]
PACKAGE='me.rerere.rikkahub.revised.fontfoundationqa'

def main():
    if '--serial' not in sys.argv:
        raise SystemExit('An explicit --serial is required')
    serial=sys.argv[sys.argv.index('--serial')+1]
    adb=Adb('adb', serial)
    output=ROOT/'build/font-foundation-20261205/device'
    output.mkdir(parents=True, exist_ok=True)
    settings=output/'temporary-screen-settings.json'
    if '--prepare' in sys.argv:
        if not settings.exists():
            settings.write_text(json.dumps({'serial':serial,
                'timeout':adb.run('shell','settings','get','system','screen_off_timeout'),
                'stay_awake':adb.run('shell','settings','get','global','stay_on_while_plugged_in')})+'\n',encoding='utf-8')
        adb.run('shell','settings','put','system','screen_off_timeout','1800000')
        adb.run('shell','settings','put','global','stay_on_while_plugged_in','3')
        print('Temporary screen settings saved; restored after QA or with --restore.')
        return 0
    def restore():
        if settings.exists():
            before=json.loads(settings.read_text(encoding='utf-8'))
            assert before['serial']==serial
            for namespace,key,value in [('system','screen_off_timeout',before['timeout']),('global','stay_on_while_plugged_in',before['stay_awake'])]:
                adb.run('shell','settings','delete' if value=='null' else 'put',namespace,key,*([] if value=='null' else [value]))
            (output/'screen-settings-restored.json').write_text(json.dumps(before)+'\n',encoding='utf-8')
    if '--restore' in sys.argv:
        restore();return 0
    harness.PACKAGE=PACKAGE;harness.TEST_PACKAGE=PACKAGE+'.test'
    harness.TEST_CLASSES='me.rerere.rikkahub.FontFoundationDeviceTest'
    harness.EVIDENCE_DIRS=('files/font-foundation',);harness.EXPECTED_TESTS=3
    harness.TEST_DESCRIPTION='Running local-font metrics, shaping boundaries and selected Chinese Regular checks'
    if '--output' not in sys.argv:sys.argv += ['--output',str(output)]
    installing='--install' in sys.argv
    try:
        if not installing:
            adb.run('shell','am','force-stop',PACKAGE)
            adb.run('shell','dumpsys','gfxinfo',PACKAGE,'reset')
        result=harness.main()
        if not installing:
            frames=adb.run('shell','dumpsys','gfxinfo',PACKAGE,'framestats')
            (output/'gfxinfo.txt').write_text(frames,encoding='utf-8')
            try: summary=frame_summary(frames)
            except ValueError: summary={'valid':False,'reason':'Instrumentation process exited; capture in a foreground fixture instead.'}
            (output/'frame-summary.json').write_text(json.dumps(summary,indent=2)+'\n',encoding='utf-8')
        return result
    finally:
        if not installing:restore()

if __name__=='__main__':raise SystemExit(main())
