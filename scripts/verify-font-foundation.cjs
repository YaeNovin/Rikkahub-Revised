// Actual production page + actual selected local fonts, with all network blocked.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/font-foundation');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const assets=path.join(root,'app/src/main/assets');
(async()=>{const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{for(const name of fs.readdirSync(dir).filter(n=>n.endsWith('.html'))){
  for(const width of [320,440])for(const scale of [1,1.3]){
   const page=await browser.newPage({viewport:{width,height:960}});page.on('pageerror',e=>errors.push(String(e)));
   await page.route('**/*',route=>{const u=new URL(route.request().url());let file;
    if(u.origin==='https://rikkahub.local'&&u.pathname==='/fixture')file=path.join(dir,name);
    else if(u.origin==='https://rikkahub.local'&&u.pathname.startsWith('/assets/')){
     file=path.resolve(assets,decodeURIComponent(u.pathname.slice(8)));if(!file.startsWith(assets+path.sep))file=null;
    }
    if(!file||!fs.existsSync(file)){remote.push(u.href);return route.abort();}
    return route.fulfill({body:fs.readFileSync(file),contentType:({'.html':'text/html; charset=utf-8','.css':'text/css','.js':'text/javascript','.ttf':'font/ttf','.woff2':'font/woff2'})[path.extname(file)]||'application/octet-stream'});
   });
   await page.goto('https://rikkahub.local/fixture');await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
   // Academic WebViews are transparent in production; supply the host surface.
   await page.addStyleTag({content:`html{background:${name.includes('dark')?'#1c1b20':'#fffbff'}}`});
   await page.evaluate(async scale=>{const root=document.getElementById('academic')||document.getElementById('content');root.style.fontSize=(16*scale)+'px';await document.fonts.ready;window.rikkaMeasureLocalFonts(root);},scale);
   const content=page.locator(name.startsWith('preview-')?'#content':'#academic');
   assert.equal(await content.locator('[data-font]:not([data-font=caveat])').count(),0);
   assert.equal(await content.locator('code [data-font],.prose-math [data-font],rt [data-font]').count(),0);
   const baseFamily=await content.evaluate(n=>getComputedStyle(n).fontFamily);
   assert((await content.locator('[data-font] ruby rt').evaluateAll(nodes=>nodes.map(n=>getComputedStyle(n).fontFamily))).every(f=>f===baseFamily),'Ruby keeps prose font');
   assert((await content.textContent()).includes('真眞 為爲 緒緖 臺台 裏裡 ｌＬ'));
   assert((await content.textContent()).includes('辻\u{E0100} 葛\u{E0100} ᚷ\u200dᚨ'));
   assert.equal(await page.locator('.math-error').count(),0);
   assert.equal(await content.locator('[data-font]').evaluateAll(nodes=>nodes.filter(n=>['e','辻','\u200dᚨ'].includes(n.textContent)).length),0,'no split font clusters');
   const metrics=await content.locator('[data-font=caveat]').evaluateAll(nodes=>nodes.map(n=>{
    const s=getComputedStyle(n);return {text:n.textContent,font:s.fontFamily,lineHeight:parseFloat(s.lineHeight),left:parseFloat(s.paddingInlineStart),right:parseFloat(s.paddingInlineEnd)};
   }));
   assert(metrics.length>=1&&metrics.every(m=>m.font.includes('RikkaCaveat')&&m.lineHeight>0&&m.left>=0&&m.right>=0));
   const chosen=content.locator('[data-font=caveat]').first();const text=await chosen.textContent();await chosen.selectText();assert.equal(await page.evaluate(()=>getSelection().toString()),text);await page.evaluate(()=>getSelection().removeAllRanges());
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),'page overflow');
   if(name.startsWith('preview-')){
    assert.equal(await content.locator('td [data-font=caveat]').count(),1);
     assert.equal(await content.locator('blockquote [data-font=caveat]').count(),0);
     assert.equal(await content.locator('blockquote a').count(),1,'quote link retained outside font directive');
    assert.equal(await content.locator('pre code').count(),1);
   }
   const session=await page.context().newCDPSession(page);await session.send('DOM.enable');await session.send('CSS.enable');const dom=await session.send('DOM.getDocument');const n=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector:'[data-font=caveat]'});
   const faces=(await session.send('CSS.getPlatformFontsForNode',{nodeId:n.nodeId})).fonts;assert(faces.some(f=>f.isCustomFont&&f.postScriptName.startsWith('Caveat')));await session.detach();
   const beforeExport=await content.textContent();
   await page.evaluate(()=>window.rikkaPrepareExport?.('message'));
   assert.equal(await content.textContent(),beforeExport,'export preserves source text');
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),'export page overflow');
   if(width===320&&scale===1.3)await page.screenshot({path:path.join(dir,`${name}-${width}-${scale}.png`),fullPage:true});
   results.push({name,width,scale,metrics,faces});await page.close();
  }
 }
 assert.equal(results.length,16);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
 fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,remote,errors},null,2));
 console.log(JSON.stringify({passed:results.length,externalRequests:remote.length,errors:errors.length}));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
