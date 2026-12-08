"""Run synthetic entertainment verification only in the isolated Debug package."""
import sys
from pathlib import Path
import qa_assistant_tools as harness

if __name__ == '__main__':
    harness.PACKAGE = 'me.rerere.rikkahub.revised.entertainmentqa'
    harness.TEST_PACKAGE = harness.PACKAGE + '.test'
    harness.TEST_CLASSES = 'me.rerere.rikkahub.EntertainmentDeviceTest'
    harness.EVIDENCE_DIRS = ('files/entertainment',)
    harness.EXPECTED_TESTS = 6
    harness.TEST_DESCRIPTION = 'Checking native time/pillars, QuickJS calculators, assistant gates and themed offline cards/fullscreen'
    if '--output' not in sys.argv:
        sys.argv += ['--output', str(Path(__file__).resolve().parents[1] / 'build/entertainment-runtime/device')]
    raise SystemExit(harness.main())
