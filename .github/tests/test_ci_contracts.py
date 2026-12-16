import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
def load(name):
    spec = importlib.util.spec_from_file_location(name, ROOT / f'.github/scripts/{name}.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module
version = load('check-version')
lint = load('check-lint')

class VersionContractTest(unittest.TestCase):
    def test_frozen_current_release(self):
        version.validate(('2.4.8-revised.20', 196), ('2.4.8-revised.20', 196))
    def test_transition_remains_visible_to_old_clients(self):
        version.validate(('3.0.0', 197), ('2.4.8-revised.20', 196))
        with self.assertRaises(ValueError):
            version.validate(('1.0.0', 197), ('2.4.8-revised.20', 196))
    def test_each_supported_bump(self):
        for name in ['4.0.0', '3.3.0', '3.2.6', '3.2.5.1']:
            with self.subTest(name=name): version.validate((name, 201), ('3.2.5', 200))
    def test_hotfix_returns_to_three_parts(self):
        version.validate(('3.2.6', 202), ('3.2.5.2', 201))
    def test_invalid_format(self):
        for name in ['3.0', 'v3.0.0', '3.0.0-beta', '03.0.0', '3.0.0.0', '3.0.0.1.2']:
            with self.subTest(name=name), self.assertRaises(ValueError): version.parts(name)
    def test_lower_segments_reset(self):
        with self.assertRaises(ValueError): version.validate(('3.3.5', 201), ('3.2.5', 200))
    def test_no_reused_android_version_code(self):
        with self.assertRaises(ValueError): version.validate(('3.2.6', 200), ('3.2.5', 200))
    def test_standalone_numeric_release_cannot_reuse_legacy_code(self):
        with self.assertRaises(ValueError): version.validate(('3.0.0', 196))
    def test_tag_exactly_matches(self):
        version.validate(('3.0.0', 197), tag='3.0.0')
        with self.assertRaises(ValueError): version.validate(('3.0.0', 197), tag='v3.0.0')
    def test_one_step_only(self):
        with self.assertRaises(ValueError): version.validate(('5.0.0', 201), ('3.2.5', 200))
    def test_metadata_is_parsed_without_running_gradle(self):
        text = 'val releaseVersionName = "3.0.0"\n  versionCode = 197\n'
        self.assertEqual(version.metadata(text), ('3.0.0', 197))

class LintContractTest(unittest.TestCase):
    def report(self, directory, message='old', count=1, line='4'):
        path = Path(directory) / 'lint.xml'
        issue = f'<issue id="NewApi" severity="Error" message="{message}" errorLine1="call()"><location file="app/src/A.kt" line="{line}"/></issue>'
        path.write_text('<issues>' + issue * count + '</issues>', encoding='utf-8')
        return path
    def test_known_issue_is_allowed(self):
        with tempfile.TemporaryDirectory() as d:
            path = self.report(d)
            known = {'fingerprints': [x[0] for x in lint.diagnostics(path)]}
            lint.check(path, known)
    def test_line_number_movement_does_not_hide_or_create_errors(self):
        with tempfile.TemporaryDirectory() as d:
            path = self.report(d)
            known = {'fingerprints': [x[0] for x in lint.diagnostics(path)]}
            lint.check(self.report(d, line='99'), known)
    def test_same_total_but_different_error_fails(self):
        with tempfile.TemporaryDirectory() as d:
            path = self.report(d)
            known = {'fingerprints': [x[0] for x in lint.diagnostics(path)]}
            with self.assertRaises(ValueError): lint.check(self.report(d, message='new'), known)
    def test_new_duplicate_of_existing_error_fails(self):
        with tempfile.TemporaryDirectory() as d:
            path = self.report(d)
            known = {'fingerprints': [x[0] for x in lint.diagnostics(path)]}
            with self.assertRaises(ValueError): lint.check(self.report(d, count=2), known)
    def test_windows_evidence_and_ci_paths_normalize_identically(self):
        self.assertEqual(lint.normalize(r'D:\\snapshot\\source\\app\\src\\A.kt'), 'app/src/A.kt')
    def test_missing_or_malformed_report_is_not_a_pass(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / 'lint.xml'
            with self.assertRaises(FileNotFoundError): lint.diagnostics(path)
            path.write_text('<unexpected/>')
            with self.assertRaises(ValueError): lint.diagnostics(path)
    def test_external_pr_requires_approval_and_checks_but_admin_can_maintain_alone(self):
        rule = json.loads((ROOT / '.github/rulesets/main.json').read_text())
        self.assertEqual(rule['bypass_actors'], [
            {'actor_id': 5, 'actor_type': 'RepositoryRole', 'bypass_mode': 'always'}])
        review = next(x for x in rule['rules'] if x['type'] == 'pull_request')['parameters']
        self.assertEqual(review['required_approving_review_count'], 1)
        self.assertTrue(review['dismiss_stale_reviews_on_push'])
        self.assertTrue(review['require_last_push_approval'])
        checks = next(x for x in rule['rules'] if x['type'] == 'required_status_checks')['parameters']['required_status_checks']
        self.assertEqual({x['context'] for x in checks}, {'PR scope', 'Version check', 'Android PR CI', 'WebUI CI', 'Workflow CI'})

    def test_android_pr_validation_is_path_scoped_and_keeps_running_jobs(self):
        workflow = (ROOT / '.github/workflows/pr-ci.yml').read_text(encoding='utf-8')
        self.assertRegex(workflow, r'(?m)^  pull_request:\s*$')
        self.assertIn('name: Android CI scope', workflow)
        self.assertNotRegex(workflow, r'(?m)^  push:')
        self.assertIn('git diff --name-only "$range" >', workflow)
        self.assertIn("needs.scope.outputs.android == 'true'", workflow)
        self.assertIn("needs.scope.result != 'success'", workflow)
        self.assertRegex(workflow, r'(?m)^  cancel-in-progress: false\s*$')
    def test_history_integrity_has_no_admin_bypass(self):
        rule = json.loads((ROOT / '.github/rulesets/main-integrity.json').read_text())
        self.assertEqual(rule['enforcement'], 'active')
        self.assertEqual(rule['bypass_actors'], [])
        self.assertEqual(rule['conditions']['ref_name']['include'], ['~DEFAULT_BRANCH'])
        self.assertEqual({x['type'] for x in rule['rules']}, {'deletion', 'non_fast_forward'})
        review = json.loads((ROOT / '.github/rulesets/main.json').read_text())
        self.assertFalse({'deletion', 'non_fast_forward'} & {x['type'] for x in review['rules']})

if __name__ == '__main__': unittest.main()
