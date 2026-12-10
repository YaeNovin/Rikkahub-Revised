const { execFileSync } = require('node:child_process');
const configuration = require('../ci-policy.json');
const policy = configuration.pullRequests;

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
// Use GitHub's server-supplied PR identity, never labels, the PR body or author_association.
function isOwnerDevelopment(pr) {
  if (!policy.allowSameRepositoryOwnerPullRequests) return false;
  const base = pr.base?.repo;
  const head = pr.head?.repo;
  const owner = base?.owner;
  return base?.full_name === configuration.repository && head?.full_name === base.full_name
    && owner?.type === 'User' && Number.isSafeInteger(owner.id) && owner.id > 0
    && pr.user?.type === 'User' && pr.user.id === owner.id
    && typeof owner.login === 'string' && typeof pr.user.login === 'string'
    && pr.user.login.toLowerCase() === owner.login.toLowerCase();
}
function evaluate({ files, baseFiles, labels, changedFiles = files.length, ownerDevelopment = false }) {
  const errors = [];
  const names = new Set(labels.map(x => typeof x === 'string' ? x : x.name));
  const accepted = policy.allowedScopeLabels.filter(x => names.has(x));
  if (!ownerDevelopment && accepted.length !== 1) errors.push(`A maintainer must apply exactly one scope label: ${policy.allowedScopeLabels.join(', ')}.`);
  for (const name of policy.blockedScopeLabels) if (!ownerDevelopment && names.has(name)) errors.push(`Out of scope: ${name}.`);
  if (files.length !== changedFiles) errors.push('The complete changed-file list could not be inspected; split this PR.');
  const locales = new Set(baseFiles.map(localeKey).filter(Boolean));
  for (const file of files) {
    const locale = localeKey(file.filename);
    if (!ownerDevelopment && file.status !== 'removed' && locale && !locales.has(locale)) errors.push(`New language/locale is not accepted: ${locale}.`);
  }
  const product = files.filter(x => productFile(x.filename));
  const lines = product.reduce((n, x) => n + x.additions + x.deletions, 0);
  const deleted = product.filter(x => x.status === 'removed').length;
  if (!ownerDevelopment && product.length > policy.maxProductFiles) errors.push(`Product changes cover ${product.length} files; limit ${policy.maxProductFiles}.`);
  if (!ownerDevelopment && lines > policy.maxProductLines) errors.push(`Product changes cover ${lines} added/deleted lines; limit ${policy.maxProductLines}.`);
  if (!ownerDevelopment && deleted > policy.maxDeletedProductFiles) errors.push(`Product changes delete ${deleted} files; limit ${policy.maxDeletedProductFiles}.`);
  return { ok: !errors.length, errors: [...new Set(errors)], productFiles: product.length, productLines: lines, deletedProductFiles: deleted };
}

async function run({ github, context, core }) {
  const number = context.payload.pull_request.number;
  const { data: pr } = await github.rest.pulls.get({ ...context.repo, pull_number: number });
  if (pr.state !== 'open') return;
  const files = await github.paginate(github.rest.pulls.listFiles, { ...context.repo, pull_number: number, per_page: 100 });
  const baseFiles = execFileSync('git', ['ls-tree', '-r', '--name-only', pr.base.sha], { encoding: 'utf8' }).trim().split('\n');
  const ownerDevelopment = isOwnerDevelopment(pr);
  const result = evaluate({ files, baseFiles, labels: pr.labels, changedFiles: pr.changed_files, ownerDevelopment });
  const { data: latest } = await github.rest.pulls.get({ ...context.repo, pull_number: number });
  if (latest.head.sha !== pr.head.sha || latest.base.sha !== pr.base.sha) {
    core.setFailed('PR changed during inspection; wait for the synchronized run.');
    return;
  }
  const summary = [policy.description, '', `Product files: ${result.productFiles}; changed lines: ${result.productLines}.`, '',
    ...result.errors.map(x => `- ${x}`), '',
    ownerDevelopment
      ? 'Repository owner development: contribution scope limits do not apply. CI still runs; the administrator maintenance path does not require another reviewer.'
      : 'Scope labels classify the change; they do not replace maintainer review of external PRs. Small fixes to existing UI remain eligible. A new UI or broad feature change must not be classified as a small fix.'].join('\n');
  // This trusted base-branch workflow reads PR metadata only. It never checks out or executes PR code.
  // Attach the result to the PR head, not pull_request_target's base SHA.
  await github.rest.checks.create({ ...context.repo, name: 'PR scope', head_sha: pr.head.sha, status: 'completed',
    conclusion: result.ok ? 'success' : 'failure', output: { title: result.ok ? 'Within accepted scope' : 'PR scope requires attention', summary } });
  await core.summary.addHeading('PR scope').addRaw(summary).write();
  if (!result.ok) core.setFailed(result.errors.join('\n'));
}
module.exports = { evaluate, isOwnerDevelopment, localeKey, productFile, run };
