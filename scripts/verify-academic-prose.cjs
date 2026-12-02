// Production Kotlin-generated prose pages, real local KaTeX/mhchem and W3C Ruby layout.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/academic-prose');
let chromium;
try { ({chromium}=require('playwright')); }
catch (error) {
 if(error.code!=='MODULE_NOT_FOUND')throw error;
 ({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));
}
(async()=>{
 const browser=await chromium.launch({channel:'msedge',headless:true}),results=[];
 try{
  for(const name of fs.readdirSync(dir).filter(n=>n.endsWith('.html'))){
   for(const width of [320,412]){
    const page=await browser.newPage({viewport:{width,height:800},isMobile:true,hasTouch:true}),remote=[],errors=[];
    page.on('pageerror',e=>errors.push(e.message));
    await page.route('**/*',async route=>{
     const url=new URL(route.request().url());
     if(url.host!=='rikkahub.local'){remote.push(url.href);return route.abort();}
     if(url.pathname==='/')return route.fulfill({path:path.join(dir,name),contentType:'text/html'});
     const file=path.resolve(root,'app/src/main','.'+url.pathname);
     if(!file.startsWith(path.join(root,'app/src/main/assets')+path.sep)||!fs.existsSync(file))return route.fulfill({status:404,body:'missing'});
     return route.fulfill({path:file,contentType:file.endsWith('.js')?'text/javascript':file.endsWith('.css')?'text/css':file.endsWith('.woff2')?'font/woff2':'text/plain'});
    });
    await page.goto('https://rikkahub.local/');
    await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
    await page.addStyleTag({content:'html{background:var(--bg)!important}'});
    const main=page.locator(name.includes('preview')||name.startsWith('symbols-boundary')?'#content':'#academic');
    assert.deepEqual(errors,[],name);assert.deepEqual(remote,[],name);
    assert.equal(await main.locator('script,img').count(),0,name);
    assert.equal(await page.locator('.math-error').count(),0,name);
    if(/^inline-(light|dark)/.test(name)&&!name.includes('disabled')){
     assert.equal(await page.locator('ruby').count(),2);assert.equal(await page.locator('.ipa').count(),2);
     const ruby=await page.locator('ruby').first().evaluate(n=>({base:n.firstChild.textContent,reading:n.querySelector('rt').textContent,top:n.querySelector('rt').getBoundingClientRect().top,bottom:n.getBoundingClientRect().bottom}));
     assert.equal(ruby.base,'汉字');assert.equal(ruby.reading,'hàn zì');assert.ok(ruby.top<ruby.bottom);
     assert.ok(await page.evaluate(()=>document.fonts.check('18px RikkaIPA')));
    }
    if(name.includes('disabled'))assert.equal(await page.locator('ruby,.ipa').count(),0);
    if(name.startsWith('math'))assert.equal(await page.locator('.prose-math .katex').count(),4);
    if(name.startsWith('symbols-boundary')){
     assert.equal(await main.locator('.prose-math>.katex').count(),1,'Only the explicit arrow formula is typeset');
     const text=await main.innerText();assert.ok(text.includes('价格 $5'));assert.ok(text.includes('预算 $10'));
     assert.ok(!(await main.locator('.katex').innerText()).includes('价格'));
     assert.ok(await main.locator('.symbol-math').evaluateAll(nodes=>nodes.some(n=>n.textContent==='→'&&getComputedStyle(n).fontFamily.includes('RikkaMath'))));
     assert.equal(await main.locator('mark').count(),1);assert.equal(await main.locator('u').count(),1);
     assert.ok((await main.locator('u').evaluate(n=>getComputedStyle(n).textDecorationLine)).includes('underline'));
    }
    if(name.startsWith('tree'))assert.ok(await page.locator('.syntax-tree svg text').count()>=3);
    if(name.startsWith('preview')){
     assert.equal(await main.locator('ruby').count(),1);assert.equal(await main.locator('.prose-math>.katex').count(),3);
    }
    if(name.startsWith('inline-code')){
     assert.equal(await main.locator('ruby').count(),2);
     assert.equal(await main.locator('.ipa').count(),1);
     assert.equal(await main.locator('.prose-math>.katex').count(),2);
    }
    if(name.startsWith('apparatus')){
     const before=await page.locator('#academic').evaluate(n=>n.getBoundingClientRect().height);
     await page.locator('details>summary').first().click();
     const bubble=page.locator('#rikka-reference-bubble');
     await bubble.waitFor({state:'visible'});
     assert.equal(await bubble.locator('button').count(),0);
     assert.equal(await page.locator('details[open]').count(),0);
     assert.equal(await page.locator('#academic').evaluate(n=>n.getBoundingClientRect().height),before);
     assert.match(await bubble.locator('.reading').first().innerText(),/A：花/);
     await bubble.locator('strong').first().click();
     assert.equal(await bubble.count(),1,'Inside clicks preserve the note');
     await page.mouse.click(width-4,796);
     assert.equal(await bubble.count(),0,'Outside clicks dismiss the note');
    }
    if(name.startsWith('vertical')){
     assert.equal(await page.locator('.vertical-rl').evaluate(n=>getComputedStyle(n).writingMode),'vertical-rl');
     await page.setViewportSize({width,height:80});
     assert.ok(await page.locator('.vertical-rl').evaluate(n=>n.clientHeight>=300),'Bootstrap viewport must not collapse vertical columns');
     await page.setViewportSize({width,height:800});
     const value=await page.locator('.vertical-scroll').evaluate(n=>{const start=n.scrollLeft;n.scrollLeft=-100;return{moved:n.scrollLeft!==start,scroll:n.scrollWidth,width:n.clientWidth};});
     assert.ok(value.scroll>value.width);assert.ok(value.moved);
     const ruby=await page.locator('ruby').first().evaluate(n=>{const r=n.getBoundingClientRect(),t=n.querySelector('rt').getBoundingClientRect();return t.left>=r.left;});assert.ok(ruby);
     await page.evaluate(()=>window.rikkaPrepareExport('message'));
     assert.ok(await page.locator('.vertical-export-panel').count()>1);
     assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2));
    }
    if(width===412&&name.includes('dark')&&!name.startsWith('long'))await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
    results.push({name,width,remote:remote.length,errors:errors.length,height:await main.evaluate(n=>n.getBoundingClientRect().height)});
    await page.close();
   }
  }
 }finally{await browser.close();}
 fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify(results,null,2));
 console.log(JSON.stringify({passed:results.length,remoteRequests:0,output:dir}));
})().catch(e=>{console.error(e);process.exitCode=1;});
