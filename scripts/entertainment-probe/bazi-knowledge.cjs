// Characterize original data APIs plus optional search/alias helpers. No plugin installation.
const fs = require('node:fs'), path = require('node:path'), { pathToFileURL } = require('node:url');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const root = path.resolve(__dirname, '../..'), out = path.join(root, 'build/bazi-knowledge-20261208');
const vendor = path.join(out, 'node_modules'), results = path.join(out, 'results');
fs.mkdirSync(results, { recursive: true });
const entries = {
  terms: 'dsh-metaphysics/engine/term-dict.js', knowledge: 'dsh-metaphysics/engine/interpret-knowledge.js',
  classics: 'dsh-metaphysics/engine/classics.js', citations: 'dsh-metaphysics/engine/citations.js',
  fulltext: 'dsh-metaphysics/engine/citations-fuwen.js',
  fuse: 'fuse.js/dist/fuse.mjs', opencc: 'opencc-js/dist/esm/full.js',
};

function characterize(modules) {
  const { terms, knowledge, classics, citations, fulltext, fuse, opencc } = modules;
  let checks = 0;
  const check = (condition, label) => { if (!condition) throw Error(label); checks++; };
  const convert = opencc.Converter({ from: 'tw', to: 'cn' });
  const normalize = text => convert(String(text).normalize('NFKC'));
  const dict = terms.TERM_DICT.bazi;
  check(terms.hasDict('bazi') && terms.dictSize('bazi') >= 30, 'glossary exists');
  const records = Object.entries(dict).map(([title, meta]) => {
    check(!!meta.plain && ['T1', 'T2', 'T3'].includes(meta.tier), 'tier and explanation');
    check(terms.termPlain('bazi', title) === meta.plain, 'lookup preserves text');
    const aliases = (terms.SYNONYM_GROUPS.bazi.find(group => group[0] === title) || []).slice(1);
    return { id: 'term:' + title, kind: 'term', title, tier: meta.tier, text: meta.plain, aliases, refs: [] };
  });
  const cards = knowledge.KNOWLEDGE.filter(card => card.system === 'bazi');
  const invalidReferences = [], engineSpecificCards = [];
  for (const card of cards) {
    check(!!card.id && !!card.gist && !!card.detail, 'knowledge card content');
    check(knowledge.STATUS_LABEL[card.status]?.startsWith('文本·'), 'text consistency label');
    const ref = citations.CARD_CITATIONS[card.id];
    const refs = (ref?.refs || []).map(id => {
      const quote = fulltext.citationOfAny(id);
      if (!quote || !quote.quote || !quote.url || !quote.chapter) invalidReferences.push({ card: card.id, id });
      return quote;
    }).filter(Boolean);
    if (/本插件|本库|365\.2422|30 日表/.test(card.detail + (card.note || ''))) engineSpecificCards.push(card.id);
    records.push({ id: 'card:' + card.id, kind: 'card', title: card.gist,
      text: card.detail, note: card.note || '', source: card.source, status: knowledge.STATUS_LABEL[card.status], refs, aliases: [] });
  }
  for (const quote of classics.CLASSICS) {
    check(!!quote.id && !!quote.quote && !!quote.url && !!quote.chapter && !!quote.plain, 'classic quote fields');
    records.push({ id: 'quote:' + quote.id, kind: 'quote', title: classics.CLASSIC_BOOKS[quote.book].name + ' · ' + quote.chapter,
      text: quote.quote, note: quote.plain, refs: [quote], aliases: quote.tags || [] });
  }
  check(new Set(records.map(row => row.id)).size === records.length, 'stable unique identifiers');
  const original = JSON.stringify(records);
  const indexed = records.map(row => ({ ...row, titleNorm: normalize(row.title),
    aliasNorm: row.aliases.map(normalize), textNorm: normalize(row.text + (row.note || '')) }));
  const search = new fuse.default(indexed, { keys: [{ name: 'titleNorm', weight: 4 }, { name: 'aliasNorm', weight: 2 }, 'textNorm'],
    ignoreLocation: true, threshold: 0.25, includeMatches: true, includeScore: true });
  const queries = [];
  for (const [query, expected] of [['纳音', 'term:纳音'], ['納音', 'term:纳音'], ['印綬', 'term:印星'], ['喜用神', 'term:用神'], ['月建', 'term:月令']]) {
    const base = normalize(query), normalized = terms.termTier('bazi', base) ? terms.synonymKey('bazi', base) : base;
    const hits = search.search(normalized, { limit: 5 });
    check(hits[0]?.item.id === expected, 'query alias ' + query);
    check(hits[0].matches.length > 0, 'match metadata');
    queries.push({ query, normalized, first: hits[0].item.id, score: hits[0].score });
  }
  const rawTraditional = terms.termPlain('bazi', '印綬');
  const normalizedTraditional = terms.termPlain('bazi', terms.synonymKey('bazi', normalize('印綬')));
  check(rawTraditional === '' && normalizedTraditional === dict['印星'].plain, 'traditional query needs explicit normalization');
  const unknown = 'zzzzzzzzzzzzzzzz';
  check(terms.termPlain('bazi', unknown) === '' && search.search(unknown).length === 0, 'no invented fallback');
  const scanText = '🙂日主、月令、神煞，日主';
  const scan = terms.scanTerms('bazi', scanText);
  check(scan.filter(hit => hit.term === '日主').length === 2, 'repeated terms retain offsets');
  check(scan.every(hit => scanText.slice(hit.at, hit.at + hit.term.length) === hit.term), 'UTF16 offsets after astral symbol');
  const special = normalize('納音、印綬、乾坤、干支；𠀀 ᚠ 🙂');
  check(special.includes('纳音') && special.includes('印绶'), 'traditional conversion');
  check(special.includes('乾坤') && special.includes('干支') && special.includes('𠀀 ᚠ 🙂'), 'technical spelling and symbols preserved');
  check(JSON.stringify(records) === original, 'original quotations stay byte for byte unchanged');
  const fullTitle = records.find(row => row.id === 'quote:zp-yongshen').title;
  check(search.search(normalize(fullTitle))[0]?.item.id === 'quote:zp-yongshen', 'whole title keeps punctuation and word boundaries');
  check(fulltext.engineTextGaps().length === 0, 'engine citation text coverage');
  const allCitations = fulltext.allLibraryCitations();
  const report = { checks, termCount: Object.keys(dict).length, cardCount: cards.length, classicCount: classics.CLASSICS.length,
    totalCitationCount: allCitations.length, invalidReferences, engineSpecificCards, queries, rawTraditional, normalizedTraditional,
    scan, special, citationNote: 'Only local reference resolution; external source texts and prediction validity are not certified.' };
  return { report, records };
}

async function main() {
  const modules = {};
  let fetchCalls = 0;
  const originalFetch = globalThis.fetch;
  globalThis.fetch = () => { fetchCalls++; throw Error('Network disabled in knowledge probe'); };
  let node;
  try {
    for (const [key, relative] of Object.entries(entries)) modules[key] = await import(pathToFileURL(path.join(vendor, relative)).href);
    node = characterize(modules);
    assert.equal(fetchCalls, 0);
  } finally { globalThis.fetch = originalFetch; }
  fs.writeFileSync(path.join(results, 'node.json'), JSON.stringify(node, null, 2) + '\n');
  const browser = await chromium.launch({ channel: 'msedge', headless: true });
  const reports = [];
  const html = `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>离线八字术语与引文候选</title>
<style>:root{color-scheme:light dark;--bg:#f6f7fb;--fg:#192430;--card:#fff;--line:#b5c5d8;--accent:#234f85}@media(prefers-color-scheme:dark){:root{--bg:#111924;--fg:#edf3fb;--card:#1c2837;--line:#53677d;--accent:#bad5ff}}*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.65 system-ui}main{max-width:1000px;margin:auto;padding:16px}h1{font-size:1.4em}h2{font-size:1.1em}input,button{font:inherit;min-height:44px;background:var(--card);color:inherit;border:1px solid var(--line);border-radius:8px;padding:8px;width:100%}label{display:block}section{background:var(--card);border:1px solid var(--line);border-radius:12px;padding:16px;margin:16px 0;overflow-wrap:anywhere}button{margin:4px 0;text-align:left;cursor:pointer}blockquote{margin:8px 0;padding:8px 12px;border-inline-start:3px solid var(--accent)}a{color:var(--accent);overflow-wrap:anywhere}#matches{display:grid;gap:4px;grid-template-columns:repeat(auto-fit,minmax(min(100%,15em),1fr))}summary{min-height:44px;cursor:pointer}button:focus-visible,input:focus-visible{outline:2px solid var(--accent);outline-offset:2px}</style>
<main><h1>八字资料 · 离线候选验证</h1><p>原库术语、知识卡与古籍摘句；检索与说明不会重新计算四柱。</p><label for="query">术语检索（支持简繁与别名）</label><input id="query" value="納音"><p id="stats" role="status"></p><div id="matches"></div><section id="reading"></section><section><details><summary>传统规则的异说示例</summary><div id="variant"></div></details></section></main></html>`;
  try {
    for (const theme of ['light', 'dark']) for (const width of [320, 412, 1000]) {
      const context = await browser.newContext({ colorScheme: theme, viewport: { width, height: 1100 }, hasTouch: width < 500, isMobile: width < 500 });
      const external = [], errors = [], requests = [];
      await context.route('**/*', route => {
        const u = new URL(route.request().url());
        if (u.origin !== 'https://bazi-knowledge.local') { external.push(u.href); return route.abort(); }
        if (u.pathname === '/') return route.fulfill({ contentType: 'text/html', body: html });
        const file = path.resolve(vendor, decodeURIComponent(u.pathname).slice(1));
        if (!file.startsWith(vendor + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) return route.fulfill({ status: 404, body: 'missing' });
        requests.push(u.pathname);
        return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(file) });
      });
      await context.setOffline(true);
      const page = await context.newPage(); page.on('pageerror', e => errors.push(e.message));
      try {
        await page.goto('https://bazi-knowledge.local/');
        const actual = await page.evaluate(async ({ entries, source }) => {
          const modules = {};
          for (const [key, relative] of Object.entries(entries)) modules[key] = await import('/' + relative);
          const probe = (0, eval)('(' + source + ')')(modules);
          const convert = modules.opencc.Converter({ from: 'tw', to: 'cn' });
          const normalize = text => convert(String(text).normalize('NFKC'));
          const rows = probe.records.map(row => ({ ...row, titleNorm: normalize(row.title), aliasNorm: row.aliases.map(normalize), textNorm: normalize(row.text) }));
          const search = new modules.fuse.default(rows, { keys: [{ name: 'titleNorm', weight: 4 }, { name: 'aliasNorm', weight: 2 }, 'textNorm'], ignoreLocation: true, threshold: 0.25 });
          const add = (tag, text, host) => { const n = document.createElement(tag); n.textContent = text; host.append(n); return n; };
          const show = row => {
            const host = document.querySelector('#reading'); host.replaceChildren(); host.dataset.selected = row.id;
            add('h2', row.title, host); if (row.status) add('p', row.status, host); add(row.kind === 'quote' ? 'blockquote' : 'p', row.text, host);
            if (row.note) add('p', row.note, host);
            for (const ref of row.refs) {
              const quote = add('details', '', host); add('summary', (ref.bookName || ref.book) + ' · ' + ref.chapter, quote);
              if (ref.quote) add('blockquote', ref.quote, quote);
              if (ref.url && new URL(ref.url).protocol === 'https:') { const a = add('a', '查看原文出处', quote); a.href = ref.url; a.target = '_blank'; a.rel = 'noopener noreferrer'; }
            }
          };
          const update = () => {
            const base = normalize(document.querySelector('#query').value);
            const query = modules.terms.termTier('bazi', base) ? modules.terms.synonymKey('bazi', base) : base;
            const found = search.search(query, { limit: 5 }).map(hit => hit.item), host = document.querySelector('#matches'); host.replaceChildren();
            document.querySelector('#stats').textContent = `本次 ${found.length} 项；完整术语 ${probe.report.termCount} 项，八字知识卡 ${probe.report.cardCount} 项。`;
            for (const row of found) add('button', row.title, host).addEventListener('click', () => show(row));
            if (found.length) show(found[0]); else { document.querySelector('#reading').replaceChildren(); document.querySelector('#reading').dataset.selected = ''; }
          };
          document.querySelector('#query').addEventListener('input', update); update();
          const variant = probe.records.find(row => row.id === 'card:bazi-dayun-jiaoqi');
          add('p', variant.status, document.querySelector('#variant')); add('p', variant.text, document.querySelector('#variant')); add('p', variant.note, document.querySelector('#variant'));
          window.probeRecords = probe.records;
          return probe.report;
        }, { entries, source: characterize.toString() });
        assert.deepEqual(actual, node.report);
        for (const row of node.report.queries) {
          await page.locator('#query').fill(row.query);
          assert.equal(await page.locator('#reading').getAttribute('data-selected'), row.first);
          await page.locator('#matches button').first().click();
        }
        await page.locator('#query').fill('zzzzzzzzzzzzzzzz'); assert.equal(await page.locator('#matches button').count(), 0);
        await page.locator('#query').fill('八字用神');
        const firstQuote = await page.evaluate(() => window.probeRecords.find(row => row.id === 'quote:zp-yongshen'));
        // Exercise a real original quote, rather than substituting a screenshot-only text fixture.
        await page.locator('#query').fill(firstQuote.title);
        assert.equal(await page.locator('#reading').getAttribute('data-selected'), firstQuote.id);
        assert.equal(await page.locator('#reading > blockquote').innerText(), firstQuote.text);
        await page.locator('#reading summary').first().click();
        assert.equal(await page.locator('#reading a').getAttribute('href'), firstQuote.refs[0].url);
        await page.getByText('传统规则的异说示例', { exact: true }).click();
        assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1));
        await page.evaluate(() => document.body.style.fontSize = '22.4px');
        assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1));
        await page.evaluate(() => document.body.style.fontSize = '16px');
        if (width === 412) await page.screenshot({ path: path.join(results, `knowledge-${theme}-412.png`), fullPage: true });
        assert.deepEqual(errors, []); assert.deepEqual(external, []);
        reports.push({ theme, width, libraryChecks: actual.checks, requests: requests.length, external, errors });
      } finally { await context.close(); }
    }
    fs.writeFileSync(path.join(results, 'browser.json'), JSON.stringify({ browser: browser.version(), contexts: reports.length, reports }, null, 2) + '\n');
  } finally { await browser.close(); }
  console.log(JSON.stringify({ ...node.report, browserContexts: reports.length, fetchCalls }));
}
main().catch(error => { console.error(error); process.exitCode = 1; });
