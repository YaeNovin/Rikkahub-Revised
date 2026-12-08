// Offline browser characterization. The table is a probe UI, not a candidate library widget.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const root = path.resolve(__dirname, '../..');
const out = path.join(root, 'build/bazi-libraries-20261208');
const results = path.join(out, 'results');
const shots = path.join(out, 'screenshots');
const tyme = JSON.parse(fs.readFileSync(path.join(results, 'tyme.json'), 'utf8'));
fs.mkdirSync(shots, { recursive: true });

// Load the original CommonJS distributions without npm install or rewriting library code.
const modules = {
  lunisolar: path.join(out, 'node_modules/lunisolar/dist/lunisolar.js'),
  '@lunisolar/utils': path.join(out, 'node_modules/@lunisolar/utils/dist/index.js'),
  '@lunisolar/plugin-takesound': path.join(out, 'node_modules/@lunisolar/plugin-takesound/dist/index.js'),
  '@lunisolar/plugin-char8ex': path.join(out, 'node_modules/@lunisolar/plugin-char8ex/dist/index.js'),
  lunar: path.join(out, 'node_modules/lunar-javascript/lunar.js'),
  bazi: path.join(out, 'vendor/bazi-engine/engine/engine.dist.js'),
};
const bundle = `(function(){const factories={${Object.entries(modules).map(([name, file]) =>
  `${JSON.stringify(name)}:function(module,exports,require){\n${fs.readFileSync(file, 'utf8')}\n}`
).join(',')}};const cache={};function load(id){if(cache[id])return cache[id].exports;
if(!factories[id])throw Error('Unexpected dependency '+id);const m={exports:{}};cache[id]=m;
factories[id](m,m.exports,load);return m.exports;}
window.candidates={lunisolar:load('lunisolar'),lunar:load('lunar'),bazi:load('bazi')};
window.candidates.lunisolar.extend(load('@lunisolar/plugin-char8ex').char8ex);})();`;
const html = `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>八字候选库离线验证</title><style>
:root{color-scheme:light dark;--bg:#f6f7fb;--surface:#fff;--ink:#192430;--line:#c8d2e1;--accent:#365584}
@media(prefers-color-scheme:dark){:root{--bg:#111924;--surface:#1c2837;--ink:#edf3fb;--line:#53677d;--accent:#bad5ff}}
*{box-sizing:border-box}body{margin:0;padding:16px;background:var(--bg);color:var(--ink);font:16px/1.65 system-ui,sans-serif}
main{max-width:980px;margin:auto}h1{font-size:1.4em;margin:0 0 8px}h2{font-size:1.1em}p{margin:8px 0}
section{padding:16px;margin:16px 0;background:var(--surface);border:1px solid var(--line);border-radius:14px}
label{display:block}select{font:inherit;width:100%;min-height:44px;background:var(--surface);color:inherit;padding:8px;border:1px solid var(--line);border-radius:8px}
.scroll{overflow-x:auto}table{border-collapse:collapse;width:100%;min-width:520px}th,td{padding:10px;text-align:left;border-bottom:1px solid var(--line)}
th{color:var(--accent)}td:nth-child(n+2){white-space:nowrap}summary{cursor:pointer;min-height:44px;color:var(--accent)}
.gods{display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:12px}.gods p{padding:12px;border:1px solid var(--line);border-radius:8px}
code{overflow-wrap:anywhere}#status{color:var(--accent)}
</style></head><body><main><h1>八字扩展 · 候选库对照</h1>
<p>本机离线验证界面。各库提供计算数据，本表并非库自带的盘面。</p>
<section><label for="sample">合成出生时间与边界样本</label><select id="sample"></select><p id="status" role="status"></p>
<div class="scroll" tabindex="0" aria-label="四柱对照，可横向滚动"><table><thead><tr><th scope="col">实现</th><th scope="col">年柱</th><th scope="col">月柱</th><th scope="col">日柱</th><th scope="col">时柱</th></tr></thead><tbody id="pillars"></tbody></table></div>
<p>Tyme / sxtwl 为本机计算快照；三个 JavaScript 候选在当前浏览器重新执行。</p></section>
<section><details><summary>char8ex 个人神煞与藏干</summary><p>固定合成样本：2023-01-15 12:26，男；此项不随上方日期切换。</p><div class="gods" id="gods"></div></details></section>
<section><details><summary>Tyme 四种起运算法</summary><p>固定合成样本：2000-02-29 12:00，男；此项不随上方日期切换。</p><div id="onsets"></div></details></section>
</main><script src="/bundle.js"></script></body></html>`;

async function main() {
  const browser = await chromium.launch({ channel: 'msedge', headless: true });
  const reports = [];
  try {
    for (const zone of ['UTC', 'Asia/Shanghai', 'America/New_York']) {
      const node = JSON.parse(fs.readFileSync(path.join(results, `node-${zone.replaceAll('/', '_')}.json`), 'utf8'));
      for (const theme of ['light', 'dark']) for (const width of [320, 412, 1000]) {
        const context = await browser.newContext({ timezoneId: zone, colorScheme: theme,
          viewport: { width, height: 1100 }, isMobile: width < 500, hasTouch: width < 500 });
        const external = [], errors = [];
        let checks = 0;
        const check = (value, label) => { assert(value, label); checks++; };
        try {
          await context.route('**/*', route => {
            const url = new URL(route.request().url());
            if (url.origin !== 'https://bazi-probe.local') { external.push(url.href); return route.abort(); }
            if (url.pathname === '/') return route.fulfill({ contentType: 'text/html', body: html });
            if (url.pathname === '/bundle.js') return route.fulfill({ contentType: 'text/javascript', body: bundle });
            return route.fulfill({ status: 404, body: 'missing' });
          });
          await context.setOffline(true);
          const page = await context.newPage();
          page.on('pageerror', error => errors.push(error.message));
          await page.goto('https://bazi-probe.local/');
          const actual = await page.evaluate(({ cases, snapshots, onsets }) => {
            const { lunisolar, lunar, bazi } = window.candidates;
            const clock = a => `${a[0]}-${String(a[1]).padStart(2, '0')}-${String(a[2]).padStart(2, '0')} ${a.slice(3).map(v => String(v).padStart(2, '0')).join(':')}`;
            const chart = (a, isUTC) => {
              try {
                const d = lunisolar(clock(a), { isUTC });
                return { pillars: d.char8ex(1).list.map(p => p.toString()),
                  lunar: [d.lunar.year, (d.lunar.isLeapMonth ? -1 : 1) * (d.lunar.month % 100), d.lunar.day] };
              } catch (e) { return { pillars: null, lunar: null, error: e.message }; }
            };
            const rows = cases.map(row => {
              const a = row.ymdhms, utc = chart(a, true), local = chart(a, false);
              const old = lunar.Solar.fromYmdHms(...a).getLunar().getEightChar(); old.setSect(1);
              return { id: row.id, lunisolar: utc.pillars, lunisolarLocal: local.pillars,
                lunar: [old.getYear(), old.getMonth(), old.getDay(), old.getTime()],
                baziEngine: bazi.paipanStrict('synthetic', '男', ...a.slice(0, 5), '', 'no').pillars,
                lunarDate: { lunisolar: utc.lunar, lunisolarLocal: local.lunar }, error: utc.error };
            });
            const sample = lunisolar('2023-01-15 12:26:00', { isUTC: true }).char8ex(1);
            const gods = sample.list.map(p => p.gods.map(g => g.name));
            const select = document.querySelector('#sample');
            const visible = ['ordinary-2000-2', 'lichun-minus60s', 'lichun-plus60s', 'ordinary-2100-1', 'ordinary-2057-10'];
            for (const id of visible) {
              const row = cases.find(r => r.id === id), option = document.createElement('option');
              option.value = id; option.textContent = row.clock; select.append(option);
            }
            const show = () => {
              const row = rows.find(r => r.id === select.value), ref = snapshots.find(r => r.id === row.id);
              const host = document.querySelector('#pillars'); host.replaceChildren();
              for (const [label, value] of [['Tyme 1.5.2', ref.tyme], ['Lunisolar UTC', row.lunisolar],
                ['Lunisolar local', row.lunisolarLocal], ['Lunar JS 1.7.8', row.lunar],
                ['Bazi engine 1.3.20', row.baziEngine], ['sxtwl 2.0.7', ref.sxtwl]]) {
                const tr = document.createElement('tr');
                for (const text of [label, ...(value || ['范围错误', '—', '—', '—'])]) {
                  const td = document.createElement('td'); td.textContent = text; tr.append(td);
                }
                host.append(tr);
              }
              document.querySelector('#status').textContent = row.error ? `已捕获库异常：${row.error}` : '已完成当前样本计算；边界差异需按各自规则核对。';
              window.selectedProbe = row;
            };
            select.addEventListener('change', show); show();
            sample.list.forEach((p, i) => {
              const text = document.createElement('p');
              text.textContent = `${['年柱', '月柱', '日柱', '时柱'][i]} ${p} · 藏干 ${p.branch.hiddenStems.map(s => s.toString()).join('、')} · ${gods[i].join('、')}`;
              document.querySelector('#gods').append(text);
            });
            onsets.filter(r => r.gender === '男').forEach(row => {
              const p = document.createElement('p'), code = document.createElement('code');
              code.textContent = row.provider; p.append(code, `：${row.end}`); document.querySelector('#onsets').append(p);
            });
            return { rows, gods, zone: Intl.DateTimeFormat().resolvedOptions().timeZone };
          }, { cases: tyme.rows, snapshots: node.rows, onsets: tyme.onset });
          for (let i = 0; i < actual.rows.length; i++) {
            for (const key of ['lunisolar', 'lunisolarLocal', 'lunar', 'baziEngine']) {
              assert.deepEqual(actual.rows[i][key], node.rows[i][key], `${zone} ${actual.rows[i].id} ${key}`); checks++;
            }
            assert.deepEqual(actual.rows[i].lunarDate, {
              lunisolar: node.rows[i].lunarDate.lunisolar, lunisolarLocal: node.rows[i].lunarDate.lunisolarLocal,
            }); checks++;
          }
          assert.deepEqual(actual.gods, node.extensions.standaloneGods); checks++;
          await page.locator('#sample').selectOption('ordinary-2100-1');
          check((await page.locator('#status').innerText()).includes('已捕获库异常'), 'range error visible');
          await page.locator('#sample').selectOption('lichun-minus60s');
          assert.deepEqual(await page.evaluate(() => window.selectedProbe.lunisolar), node.rows.find(r => r.id === 'lichun-minus60s').lunisolar); checks++;
          for (const summary of ['char8ex 个人神煞与藏干', 'Tyme 四种起运算法']) await page.getByText(summary, { exact: true }).click();
          check(await page.locator('#gods p').count() === 4, 'four pillar details');
          check(await page.locator('#onsets p').count() === 4, 'four onset conventions');
          check(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), 'page width');
          await page.evaluate(() => document.body.style.fontSize = '22.4px');
          check(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), 'large text width');
          await page.evaluate(() => document.body.style.fontSize = '16px');
          if (zone === 'Asia/Shanghai') await page.screenshot({ path: path.join(shots, `libraries-${theme}-${width}.png`), fullPage: true });
          assert.deepEqual(external, []); checks++;
          assert.deepEqual(errors, []); checks++;
          reports.push({ zone, theme, width, checks, cases: actual.rows.length, external, errors });
        } finally { await context.close(); }
      }
    }
    const report = { browser: browser.version(), contexts: reports.length,
      checks: reports.reduce((n, row) => n + row.checks, 0), reports };
    fs.writeFileSync(path.join(results, 'browser.json'), JSON.stringify(report, null, 2) + '\n');
    console.log(JSON.stringify({ browser: report.browser, contexts: report.contexts, checks: report.checks, screenshots: 6 }));
  } finally { await browser.close(); }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
