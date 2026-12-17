"""Verify actual bundled local fonts in the isolated font QA package."""
import sys
from pathlib import Path
import qa_assistant_tools as harness

if __name__ == '__main__':
    harness.PACKAGE = 'me.rerere.rikkahub.revised.fontfoundationqa'
    harness.TEST_PACKAGE = harness.PACKAGE + '.test'
    harness.TEST_CLASSES = ('me.rerere.rikkahub.BundledFontsDeviceTest,'
                            'me.rerere.rikkahub.PendingFeaturesDeviceTest')
    harness.EVIDENCE_DIRS = ('files/bundled-fonts',)
    harness.EXPECTED_TESTS = 7
    harness.TEST_DESCRIPTION = 'Checking fonts, regional selections, prose fences, search images and model media gates'
    if '--output' not in sys.argv:
        sys.argv += ['--output', str(Path(__file__).resolve().parents[1] / 'build/bundled-fonts-20261205/device')]
    raise SystemExit(harness.main())
