const { test } = require('node:test');
const assert = require('node:assert/strict');
const { evaluate, localeKey, run } = require('../scripts/pr-policy.cjs');
const { execFileSync } = require('node:child_process');
const base = ['app/src/main/res/values/strings.xml', 'app/src/main/res/values-zh/strings.xml', 'app/src/main/res/values-ja/strings.xml', 'web-ui/app/locales/en-US/common.json'];
const file = (filename, additions = 1, deletions = 0, status = 'modified') => ({ filename, additions, deletions, status });
const check = (files, labels = ['scope:bugfix'], extra = {}) => evaluate({ files, baseFiles: base, labels, ...extra });
test('a classified small fix to existing UI remains eligible', () => assert.equal(check([file('app/src/main/java/ui/pages/ChatPage.kt', 10, 5)]).ok, true));
test('scope classification is required', () => assert.equal(check([], []).ok, false));
test('multiple scope classifications fail', () => assert.equal(check([], ['scope:bugfix', 'scope:maintenance']).ok, false));
for (const label of ['scope:new-language', 'scope:new-ui', 'scope:large-change']) test(`blocked intent ${label}`, () => assert.equal(check([], ['scope:bugfix', label]).ok, false));
test('new Android language fails even with an accepted label', () => assert.equal(check([file('app/src/main/res/values-fr/strings.xml', 1, 0, 'added')]).ok, false));
test('a renamed resource cannot introduce a new language', () => assert.equal(check([file('app/src/main/res/values-fr/strings.xml', 0, 0, 'renamed')]).ok, false));
test('existing-language corrections pass', () => assert.equal(check([file('app/src/main/res/values-ja/strings.xml')]).ok, true));
test('new web language fails', () => assert.equal(check([file('web-ui/app/locales/de-DE/page.json', 2, 0, 'added')]).ok, false));
test('Android non-language qualifiers are not languages', () => {
  for (const q of ['night', 'night-v31', 'land', 'car', 'sw600dp', 'v26']) assert.equal(localeKey(`app/src/main/res/values-${q}/styles.xml`), null);
});
test('locale plus non-language qualifiers retains the locale identity', () => assert.equal(localeKey('app/src/main/res/values-ja-night/strings.xml'), 'android:ja'));
test('BCP47 locale detected', () => assert.equal(localeKey('app/src/main/res/values-b+sr+Latn/strings.xml'), 'android:b+sr+Latn'));
test('region-specific locale detected', () => assert.equal(localeKey('app/src/main/res/values-zh-rTW/strings.xml'), 'android:zh-rTW'));
test('large feature addition fails', () => assert.equal(check([file('app/feature.kt', 801)]).ok, false));
test('large removal fails', () => assert.equal(check([file('app/feature.kt', 0, 801)]).ok, false));
test('too many product files fail', () => assert.equal(check(Array.from({ length: 21 }, (_, i) => file(`ai/${i}.kt`))).ok, false));
test('broad removal fails even when the files are small', () => assert.equal(check(Array.from({ length: 4 }, (_, i) => file(`ai/${i}.kt`, 0, 1, 'removed'))).ok, false));
test('truncated API file list fails closed', () => assert.equal(check([file('app/a.kt')], ['scope:bugfix'], { changedFiles: 3001 }).ok, false));
test('workflow maintenance is separate from product-size limits', () => assert.equal(check([file('.github/workflows/test.yml', 900)], ['scope:maintenance']).ok, true));
function mocks(changedDuringRead = false) {
  const sha = execFileSync('git', ['rev-parse', 'HEAD'], { encoding: 'utf8' }).trim();
  const pr = { number: 123, state: 'open', head: { sha: 'b'.repeat(40) }, base: { sha }, changed_files: 1, labels: ['scope:maintenance'] };
  const created = [], failed = [];
  let reads = 0;
  const summary = { addHeading() { return this; }, addRaw() { return this; }, async write() {} };
  const github = { rest: { pulls: { async get() { reads++; return { data: changedDuringRead && reads > 1 ? { ...pr, head: { sha: 'c'.repeat(40) } } : pr }; }, listFiles() {} }, checks: { async create(x) { created.push(x); } } },
    async paginate() { return [file('.github/workflows/example.yml')]; } };
  return { github, context: { repo: { owner: 'test', repo: 'test' }, sha, payload: { pull_request: { number: 123 } } },
    core: { summary, setFailed(x) { failed.push(x); } }, created, failed, pr };
}
test('trusted policy posts its check to the PR head rather than the target base', async () => {
  const input = mocks(); await run(input);
  assert.equal(input.created[0].head_sha, input.pr.head.sha);
  assert.equal(input.created[0].conclusion, 'success');
  assert.equal(input.failed.length, 0);
});
test('PR changes during inspection cannot receive a stale successful check', async () => {
  const input = mocks(true); await run(input);
  assert.equal(input.created.length, 0);
  assert.equal(input.failed.length, 1);
});
