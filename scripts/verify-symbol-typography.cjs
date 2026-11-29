// Run after SymbolTypographyPageTest generates the production Kotlin HTML fixtures.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/symbol-typography');
let chromium;try{({chromium}=require('playwright'));}catch(e){if(e.code!=='MODULE_NOT_FOUND')throw e;({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));}
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],errors=[],remote=[];
 try{
  for(const name of fs.readdirSync(dir).filter(n=>n.endsWith('.html'))){
   const page=await browser.newPage({viewport:{width:412,height:915},deviceScaleFactor:1});
   page.on('pageerror',error=>errors.push({name,error:String(error)}));
   await page.route('**/*',async route=>{
    const url=new URL(route.request().url());let file;
    if(url.origin==='https://rikkahub.local'&&url.pathname==='/fixture')file=path.join(dir,name);
    else if(url.origin==='https://rikkahub.local'&&url.pathname.startsWith('/assets/')){
     file=path.resolve(root,'app/src/main/assets',decodeURIComponent(url.pathname.slice(8)));
     if(!file.startsWith(path.join(root,'app/src/main/assets')+path.sep))file=null;
    }
    if(!file||!fs.existsSync(file)){remote.push(url.href);return route.abort();}
    const type={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.css':'text/css','.ttf':'font/ttf','.woff2':'font/woff2','.woff':'font/woff'}[path.extname(file)]||'application/octet-stream';
    await route.fulfill({contentType:type,body:fs.readFileSync(file)});
   });
   await page.goto('https://rikkahub.local/fixture');
   await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
   await page.evaluate(()=>document.fonts.ready);
   const main=page.locator(name.startsWith('preview-')?'#content':'#academic');
   assert(await main.locator('.symbol-math').count()>=10,name);
   assert.equal(await main.locator('code .symbol-math,code .symbol-emoji,pre .symbol-emoji,pre .symbol-math,.katex .symbol-math,rt .symbol-math').count(),0,name);
   const bundled=name.includes('-bundled');
   assert.equal(await main.locator('.symbol-emoji').count()>0,bundled,name);
   if(bundled){
    assert.equal(await main.locator('.symbol-emoji').filter({hasText:'🫫'}).count(),1,name);
    assert.equal(await main.locator('.symbol-emoji').filter({hasText:'👨‍👩‍👧‍👦'}).count(),1,name);
    assert(await page.evaluate(()=>document.fonts.check('24px RikkaEmoji')));
   }
   if(name.includes('-handwriting-'))assert((await main.evaluate(n=>getComputedStyle(n).fontFamily)).includes('RikkaCaveat'),name);
   if(!bundled){
    assert((await main.evaluate(n=>getComputedStyle(n).fontFamily)).includes('RikkaEmoji'),'System mode must retain a missing-glyph fallback: '+name);
    const recovered=await page.evaluate(async()=>{
     const probe=document.createElement('span');probe.id='missing-emoji-probe';probe.style.fontFamily='RikkaCaveat,RikkaEmoji';probe.textContent='🫫';document.body.append(probe);await document.fonts.ready;return probe.textContent;
    });
    assert.equal(recovered,'🫫');
    const session=await page.context().newCDPSession(page);
    await session.send('DOM.enable');await session.send('CSS.enable');
    const dom=await session.send('DOM.getDocument');
    const probe=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector:'#missing-emoji-probe'});
    const glyphs=await session.send('CSS.getPlatformFontsForNode',{nodeId:probe.nodeId});
    assert(glyphs.fonts.some(f=>f.isCustomFont&&f.familyName.includes('Noto Color Emoji')&&f.glyphCount>0),'Missing Emoji must be drawn by the bundled fallback: '+JSON.stringify(glyphs));
    await session.detach();await page.locator('#missing-emoji-probe').evaluate(n=>n.remove());
   }
   const checks=await page.evaluate(()=>{
    const node=document.createElement('div');node.textContent='A 𝓐 👩🏽‍💻 🇨🇳 ❤︎ ❤️ 1️⃣ 🫹🏽';document.body.append(node);
    const before=node.textContent;window.rikkaTypesetSymbols(node,true);const after=node.textContent;
    const first=node.innerHTML;window.rikkaTypesetSymbols(node,true);const repeated=node.innerHTML;
    const value={before,after,idempotent:first===repeated,emoji:node.querySelectorAll('.symbol-emoji').length};node.remove();return value;
   });
   assert.equal(checks.before,checks.after);assert(checks.idempotent);assert.equal(checks.emoji,5);
   assert.equal(await page.locator('.math-error').count(),0,name);
   if(name.includes('dark')&&name.includes('-bundled'))await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
   results.push({name,bundled,sourceUnchanged:true,codePreserved:true});await page.close();
  }
  assert.equal(results.length,16);assert.deepEqual(errors,[]);assert.deepEqual(remote,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({results,errors,remote},null,2));
  console.log(JSON.stringify({passed:results.length,externalRequests:remote.length,errors:errors.length}));
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
