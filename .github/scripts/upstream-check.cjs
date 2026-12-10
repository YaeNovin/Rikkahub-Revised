const fs = require('node:fs');
async function run({ github, core }) {
  const policy = require('../ci-policy.json').upstream;
  const [owner, repo] = policy.repository.split('/');
  const [{ data: head }, { data: latest }, { data: comparison }] = await Promise.all([
    github.rest.repos.getCommit({ owner, repo, ref: policy.branch }),
    github.rest.repos.getLatestRelease({ owner, repo }),
    github.rest.repos.compareCommitsWithBasehead({ owner, repo, basehead: `${policy.lastObserved}...${policy.branch}`, per_page: 100 }),
  ]);
  if (!['identical', 'ahead'].includes(comparison.status)) throw new Error(`Upstream history changed (${comparison.status}); review the observation marker.`);
  const report = { checkedAt: new Date().toISOString(), ...policy, head: head.sha,
    latestRelease: { version: latest.tag_name, url: latest.html_url }, newCommits: comparison.total_commits,
    compareUrl: comparison.html_url, displayedCommits: comparison.commits.map(x => ({ sha: x.sha, subject: x.commit.message.split('\n')[0], url: x.html_url })) };
  fs.mkdirSync('upstream-report', { recursive: true });
  fs.writeFileSync('upstream-report/upstream.json', JSON.stringify(report, null, 2) + '\n');
  const safe = s => String(s).replace(/[<>&|]/g, ' ');
  await core.summary.addHeading('Upstream update report')
    .addRaw(`Review target: ${policy.reviewTargetTag} (${policy.reviewTarget}).\n\n`)
    .addRaw(`Latest release: ${safe(latest.tag_name)}; upstream head: ${head.sha}; new commits since the observation marker: ${comparison.total_commits}.\n\n`)
    .addLink('Compare changes', comparison.html_url)
    .addTable([['Commit', 'Subject'], ...report.displayedCommits.map(x => [x.sha.slice(0, 10), safe(x.subject)])])
    .addRaw(`\n${policy.description} A maximum of 100 commits is displayed; the JSON and comparison link record the complete count.\n`).write();
}
module.exports = { run };
