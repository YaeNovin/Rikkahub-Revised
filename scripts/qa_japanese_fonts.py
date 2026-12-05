"""Run selected Japanese font probes in the existing isolated font QA package."""
import sys
from pathlib import Path
import qa_assistant_tools as harness


def main():
    harness.PACKAGE = 'me.rerere.rikkahub.revised.fontfoundationqa'
    harness.TEST_PACKAGE = harness.PACKAGE + '.test'
    harness.TEST_CLASSES = 'me.rerere.rikkahub.JapaneseFontDeviceTest'
    harness.EVIDENCE_DIRS = ('files/japanese-fonts',)
    harness.EXPECTED_TESTS = 2
    harness.TEST_DESCRIPTION = 'Running selected Japanese font fallback, native mixed prose and offline vertical WebView probes'
    if '--output' not in sys.argv:
        sys.argv += ['--output', str(Path(__file__).resolve().parents[1] / 'build/japanese-font-p1-20261205/device')]
    return harness.main()


if __name__ == '__main__':
    raise SystemExit(main())
