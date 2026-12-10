const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { run } = require('../scripts/upstream-check.cjs');
const policyPath = path.resolve(__dirname, '../ci-policy.json');

for (const status of ['identical', 'ahead']) test(`upstream ${status} produces a read-only report`, async () => {
  const before = fs.readFileSync(policyPath, 'utf8');
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'rikkahub-upstream-'));
  const cwd = process.cwd();
  const summary = { addHeading() { return this; }, addRaw() { return this; }, addLink() { return this; }, addTable() { return this; }, async write() {} };
  const github = { rest: { repos: {
    async getCommit() { return { data: { sha: 'f'.repeat(40) } }; },
    async getLatestRelease() { return { data: { tag_name: '3.3.4', html_url: 'https://example.test/release' } }; },
    async compareCommitsWithBasehead() { return { data: { status, total_commits: status === 'ahead' ? 1 : 0, html_url: 'https://example.test/compare', commits: [] } }; },
  } } };
  try {
    process.chdir(directory); await run({ github, core: { summary } });
    const report = JSON.parse(fs.readFileSync('upstream-report/upstream.json', 'utf8'));
    assert.equal(report.newCommits, status === 'ahead' ? 1 : 0);
    assert.equal(report.reviewTargetTag, '2.5.6');
    assert.equal(fs.readFileSync(policyPath, 'utf8'), before);
  } finally { process.chdir(cwd); fs.rmSync(directory, { recursive: true, force: true }); }
});
test('rewritten upstream history fails instead of silently advancing a marker', async () => {
  const github = { rest: { repos: {
    async getCommit() { return { data: { sha: 'f'.repeat(40) } }; },
    async getLatestRelease() { return { data: { tag_name: '3.3.4' } }; },
    async compareCommitsWithBasehead() { return { data: { status: 'diverged' } }; },
  } } };
  await assert.rejects(() => run({ github, core: {} }), /history changed/);
});
