"""Validate bundled civil-time rules and all entertainment cards on an isolated device package."""
import sys
from pathlib import Path
import qa_assistant_tools as harness

if __name__=='__main__':
    harness.PACKAGE='me.rerere.rikkahub.revised.entertainmentqa'
    harness.TEST_PACKAGE=harness.PACKAGE+'.test'
    harness.TEST_CLASSES='me.rerere.rikkahub.TimeZoneDeviceTest,me.rerere.rikkahub.EntertainmentDeviceTest'
    harness.EVIDENCE_DIRS=('files/timezones','files/entertainment')
    harness.EXPECTED_TESTS=6
    harness.TEST_DESCRIPTION='Checking all-zone time oracle, Android rule differences, defaults, DST boundaries and corrected offline charts'
    if '--output' not in sys.argv:sys.argv+=['--output',str(Path(__file__).resolve().parents[1]/'build/timezones/device')]
    raise SystemExit(harness.main())
