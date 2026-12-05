// Real bundled font files and Kotlin production fixtures; no font-probe routes.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/bundled-fonts');
const assets=path.join(root,'app/src/main/assets');
const catalog=JSON.parse(fs.readFileSync(path.join(assets,'html/renderers/local-fonts-manifest.json')));
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
(async()=>{const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
try{for(const name of fs.readdirSync(dir).filter(n=>n.endsWith('.html'))){
 for(const width of [320,440])for(const scale of [1,1.3]){
  const page=await browser.newPage({viewport:{width,height:960}});
  page.on('pageerror',e=>errors.push(String(e)));
  await page.route('**/*',route=>{
   const u=new URL(route.request().url());let file;
   if(u.origin==='https://rikkahub.local'&&u.pathname==='/fixture')file=path.join(dir,name);
   else if(u.origin==='https://rikkahub.local'&&u.pathname.startsWith('/assets/')){
    file=path.resolve(assets,decodeURIComponent(u.pathname.slice(8)));if(!file.startsWith(assets+path.sep))file=null;
   }
   if(!file||!fs.existsSync(file)){remote.push(u.href);return route.abort();}
   return route.fulfill({body:fs.readFileSync(file),contentType:({'.html':'text/html; charset=utf-8','.css':'text/css','.js':'text/javascript','.ttf':'font/ttf','.woff2':'font/woff2','.woff':'font/woff'})[path.extname(file)]||'application/octet-stream'});
  });
  await page.goto('https://rikkahub.local/fixture');await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
  const selector=name.startsWith('preview-')?'#content':'#academic',content=page.locator(selector);
  await page.addStyleTag({content:`html{background:${name.includes('dark')?'#1c1b20':'#fffbff'}}`});
  await content.evaluate(async(n,scale)=>{n.style.fontSize=(16*scale)+'px';await document.fonts.ready;window.rikkaMeasureLocalFonts(n);},scale);
  const policyCases=JSON.parse(fs.readFileSync(path.join(dir,'policy-cases.json')));
  const parity=await page.evaluate(cases=>cases.map(c=>window.rikkaFontContentAllowed(c.id,c.text,c.language)),policyCases);
  assert.deepEqual(parity,policyCases.map(c=>c.allowed),'Kotlin / browser policy parity');
  assert.equal(await page.evaluate(()=>window.rikkaFontContentAllowed('caveat','Math 𝓐','')),false,'Unicode mathematical letters are not prose font content');
  const fontOrigins=[];
  const client=await page.context().newCDPSession(page);await client.send('DOM.enable');await client.send('CSS.enable');
  const {root:doc}=await client.send('DOM.getDocument');
  for(const font of catalog.fonts){
   const chosen=content.locator('[data-font="'+font.id+'"]').first();assert(await chosen.count(),name+' '+font.id);
   assert((await chosen.evaluate(n=>getComputedStyle(n).fontFamily)).includes(font.cssFamily));
   const {nodeId}=await client.send('DOM.querySelector',{nodeId:doc.nodeId,selector:selector+' [data-font="'+font.id+'"]'});
   const origins=(await client.send('CSS.getPlatformFontsForNode',{nodeId})).fonts;
   assert(origins.some(f=>f.isCustomFont&&f.glyphCount>0),'real bundled font '+font.id);
   fontOrigins.push({id:font.id,origins});
  }
  assert.equal(await content.locator('[data-font]').evaluateAll(nodes=>nodes.filter(n=>n.textContent.includes('Mixed')||n.textContent.includes('错误语言')||n.textContent.includes('中文かな')||n.textContent.includes('未声明')).length),0,'invalid spans do not apply font');
  assert.equal(await content.locator('[data-font] .symbol-emoji,[data-font] .prose-math,[data-font] code,[data-font] ruby').count(),0);
  for(const source of ['か\u3099','Mixed 🫫','中文かな','未声明'])assert((await content.textContent()).includes(source));
  assert.equal(await page.locator('.math-error').count(),0);
  assert(await page.locator('.katex').count()>=2,'math retained outside rejected font');
  assert.equal(await page.locator('.vertical-rl').count(),1);
  const sample=content.locator('[data-font="klee-one"]').first(),raw=await sample.textContent();
  await sample.selectText();assert.equal(await page.evaluate(()=>getSelection().toString()),raw);
  await page.evaluate(()=>getSelection().removeAllRanges());
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),'page width');
  // Test the browser sanitizer directly too, beyond Kotlin-sanitized HTML.
  const direct=await content.evaluate(n=>{
   const probe=document.createElement('div');probe.innerHTML='<span data-font="klee-one" class="rikka-local-font-klee-one" lang="zh">错误语言</span><span data-font="caveat" class="rikka-local-font-caveat">Mixed 🫫</span><span data-font="caveat" class="rikka-local-font-caveat">A <code>source</code></span>';
   n.append(probe);const before=probe.textContent;window.rikkaApplyLocalFontPolicy(probe);
   const result={remaining:probe.querySelectorAll('[data-font]').length,preserved:probe.textContent===before};probe.remove();return result;
  });assert.deepEqual(direct,{remaining:0,preserved:true});
  if(width===320&&scale===1.3)await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
  await page.evaluate(()=>window.rikkaPrepareExport?.());
  results.push({name,width,scale,policy_cases:policyCases.length,fontOrigins,source_preserved:true});await page.close();
 }
}
assert.equal(results.length,16);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,remote,errors},null,2));
console.log(JSON.stringify({passed:results.length,policyCasesPerScene:30,externalRequests:0,errors:0}));
}finally{await browser.close();}})().catch(error=>{console.error(error);process.exitCode=1;});
