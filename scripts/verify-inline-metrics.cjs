// Real production KaTeX/mhchem and Ruby line boxes, with all external requests blocked.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/inline-metrics');
let chromium;try{({chromium}=require('playwright'));}catch(e){if(e.code!=='MODULE_NOT_FOUND')throw e;({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));}
(async()=>{const browser=await chromium.launch({channel:'msedge',headless:true}),results=[];
try{for(const name of fs.readdirSync(dir).filter(n=>n.endsWith('.html')))for(const width of [320,412]){
 const page=await browser.newPage({viewport:{width,height:1000}}),remote=[],errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',route=>{const u=new URL(route.request().url());if(u.host!=='rikkahub.local'){remote.push(u.href);return route.abort();}
  if(u.pathname==='/')return route.fulfill({path:path.join(dir,name),contentType:'text/html'});
  const file=path.resolve(root,'app/src/main','.'+u.pathname);
  if(!file.startsWith(path.join(root,'app/src/main/assets')+path.sep)||!fs.existsSync(file))return route.fulfill({status:404,body:'missing'});
  return route.fulfill({path:file,contentType:file.endsWith('.js')?'text/javascript':file.endsWith('.css')?'text/css':file.endsWith('.woff2')?'font/woff2':'text/plain'});
 });
 await page.goto('https://rikkahub.local/');await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
 await page.locator('body').evaluate(n=>n.style.backgroundColor='var(--bg)');
 assert.deepEqual(remote,[],name);assert.deepEqual(errors,[],name);assert.equal(await page.locator('.math-error').count(),0,name);
 const cases=await page.locator('.prose-paragraph').evaluateAll(nodes=>nodes.map(p=>{
  const before=p.querySelector('.probe-before').getBoundingClientRect(),after=p.querySelector('.probe-after').getBoundingClientRect();
  const targets=[...p.querySelectorAll('rt')].map(n=>n.getBoundingClientRect());
  for(const math of p.querySelectorAll('.katex-html')){
   targets.push(...[...math.querySelectorAll('svg')].map(n=>n.getBoundingClientRect()));
   const walker=document.createTreeWalker(math,NodeFilter.SHOW_TEXT);let text;
   while(text=walker.nextNode())if(text.textContent.trim()){
    const range=document.createRange();range.selectNodeContents(text);targets.push(...range.getClientRects());
   }
  }
  return {text:p.textContent,targetCount:targets.length,above:Math.min(...targets.map(r=>r.top))-before.bottom,
   below:after.top-Math.max(...targets.map(r=>r.bottom)),height:p.getBoundingClientRect().height};
 }));
 assert.equal(cases.length,7,name);
 for(const c of cases){assert.ok(c.targetCount>0,`${name}: fixture did not render`);assert.ok(c.above>=1,`${name}/${width}: insufficient clearance above: ${JSON.stringify(c)}`);assert.ok(c.below>=1,`${name}/${width}: insufficient clearance below: ${JSON.stringify(c)}`);}
 // Re-typesetting on a settled page must not nest Ruby wrappers or inflate spacing.
 const previous=await page.locator('#academic').evaluate(n=>n.getBoundingClientRect().height);
 await page.evaluate(async()=>{document.querySelectorAll('.prose-math').forEach(n=>{n.textContent=n.querySelector('annotation').textContent;});await window.rikkaTypesetAcademic(document.getElementById('academic'));});
 assert.equal(await page.locator('.prose-ruby .prose-ruby').count(),0);
 assert.ok(Math.abs(await page.locator('#academic').evaluate(n=>n.getBoundingClientRect().height)-previous)<1);
 if(name==='metrics-dark-32.html'&&width===320)await page.screenshot({path:path.join(dir,'dark-large.png'),fullPage:true});
 results.push({name,width,cases});await page.close();
}}finally{await browser.close();}
fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify(results,null,2));
console.log(JSON.stringify({pages:results.length,collisionChecks:results.length*7,externalRequests:0,output:dir}));
})().catch(e=>{console.error(e);process.exitCode=1;});
