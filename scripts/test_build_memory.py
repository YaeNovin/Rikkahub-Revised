"""Guard against starting oversized or overlapping builds on a busy workstation."""
import contextlib
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import build_qa
from build_memory import HostMemory, build_slot, plan_memory


class BuildMemoryTest(unittest.TestCase):
    def test_commit_exhaustion_blocks_even_with_free_physical_ram(self):
        plan = plan_memory(HostMemory(16384, 10000, 0), [':app:assembleDebug'])
        self.assertFalse(plan.enough_memory)
        self.assertEqual(plan.headroom_mib, 0)

    def test_busy_16g_host_uses_smaller_heap_but_preserves_system_reserve(self):
        plan = plan_memory(HostMemory(16384, 6600, 5800), [':app:assembleDebug'])
        self.assertEqual(plan.heap_mib, 2048)
        self.assertTrue(plan.enough_memory)
        self.assertLess(plan.estimated_peak_mib, plan.headroom_mib - plan.reserve_mib)

    def test_lint_accounts_for_separate_jvm_and_check_task(self):
        host = HostMemory(16384, 10000, 9000)
        build = plan_memory(host, [':app:assembleDebug'])
        lint = plan_memory(host, [':app:check'])
        self.assertEqual(build.heap_mib, 3072)
        self.assertEqual(lint.heap_mib, 2048)
        self.assertTrue(lint.lint)
        self.assertGreater(lint.estimated_peak_mib - lint.heap_mib,
                           build.estimated_peak_mib - build.heap_mib)

    def test_explicit_workers_multiply_lint_budget(self):
        host = HostMemory(16384, 7000, 7000)
        self.assertTrue(plan_memory(host, ['lint']).enough_memory)
        self.assertFalse(plan_memory(host, ['lint'], workers=4).enough_memory)
        with self.assertRaises(ValueError):
            plan_memory(host, ['lint'], heap_mib=8192)

    def test_limits_are_actually_passed_to_gradle(self):
        plan = plan_memory(None, [':app:testDebugUnitTest'])
        args = plan.gradle_arguments()
        self.assertIn('-Pkotlin.compiler.execution.strategy=in-process', args)
        self.assertIn('-Pandroid.experimental.lint.heapSize=1024m', args)
        self.assertTrue(any('-Xmx2048m' in arg and 'MaxMetaspaceSize=768m' in arg for arg in args))

    def test_low_memory_exits_before_loading_toolchain_or_spawning(self):
        with patch.object(build_qa, 'read_host_memory', return_value=HostMemory(16384, 1000, 500)), \
                patch.object(build_qa, 'load_resources') as resources, contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit):
                build_qa.main([':app:assembleDebug'])
            resources.assert_not_called()

    def test_memory_is_rechecked_before_retries_start_a_process(self):
        from types import SimpleNamespace
        plan = plan_memory(HostMemory(16384, 9000, 9000), [':app:assembleDebug'])
        with tempfile.TemporaryDirectory() as directory, \
                patch.object(build_qa, 'read_host_memory', return_value=HostMemory(16384, 1000, 500)), \
                patch.object(build_qa.subprocess, 'Popen') as process, contextlib.redirect_stdout(io.StringIO()):
            code = build_qa.run_attempts([], {}, Path(directory),
                SimpleNamespace(max_attempts=1, allow_low_memory=False, offline=True), plan)
            self.assertEqual(code, 2)
            process.assert_not_called()

    def test_legacy_raw_heap_override_cannot_bypass_common_budget(self):
        with contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit):
                build_qa.main(['--', ':app:assembleDebug', '-Dorg.gradle.jvmargs=-Xmx8192m'])

    def test_lock_excludes_another_build_and_releases_after_error(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'build.lock'
            with self.assertRaisesRegex(ValueError, 'fixture'):
                with build_slot(path):
                    with self.assertRaises(RuntimeError):
                        with build_slot(path):
                            self.fail('Overlapping build acquired the slot')
                    raise ValueError('fixture')
            with build_slot(path):
                pass


if __name__ == '__main__':
    unittest.main()
