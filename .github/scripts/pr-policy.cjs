const { execFileSync } = require('node:child_process');
const policy = require('../ci-policy.json').pullRequests;

const nonLocale = new Set(['car', 'desk', 'land', 'port', 'night', 'notnight', 'watch', 'television', 'normal', 'small', 'large', 'xlarge', 'round', 'notround', 'widecg', 'nowidecg', 'highdr', 'lowdr']);
function localeKey(path) {
  const web = path.match(/^web-ui\/app\/locales\/([^/]+)\//);
  if (web) return `web:${web[1]}`;
  const android = path.match(/(?:^|\/)src\/[^/]+\/res\/values-([^/]+)\//);
  if (!android) return null;
  const q = android[1];
  const bcp = q.match(/^(b\+[A-Za-z]{2,3}(?:\+[A-Za-z0-9]+)*)(?:-|$)/);
  if (bcp) return `android:${bcp[1]}`;
  const legacy = q.match(/^([a-z]{2,3})(-r(?:[A-Z]{2}|\d{3}))?(?:-|$)/);
  return legacy && !nonLocale.has(legacy[1]) ? `android:${legacy[1]}${legacy[2] || ''}` : null;
}
function productFile(path) {
  return !/^(?:\.github\/|docs\/|scripts\/|\.agents\/)/.test(path)
    && !/(?:^|\/)(?:README[^/]*|LICENSE[^/]*|NOTICE[^/]*)$/.test(path)
    && !/(?:^|\/)(?:pnpm-lock\.yaml|yarn\.lock|package-lock\.json)$/.test(path);
}
function evaluate({ files, baseFiles, labels, changedFiles = files.length }) {
  const errors = [];
  const names = new Set(labels.map(x => typeof x === 'string' ? x : x.name));
  const accepted = policy.allowedScopeLabels.filter(x => names.has(x));
  if (accepted.length !== 1) errors.push(`A maintainer must apply exactly one scope label: ${policy.allowedScopeLabels.join(', ')}.`);
  for (const name of policy.blockedScopeLabels) if (names.has(name)) errors.push(`Out of scope: ${name}.`);
  if (files.length !== changedFiles) errors.push('The complete changed-file list could not be inspected; split this PR.');
  const locales = new Set(baseFiles.map(localeKey).filter(Boolean));
  for (const file of files) {
    const locale = localeKey(file.filename);
    if (file.status !== 'removed' && locale && !locales.has(locale)) errors.push(`New language/locale is not accepted: ${locale}.`);
  }
  const product = files.filter(x => productFile(x.filename));
  const lines = product.reduce((n, x) => n + x.additions + x.deletions, 0);
  const deleted = product.filter(x => x.status === 'removed').length;
  if (product.length > policy.maxProductFiles) errors.push(`Product changes cover ${product.length} files; limit ${policy.maxProductFiles}.`);
  if (lines > policy.maxProductLines) errors.push(`Product changes cover ${lines} added/deleted lines; limit ${policy.maxProductLines}.`);
  if (deleted > policy.maxDeletedProductFiles) errors.push(`Product changes delete ${deleted} files; limit ${policy.maxDeletedProductFiles}.`);
  return { ok: !errors.length, errors: [...new Set(errors)], productFiles: product.length, productLines: lines, deletedProductFiles: deleted };
}

async function run({ github, context, core }) {
  const number = context.payload.pull_request.number;
  const { data: pr } = await github.rest.pulls.get({ ...context.repo, pull_number: number });
  if (pr.state !== 'open') return;
  const files = await github.paginate(github.rest.pulls.listFiles, { ...context.repo, pull_number: number, per_page: 100 });
  const baseFiles = execFileSync('git', ['ls-tree', '-r', '--name-only', pr.base.sha], { encoding: 'utf8' }).trim().split('\n');
  const result = evaluate({ files, baseFiles, labels: pr.labels, changedFiles: pr.changed_files });
  const { data: latest } = await github.rest.pulls.get({ ...context.repo, pull_number: number });
  if (latest.head.sha !== pr.head.sha || latest.base.sha !== pr.base.sha) {
    core.setFailed('PR changed during inspection; wait for the synchronized run.');
    return;
  }
  const summary = [policy.description, '', `Product files: ${result.productFiles}; changed lines: ${result.productLines}.`, '',
    ...result.errors.map(x => `- ${x}`), '',
    'Scope labels classify the change; they do not replace the required human review. Small fixes to existing UI remain eligible. A new UI or broad feature change must not be classified as a small fix.'].join('\n');
  // This trusted base-branch workflow reads PR metadata only. It never checks out or executes PR code.
  // Attach the result to the PR head, not pull_request_target's base SHA.
  await github.rest.checks.create({ ...context.repo, name: 'PR scope', head_sha: pr.head.sha, status: 'completed',
    conclusion: result.ok ? 'success' : 'failure', output: { title: result.ok ? 'Within accepted scope' : 'PR scope requires attention', summary } });
  await core.summary.addHeading('PR scope').addRaw(summary).write();
  if (!result.ok) core.setFailed(result.errors.join('\n'));
}
module.exports = { evaluate, localeKey, productFile, run };
