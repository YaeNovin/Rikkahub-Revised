// Offline real module workers, production Tracery worker, and selectable prose.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),{createHash}=require('node:crypto');
const root=path.resolve(__dirname,'..'),out=path.join(root,'build/text-generators-20261203'),probe=path.join(root,'scripts/text-generator-probe');
const assets=path.join(root,'app/src/main/assets');
const {chromium}=require('playwright');
const expected=JSON.parse(fs.readFileSync(path.join(out,'node-results.json'),'utf8'));
const moduleNames=['core','language','fantasy','grammar','markov'];
const reports=[],served=new Map();
async function main(){
 const browser=await chromium.launch({channel:'msedge',headless:true});
 try{for(const colorScheme of ['light','dark'])for(const width of [320,412])for(const fontSize of [17,27.2]){
  const context=await browser.newContext({viewport:{width,height:1000},colorScheme,isMobile:true,hasTouch:true}),external=[],errors=[],opened=[],closed=[];
  let stallForCancellation=false;
  await context.route('**/*',route=>{
   const url=new URL(route.request().url());if(url.origin!=='https://rikkahub.local'){external.push(url.href);return route.abort();}
   if(stallForCancellation&&url.pathname==='/probe/browser-worker.mjs')return route.fulfill({contentType:'text/javascript',body:'onmessage=()=>{console.log("text-probe-stalled");while(true){}};'});
   let base,relative;
   if(url.pathname==='/'){base=probe;relative='demo.html';}
   else if(url.pathname.startsWith('/probe/')){base=probe;relative=decodeURIComponent(url.pathname.slice(7));}
   else if(url.pathname.startsWith('/vendor/')){base=out;relative=decodeURIComponent(url.pathname.slice(8));}
   else if(url.pathname.startsWith('/assets/')){base=assets;relative=decodeURIComponent(url.pathname.slice(8));}
   else return route.fulfill({status:404,body:'not found'});
   const file=path.resolve(base,relative);
   if(!file.startsWith(base+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile())return route.fulfill({status:404,body:'missing'});
   const ext=path.extname(file),isScript=['.js','.mjs','.cjs'].includes(ext),body=fs.readFileSync(file);
   served.set(file,{file:path.relative(root,file).replaceAll('\\','/'),bytes:body.length,sha256:createHash('sha256').update(body).digest('hex')});
   // Browsers have no npm resolver in module workers. Resolve only the fixed
   // dependency names to their staged ESM entrypoints; upstream logic is intact.
   let content=body;if(isScript)content=body.toString('utf8').replace(/(["'])(@lexiconlang\/(?:core|language|fantasy|grammar|markov))\1/g,(_,quote,name)=>`${quote}/vendor/node_modules/${name}/dist/index.js${quote}`);
   return route.fulfill({body:content,contentType:isScript?'text/javascript; charset=utf-8':ext==='.html'?'text/html; charset=utf-8':'application/octet-stream'});
  });
  await context.setOffline(true);const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));
  page.on('worker',worker=>{opened.push(worker);worker.on('close',()=>closed.push(worker));});
  try{
   await page.goto('https://rikkahub.local/');await page.waitForFunction(()=>!!window.probe);
   await page.locator('body').evaluate((n,size)=>n.style.fontSize=size+'px',fontSize);
   const sampleResults=[],durations=[];
   for(const engine of ['langgen','lexicon','tracery']){
    const req={engine,seed:'世界观.一号',count:6};
    const measured=await page.evaluate(async request=>{const start=performance.now();const result=await window.probe.run(request);return {result,wallMs:performance.now()-start};},req);
    const result=measured.result;assert.deepEqual(result.items,expected.samples[engine].items);
    const again=await page.evaluate(request=>window.probe.run(request),req);assert.deepEqual(again.items,result.items);
    await page.evaluate(result=>window.probe.display(result),result);sampleResults.push(result);durations.push({engine,workerGenerationMs:result.elapsedMs,workerAndImportMs:measured.wallMs});
   }
   assert.equal(await page.locator('#results pre,#results code').count(),0);
   assert.equal(await page.locator('#results .output > p').count(),24); // 18 results + 6 gloss lines
   const literal=expected.samples.literal;await page.evaluate(result=>window.probe.display(result),literal);
   assert.equal(await page.locator('#results img,#results a,#results script,#results iframe').count(),0);
   assert.equal(await page.locator('#results .output').last().innerText(),literal.text);
   const copy=await page.locator('#results').evaluate(n=>{
    const range=document.createRange();range.selectNodeContents(n);const selection=getSelection();selection.removeAllRanges();selection.addRange(range);const value=selection.toString();selection.removeAllRanges();return value;
   });assert(copy.includes(sampleResults[0].items[0].text)&&copy.includes(sampleResults[2].items[0].text));
   const before=await page.locator('#results').innerText();await page.evaluate(()=>window.scrollTo(0,document.body.scrollHeight));await page.evaluate(()=>window.scrollTo(0,0));
   assert.equal(await page.locator('#results').innerText(),before,'Scrolling must not regenerate output');
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Prose must wrap at mobile widths');
   const invalid=await page.evaluate(async()=>{try{await window.probe.run({engine:'langgen',seed:'x',count:10000});return 'accepted'}catch(e){return e.code}});assert.equal(invalid,'invalid_count');
   const cancelled=await page.evaluate(async()=>{
    const pending=window.probe.run({engine:'lexicon',seed:'cancel',count:8}).then(()=>false,e=>e.code==='cancelled');
    document.getElementById('cancel').click();return pending;
   });assert(cancelled);
   let runningWorkerCancellationMs=null;
   if(colorScheme==='light'&&width===320&&fontSize===17){
    stallForCancellation=true;
    const started=page.waitForEvent('console',{predicate:message=>message.text()==='text-probe-stalled',timeout:10000});
    await page.evaluate(()=>{window.__runningCancel=window.probe.run({engine:'langgen',seed:'busy',count:1}).then(()=>false,e=>e.code==='cancelled');});
    await started;
    const begin=performance.now();await page.getByRole('button',{name:'停止',exact:true}).click();
    assert(await page.evaluate(()=>window.__runningCancel));runningWorkerCancellationMs=performance.now()-begin;assert(runningWorkerCancellationMs<1500);
    stallForCancellation=false;
   }
   // Real UI uses the same worker path and can reproduce without code fences.
   await page.locator('#engine').selectOption('langgen');await page.getByRole('button',{name:'生成文字',exact:true}).click();await page.waitForFunction(()=>document.getElementById('status').textContent==='已生成');
   const uiText=await page.locator('#results').innerText();await page.getByRole('button',{name:'复现',exact:true}).click();await page.waitForFunction(()=>document.getElementById('status').textContent==='已生成');assert.equal(await page.locator('#results').innerText(),uiText);
   await page.evaluate(results=>{window.probe.clear();results.forEach(window.probe.display);},sampleResults);
   if(width===412&&fontSize===27.2)await page.screenshot({path:path.join(out,`prose-${colorScheme}-large.png`),fullPage:true});
   const closeDeadline=performance.now()+3000;
   while(closed.length!==opened.length&&performance.now()<closeDeadline)await page.waitForTimeout(25);
   assert.equal(closed.length,opened.length,'Workers must terminate after completion/cancel: '+opened.filter(w=>!closed.includes(w)).map(w=>w.url()).join(','));
   assert.deepEqual(errors,[]);assert.deepEqual(external,[]);
   reports.push({colorScheme,width,fontSize,crossRuntimeComparisons:6,workersOpened:opened.length,workersClosed:closed.length,externalRequests:0,copySelection:true,scrollStable:true,cancellation:true,runningWorkerCancellationMs,durations});
  }catch(error){console.error({colorScheme,width,fontSize,errors,external,served:[...served.keys()].slice(-6)});throw error;}finally{await context.close();}
 }}finally{await browser.close();}
 fs.writeFileSync(path.join(out,'browser-results.json'),JSON.stringify({pages:reports.length,reports,externalRequests:0,moduleResolution:'fixed package imports resolved to same-origin staged ESM; upstream algorithms unchanged',served:[...served.values()]},null,2)+'\n');
 console.log(JSON.stringify({pages:reports.length,nodeBrowserComparisons:reports.reduce((n,r)=>n+r.crossRuntimeComparisons,0),workersClosed:reports.reduce((n,r)=>n+r.workersClosed,0),externalRequests:0}));
}
main().catch(e=>{console.error(e);process.exitCode=1;});
