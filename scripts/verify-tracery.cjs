// Production Kotlin HTML + the real pinned Tracery Worker. Browser stays offline.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/tracery-renderers'),assets=path.join(root,'app/src/main/assets');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
async function main(){
 const browser=await chromium.launch({channel:'msedge',headless:true}),results=[];
 async function scenario(name,width,fault=''){
  const context=await browser.newContext({viewport:{width,height:820},isMobile:true,hasTouch:true}),remote=[],errors=[],opened=[],closed=[];
  // Test the copy payload without overwriting the user's system clipboard.
  await context.addInitScript(()=>Object.defineProperty(navigator,'clipboard',{configurable:true,value:{writeText:async text=>{window.__copiedTracery=text;}}}));
  if(fault==='unsupported')await context.addInitScript(()=>{window.Worker=function(){throw new Error('fixture unsupported');};});
  await context.route('**/*',route=>{const url=new URL(route.request().url());
   if(url.origin!=='https://rikkahub.local'){remote.push(url.href);return route.abort();}
   if(fault.startsWith('stall')&&url.pathname.endsWith('/tracery-worker-v1.js'))return route.fulfill({contentType:'text/javascript',body:'onmessage=function(){};'});
   if(fault==='missing-library'&&url.pathname.endsWith('/tracery-grammar-2.8.4.js'))return route.fulfill({status:404,body:'fixture missing'});
   const file=url.pathname==='/'?path.join(dir,name):url.pathname.startsWith('/assets/')?path.resolve(assets,decodeURIComponent(url.pathname.slice(8))):null;
   if(!file||url.pathname!=='/'&&!file.startsWith(assets+path.sep))return route.fulfill({status:403,body:'blocked'});
   const type={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.css':'text/css; charset=utf-8'}[path.extname(file)]||'application/octet-stream';
   return fs.existsSync(file)?route.fulfill({path:file,contentType:type}):route.fulfill({status:404,body:'missing'});
  });
  await context.setOffline(true);const page=await context.newPage();
  page.on('pageerror',error=>errors.push(error.message));page.on('worker',worker=>{opened.push(worker);worker.on('close',()=>closed.push(worker));});
  try{
   await page.goto('https://rikkahub.local/');
   assert.equal(await page.locator('.tracery-controls').isVisible(),name==='fullscreen.html');
   // Exercise buttons in the same fullscreen mode used by production preparation.
   await page.evaluate(()=>document.body.setAttribute('data-tracery-fullscreen',''));
   if(fault==='stall-stop'||fault==='stall-hide'){
    await page.waitForFunction(()=>document.querySelector('.tracery-controls button:nth-child(3)')?.disabled===false);
    if(fault==='stall-stop'){await page.getByRole('button',{name:'停止',exact:true}).click();}
    else{await page.evaluate(()=>window.dispatchEvent(new Event('pagehide')));}
   }
   if(fault!=='stall-hide')await page.waitForFunction(()=>['ready','error'].includes(window.__rikkaRenderStatus));
   const state=await page.locator('#renderer').evaluate(n=>({page:window.__rikkaRenderStatus,status:n.dataset.status,seed:n.dataset.seed}));
   if(name.startsWith('invalid')){assert.equal(state.page,'error');assert(await page.locator('#render-error').isVisible());assert.equal(opened.length,0);}
   else if(fault||name.startsWith('recursive')||name.startsWith('modifier')){
    if(fault!=='stall-hide'){assert.equal(state.page,'ready');assert.equal(state.status,'error');assert.equal(await page.locator('.tracery-output').count(),0);}
    if(fault==='stall-stop')assert((await page.locator('.tracery-status').textContent()).includes('已停止'));
    if(fault==='stall-timeout')assert((await page.locator('.tracery-status').textContent()).includes('超时'));
   }else{
    assert.equal(state.page,'ready');assert.equal(state.status,'ready');
    const text=()=>page.locator('.tracery-output').allTextContents(),initial=await text();assert.equal(initial.length,3);
    if(name.startsWith('english'))assert(initial.every(s=>s==='A fox / foxes / danced'));
    if(name.startsWith('literal')){assert(initial[0].includes('<script>'));assert.equal(await page.evaluate(()=>window.__traceryInjected),undefined);}
    assert.equal(await page.locator('#renderer img,#renderer script,#renderer a,#renderer iframe').count(),0);
    assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Page must wrap on mobile and large type');
    const contrast=await page.evaluate(()=>{const lum=s=>{const v=s.match(/[\d.]+/g).slice(0,3).map(Number).map(v=>v/255).map(v=>v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4));return v[0]*.2126+v[1]*.7152+v[2]*.0722;};const fg=lum(getComputedStyle(document.getElementById('renderer')).color),bg=lum(getComputedStyle(document.body).backgroundColor);return (Math.max(fg,bg)+.05)/(Math.min(fg,bg)+.05);});assert(contrast>=4.5);
    await page.getByRole('button',{name:'复制结果',exact:true}).click();await page.waitForFunction(()=>window.__copiedTracery!==undefined);assert.equal(await page.evaluate(()=>window.__copiedTracery),initial.join('\n\n'));
    const seed=Number(state.seed);await page.getByRole('button',{name:'再来一组',exact:true}).click();
    await page.waitForFunction(expected=>document.getElementById('renderer').dataset.seed===String(expected)&&document.getElementById('renderer').dataset.status==='ready',(seed+1)|0);
    await page.getByRole('button',{name:'复现初始',exact:true}).click();await page.waitForFunction(expected=>document.getElementById('renderer').dataset.seed===String(expected),seed);assert.deepEqual(await text(),initial);
    const probe=fs.readFileSync(path.join(dir,'export-probe.js'),'utf8');assert(['layout','ready'].includes(JSON.parse(await page.evaluate(probe)).status));assert.equal(JSON.parse(await page.evaluate(probe)).status,'ready');assert.deepEqual(await text(),initial,'Export must preserve generated results');
    if(width===412&&['story-dark-1.html','poem-dark-1.html','english-light-1.html'].includes(name))await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
    if(name==='fullscreen.html')assert.equal(await page.locator('body').getAttribute('data-tracery-fullscreen'),'true');
   }
   // A worker must finish or be terminated without waiting for WebView destruction.
   await new Promise(resolve=>setTimeout(resolve,60));assert.equal(closed.length,opened.length,'Worker leaked after generation/cancel');
   assert.deepEqual(remote,[]);if(!fault)assert.deepEqual(errors,[]);
   results.push({name,width,fault,pageStatus:state.page,generationStatus:state.status,workersOpened:opened.length,workersClosed:closed.length,externalRequests:remote.length});
  }catch(error){console.error({name,width,fault});throw error;}finally{await context.close();}
 }
 try{
  const files=fs.readdirSync(dir).filter(n=>n.endsWith('.html'));assert.equal(files.length,33);
  for(const name of files)for(const width of [320,412])await scenario(name,width);
  for(const fault of ['missing-library','unsupported','stall-stop','stall-timeout','stall-hide'])await scenario('story-dark-1.html',320,fault);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({results,externalRequests:0,clipboard:'mocked API payload only; system clipboard unchanged'},null,2));
  console.log(JSON.stringify({traceryBrowserCases:results.length,externalRequests:0,workersClosed:results.reduce((sum,r)=>sum+r.workersClosed,0)}));
 }finally{await browser.close();}
}
main().catch(error=>{console.error(error);process.exitCode=1;});
