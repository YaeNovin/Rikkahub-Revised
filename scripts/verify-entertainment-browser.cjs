// Real browser QA of original native SVG/UI and plain calculator outputs.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const {chromium}=require('playwright');
const root=path.resolve(__dirname,'..'),out=path.join(root,'build/entertainment-eval-20261203'),source=path.join(root,'scripts/entertainment-probe');
for(const name of ['demo.html','demo.js','fixtures.cjs'])fs.copyFileSync(path.join(source,name),path.join(out,name));
const trace=path.join(out,'tracery');fs.mkdirSync(trace,{recursive:true});
for(const name of ['tracery-grammar-2.8.4.js','galaxykate-Apache-2.0.txt'])fs.copyFileSync(path.join(root,'app/src/main/assets/html/renderers/tracery-v1',name),path.join(trace,name));
const reports=[],artifacts=path.join(out,'screenshots');fs.mkdirSync(artifacts,{recursive:true});
async function main(){
 const browser=await chromium.launch({channel:'msedge',headless:true});
 try{for(const colorScheme of ['light','dark'])for(const width of [320,412,1100]){
  const context=await browser.newContext({viewport:{width,height:1000},colorScheme,hasTouch:width<500,isMobile:width<500});
  const external=[],errors=[],requests=[];
  await context.route('**/*',route=>{
   const u=new URL(route.request().url());if(u.origin!=='https://entertainment.local'){external.push(u.href);return route.abort();}
   const relative=decodeURIComponent(u.pathname==='/'?'/demo.html':u.pathname).slice(1),file=path.resolve(out,relative);
   if(!file.startsWith(out+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile())return route.fulfill({status:404,body:'missing: '+relative});
   requests.push(relative);const type={'.html':'text/html','.js':'text/javascript','.cjs':'text/javascript','.css':'text/css','.json':'application/json','.svg':'image/svg+xml','.woff2':'font/woff2'}[path.extname(file)]||'application/octet-stream';
   return route.fulfill({contentType:type,body:fs.readFileSync(file)});
  });
  await context.setOffline(true);
  const page=await context.newPage();page.on('pageerror',error=>errors.push(error.message));
  await page.goto('https://entertainment.local/');await page.waitForFunction(()=>window.probe?.ready||window.probeError,{timeout:20000});
  assert(!await page.evaluate(()=>window.probeError),await page.evaluate(()=>window.probeError));
  const row={width,colorScheme,checks:[],charts:[],external,errors};
  const assertPage=async()=>assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Page overflow');
  for(const mode of ['natal','explicit-aspects','aspect-diagnostic','transit','cluster']){
   await page.locator('#chart-mode').selectOption(mode);const stats=await page.locator('#astro-paper svg').evaluate(svg=>({nodes:svg.querySelectorAll('*').length,width:svg.getBoundingClientRect().width,invalid:/NaN|Infinity/.test(svg.outerHTML)}));
   assert(stats.nodes>50);assert(!stats.invalid);row.charts.push({mode,...stats,...await page.evaluate(()=>window.probe.lastChart)});
   if(mode==='natal'){
    const live=await page.evaluate(()=>window.probe.lastChart.summary),expected=await page.evaluate(()=>window.probe.records.samples.natal.summary);
    for(const key of ['sun','moon','ascendant'])assert.equal(live[key],expected[key]);row.checks.push('browser-native-calculation-matches-node');
   }
   if(mode==='explicit-aspects'){
    const live=await page.evaluate(()=>window.probe.lastChart);assert(live.calculatedAspectCount>0);assert(live.drawnAspectLines>0);row.checks.push('native-explicit-aspect-results-draw-lines');
   }
   if(mode==='aspect-diagnostic'){
    const live=await page.evaluate(()=>window.probe.lastChart);assert(live.visibleAspectLines>0);row.checks.push('known-angle-native-aspects-are-visibly-drawn');
   }
   await assertPage();await page.locator('#astro').screenshot({path:path.join(artifacts,`astro-${mode}-${colorScheme}-${width}.png`)});
  }
  await page.locator('#native-size').check();assert.equal(await page.locator('#astro-paper svg').getAttribute('width'),'800');await assertPage();await page.locator('#native-size').uncheck();row.checks.push('native-800px-contained-in-local-scroll');
  await page.getByRole('tab',{name:'八字排盘',exact:true}).click();
  for(const id of ['official-1986','lichun-before','lichun-after','zi-start','invalid-date'])for(const sect of ['1','2']){
   await page.locator('#calendar-case').selectOption(id);await page.locator('#sect').selectOption(sect);
   const result=await page.evaluate(()=>window.probe.lastCalendar);
   if(id!=='invalid-date')assert.deepEqual(result.tyme.pillars,result.native.pillars);
   else {assert(result.tyme.error);assert(!result.native.error);}
  }
  await page.locator('#calendar-case').selectOption('zi-start');await assertPage();await page.locator('#bazi').screenshot({path:path.join(artifacts,`bazi-${colorScheme}-${width}.png`)});row.checks.push('calendar-fixtures-and-native-rejection-difference');
  await page.getByRole('tab',{name:'每日趣味卡',exact:true}).click();await page.locator('#generate').click();const text=await page.locator('#daily-native').innerText();
  await page.locator('#generate').click();assert.equal(await page.locator('#daily-native').innerText(),text);
  assert.equal(text,await page.evaluate(()=>window.probe.records.samples.daily.find(x=>x.sign==='双子座').text));
  await page.locator('#daily').screenshot({path:path.join(artifacts,`daily-${colorScheme}-${width}.png`)});row.checks.push('raw-Tracery-text-reproduces-across-runtimes');
  await page.getByRole('tab',{name:'趣味问答',exact:true}).click();
  await page.getByText('穿过未知森林的小径',{exact:true}).click();await page.getByText('一张没有终点的地图',{exact:true}).click();
  await page.getByRole('textbox',{name:'给发现的小地方起个名字'}).fill('云港');
  await page.getByRole('button',{name:'下一页',exact:true}).click();
  await page.locator('#quiz').screenshot({path:path.join(artifacts,`quiz-rating-${colorScheme}-${width}.png`)});
  const ratingDropdown=page.getByRole('combobox');
  if(await ratingDropdown.count()){
   row.ratingControl='native-dropdown';await ratingDropdown.click();await page.getByRole('option',{name:'4',exact:true}).click();
  }else{
   row.ratingControl='native-radio';await page.locator('#quiz').getByText('4',{exact:true}).click();
  }
  await page.locator('#quiz').screenshot({path:path.join(artifacts,`quiz-${colorScheme}-${width}.png`)});
  await page.getByRole('button',{name:'查看结果',exact:true}).click();await page.waitForFunction(()=>window.probe.surveyResult);
  assert.equal(await page.evaluate(()=>window.probe.surveyResult.exploration),8);await assertPage();
  await page.locator('#quiz').screenshot({path:path.join(artifacts,`quiz-result-${colorScheme}-${width}.png`)});row.checks.push('native-SurveyJS-input-branching-pagination-scoring');
  await page.getByRole('tab',{name:'每日趣味卡',exact:true}).click();await page.evaluate(()=>document.body.style.fontSize='27.2px');await assertPage();
  assert.equal(await page.locator('#daily-native').innerText(),text);await page.locator('#daily').screenshot({path:path.join(artifacts,`daily-large-${colorScheme}-${width}.png`)});row.checks.push('large-plain-text-no-regeneration');
  const selected=await page.locator('#daily-native').evaluate(node=>{const r=document.createRange();r.selectNodeContents(node);const s=getSelection();s.removeAllRanges();s.addRange(r);const text=s.toString();s.removeAllRanges();return text;});assert.equal(selected,text);row.checks.push('plain-text-selectable');
  await page.evaluate(()=>window.scrollTo(0,document.body.scrollHeight));await page.evaluate(()=>window.scrollTo(0,0));assert.equal(await page.locator('#daily-native').innerText(),text);
  assert.deepEqual(external,[]);assert.deepEqual(errors,[]);row.checks.push('offline-no-external-requests-or-script-errors');row.requests=requests.length;row.resources=[...new Set(requests)];reports.push(row);
  console.log(JSON.stringify({width,colorScheme,checks:row.checks.length,ratingControl:row.ratingControl}));
  await context.close();
 }}finally{await browser.close();}
 fs.writeFileSync(path.join(out,'browser-results.json'),JSON.stringify({contexts:reports.length,checks:reports.reduce((n,x)=>n+x.checks.length,0),reports},null,2)+'\n');
 console.log(JSON.stringify({contexts:reports.length,checks:reports.reduce((n,x)=>n+x.checks.length,0),screenshots:fs.readdirSync(artifacts).length,external:reports.flatMap(x=>x.external),errors:reports.flatMap(x=>x.errors)}));
}
main().catch(error=>{console.error(error);process.exit(1);});
