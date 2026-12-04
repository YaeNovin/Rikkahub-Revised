const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),{chromium}=require('playwright');
const root=path.resolve(__dirname,'..'),out=path.join(root,'build/entertainment-aux-20261203'),base=path.join(root,'build/entertainment-eval-20261203'),gallery=path.join(base,'auxiliary'),source=path.join(root,'scripts/entertainment-probe');
fs.mkdirSync(path.join(gallery,'vendor'),{recursive:true});
for(const name of ['auxiliary.cjs','auxiliary-demo.js','auxiliary-references.json'])fs.copyFileSync(path.join(source,name),path.join(gallery,name));
fs.copyFileSync(path.join(source,'auxiliary.html'),path.join(gallery,'index.html'));
for(const name of ['reference-data.json','results.json','jvm-results.json'])fs.copyFileSync(path.join(out,name),path.join(gallery,name));
fs.copyFileSync(path.join(out,'node_modules/@js-temporal/polyfill/dist/index.umd.js'),path.join(gallery,'vendor/temporal.umd.js'));
const shots=path.join(out,'screenshots');fs.mkdirSync(shots,{recursive:true});const reports=[];
async function main(){const browser=await chromium.launch({channel:'msedge',headless:true});try{
 for(const theme of ['light','dark'])for(const width of [320,1100]){
  const context=await browser.newContext({viewport:{width,height:1100},colorScheme:theme,isMobile:width<500,hasTouch:width<500}),external=[],errors=[];
  await context.route('**/*',route=>{const u=new URL(route.request().url());if(u.origin!=='https://auxiliary.local'){external.push(u.href);return route.abort();}
   let file=u.pathname.startsWith('/node_modules/')?path.resolve(base,decodeURIComponent(u.pathname.slice(1))):path.resolve(gallery,decodeURIComponent(u.pathname==='/auxiliary/'?'/index.html':u.pathname.slice('/auxiliary'.length)).slice(1));
   if(!(file.startsWith(gallery+path.sep)||file.startsWith(path.join(base,'node_modules')+path.sep))||!fs.existsSync(file))return route.fulfill({status:404,body:'missing'});
   const type={'.html':'text/html','.js':'text/javascript','.cjs':'text/javascript','.json':'application/json','.css':'text/css'}[path.extname(file)]||'application/octet-stream';return route.fulfill({contentType:type,body:fs.readFileSync(file)});
  });await context.setOffline(true);const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));
  await page.goto('https://auxiliary.local/auxiliary/');await page.waitForFunction(()=>window.auxProbe?.ready||window.auxProbeError);assert(!await page.evaluate(()=>window.auxProbeError));
  const row={theme,width,checks:[],external,errors};const noOverflow=async()=>assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
  assert.deepEqual(await page.evaluate(()=>window.auxProbe.calendar),{reference:[2023,-2,1],lunar:[2023,-2,1],tyme:[2023,-2,1]});row.checks.push('reference-leap-month-displayed');
  await page.locator('#date').fill('2024-02-10');await page.locator('#date').dispatchEvent('change');assert.deepEqual(await page.evaluate(()=>window.auxProbe.calendar.reference),[2024,1,1]);await noOverflow();await page.screenshot({path:path.join(shots,`calendar-${theme}-${width}.png`)});row.checks.push('independent-new-year-date');
  await page.getByRole('tab',{name:'时区对照',exact:true}).click();await page.locator('#time-case').selectOption('new-york-gap');assert.equal(await page.evaluate(()=>window.auxProbe.time.actual.error),'RangeError');
  await page.locator('#time-case').selectOption('new-york-overlap');await page.locator('#policy').selectOption('earlier');const earlier=await page.evaluate(()=>window.auxProbe.time.actual.instant);await page.locator('#policy').selectOption('later');const later=await page.evaluate(()=>window.auxProbe.time.actual.instant);assert.equal(Date.parse(later)-Date.parse(earlier),3600000);row.checks.push('visible-gap-and-overlap-policies');
  await page.locator('#time-case').selectOption('cuba');row.cuba=await page.evaluate(()=>window.auxProbe.time);await noOverflow();await page.screenshot({path:path.join(shots,`timezone-${theme}-${width}.png`)});
  await page.getByRole('tab',{name:'星座符号',exact:true}).click();assert.equal(await page.locator('#symbol-grid .symbol').count(),12);assert((await page.locator('#symbol-grid').innerText()).includes('U+2648'));await noOverflow();await page.screenshot({path:path.join(shots,`symbols-${theme}-${width}.png`)});row.checks.push('twelve-text-presentation-symbols');
  await page.getByRole('tab',{name:'趣味语料',exact:true}).click();const before=await page.evaluate(()=>window.auxProbe.cards);await page.locator('#draw').click();assert.deepEqual(await page.evaluate(()=>window.auxProbe.cards),before);assert.equal(new Set(before).size,3);await noOverflow();await page.screenshot({path:path.join(shots,`corpus-${theme}-${width}.png`)});row.checks.push('source-backed-three-card-draw');
  await page.getByRole('tab',{name:'原题库与评分',exact:true}).click();await page.locator('#synthetic').click();await page.locator('#survey-host').getByText('5 · Very Accurate',{exact:true}).first().click();
  await page.waitForFunction(()=>document.querySelector('#survey-host input[type="radio"][value="5"]')?.checked===true);
  await page.locator('#survey-host').evaluate(node=>node.scrollIntoView({block:'start'}));
  await noOverflow();await page.screenshot({path:path.join(shots,`ipip-items-${theme}-${width}.png`),animations:'disabled'});
  for(let i=0;i<4;i++)await page.getByRole('button',{name:'Next',exact:true}).click();await page.getByRole('button',{name:'Show raw sums',exact:true}).click();await page.waitForFunction(()=>window.auxProbe.scores);assert.deepEqual(await page.evaluate(()=>window.auxProbe.scores),[32,30,30,30,30]);await noOverflow();await page.screenshot({path:path.join(shots,`ipip-result-${theme}-${width}.png`)});row.checks.push('50-original-items-and-native-reverse-scores');
  await page.getByRole('tab',{name:'历法与干支',exact:true}).click();await page.getByText('60 干支原生索引',{exact:true}).click();assert.equal(await page.locator('#cycle span').count(),60);await page.getByText('古籍术语摘录与出处',{exact:true}).click();assert((await page.locator('#classical').innerText()).includes('甲，丙，戊，庚，壬，为阳'));await page.evaluate(()=>document.body.style.fontSize='27.2px');await noOverflow();row.checks.push('60-cycle-classical-quotes-and-large-text');
  assert.equal(await page.locator('img').count(),0);assert.deepEqual(external,[]);assert.deepEqual(errors,[]);row.checks.push('source-links-never-requested-during-offline-render');reports.push(row);console.log(JSON.stringify({theme,width,checks:row.checks.length,cuba:row.cuba.actual}));await context.close();
 }
}finally{await browser.close();}
const report={contexts:reports.length,checks:reports.reduce((n,r)=>n+r.checks.length,0),browser:browser.version(),reports};fs.writeFileSync(path.join(out,'browser-results.json'),JSON.stringify(report,null,2)+'\n');console.log(JSON.stringify({contexts:report.contexts,checks:report.checks,screenshots:fs.readdirSync(shots).length}));}
main().catch(e=>{console.error(e);process.exit(1);});
