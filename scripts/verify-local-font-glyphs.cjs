// Check real glyph origins and pixel stability under conflicting host locales.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/local-font-glyphs'),assets=path.join(root,'app/src/main/assets');
const catalog=JSON.parse(fs.readFileSync(path.join(assets,'html/renderers/local-fonts-manifest.json'))),fonts=catalog.fonts.filter(f=>f.languageScope!=='unrestricted');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const hash=bytes=>crypto.createHash('sha256').update(bytes).digest('hex');
(async()=>{const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
try{for(const name of ['academic','preview'])for(const dark of [false,true])for(const scale of [1,1.3]){
 const page=await browser.newPage({viewport:{width:360,height:960},locale:'ko-KR'});
 page.on('pageerror',e=>errors.push(String(e)));
 await page.route('**/*',route=>{const u=new URL(route.request().url());let file;
  if(u.origin==='https://rikkahub.local'&&u.pathname==='/fixture')file=path.join(dir,name+'.html');
  else if(u.origin==='https://rikkahub.local'&&u.pathname.startsWith('/assets/')){
   file=path.resolve(assets,decodeURIComponent(u.pathname.slice(8)));if(!file.startsWith(assets+path.sep))file=null;}
  if(!file||!fs.existsSync(file)){remote.push(u.href);return route.abort();}
  return route.fulfill({body:fs.readFileSync(file),contentType:({'.html':'text/html; charset=utf-8','.css':'text/css','.js':'text/javascript','.ttf':'font/ttf','.woff2':'font/woff2'})[path.extname(file)]||'application/octet-stream'});
 });
 await page.goto('https://rikkahub.local/fixture');await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
 const selector=name==='academic'?'#academic':'#content',content=page.locator(selector);
 await page.addStyleTag({content:`html,body,${selector}{background:${dark?'#1c1b20':'#fffbff'};color:${dark?'#eee':'#222'}}${selector}{font-size:${16*scale}px}`});
 const cases=JSON.parse(fs.readFileSync(path.join(root,'app/build/reports/bundled-fonts/glyph-policy-cases.json')));
 assert.deepEqual(await page.evaluate(cases=>cases.map(c=>window.rikkaFontContentAllowed(c.id,c.text,c.language)),cases),cases.map(c=>c.allowed));
 const client=await page.context().newCDPSession(page);await client.send('DOM.enable');await client.send('CSS.enable');
 const {root:doc}=await client.send('DOM.getDocument');
 const snapshots={},origins=[];
 for(const language of ['en-US','zh-CN','zh-TW','ja-JP','ko-KR']){
  await page.evaluate(lang=>{document.documentElement.lang=lang;document.querySelector('#academic,#content').lang=lang;},language);
  for(const font of fonts){const node=content.locator('[data-font="'+font.id+'"]').first();
   assert.equal(await node.getAttribute('lang'),font.shapingLocale);
   const styles=await node.evaluate(n=>{const s=getComputedStyle(n);return {weight:s.fontWeight,style:s.fontStyle,synthesis:s.fontSynthesis,features:s.fontFeatureSettings};});
   assert.equal(styles.weight,'400');assert.equal(styles.style,'normal');assert.equal(styles.synthesis,'none');assert(styles.features.includes('locl'));
   const bytes=await node.screenshot();const signature=hash(bytes);
   if(snapshots[font.id])assert.equal(signature,snapshots[font.id],'host locale must not change glyph pixels '+font.id+' '+language);else snapshots[font.id]=signature;
   const {nodeId}=await client.send('DOM.querySelector',{nodeId:doc.nodeId,selector:selector+' [data-font="'+font.id+'"]'});
   const used=(await client.send('CSS.getPlatformFontsForNode',{nodeId})).fonts.filter(f=>f.glyphCount>0);
   assert(used.length===1&&used[0].isCustomFont,'no system fallback islands: '+font.id+JSON.stringify(used));
   if(language==='en-US')origins.push({id:font.id,fonts:used});
  }
 }
 const direct=await content.evaluate(async root=>{
  const probe=document.createElement('div');probe.innerHTML='<span data-font="lxgw-wenkai-gb" lang="zh-TW" class="rikka-local-font-klee-one">骨直令</span>'+
   '<span data-font="hina-mincho" lang="ja" class="rikka-local-font-hina-mincho">漢字𠮷</span>'+
   '<span data-font="klee-one" lang="ja" class="rikka-local-font-klee-one">か\u3099</span>';
  root.append(probe);const raw=probe.textContent;window.rikkaApplyLocalFontPolicy(probe);await window.rikkaReadyLocalFonts(probe);
  const result={remaining:probe.querySelectorAll('[data-font]').length,preserved:raw===probe.textContent,
   invalidClasses:[...probe.children].slice(0,2).some(n=>/rikka-local-font-/.test(n.className))};
  probe.id='nfd-probe';return result;
 });assert.deepEqual(direct,{remaining:1,preserved:true,invalidClasses:false});
 await content.locator('#nfd-probe [data-font]').screenshot();
 const {nodeId:nfd}=await client.send('DOM.querySelector',{nodeId:doc.nodeId,selector:'#nfd-probe [data-font]'});
 const nfdFonts=(await client.send('CSS.getPlatformFontsForNode',{nodeId:nfd})).fonts.filter(f=>f.glyphCount>0);
 assert(nfdFonts.length===1&&nfdFonts[0].isCustomFont,'Klee NFD uses the original face: '+JSON.stringify(nfdFonts));
 await page.locator('#nfd-probe').evaluate(n=>n.remove());
 await page.screenshot({path:path.join(dir,`${name}-${dark?'dark':'light'}-${scale}.png`),fullPage:true});
 // Real face-load failure must cancel a complete directive; no pretend ready ID.
 const failure=await content.evaluate(async root=>{
  for(const sheet of [...document.styleSheets])for(let i=sheet.cssRules.length-1;i>=0;i--){const rule=sheet.cssRules[i];
   if(rule.type===CSSRule.FONT_FACE_RULE&&rule.style.fontFamily.replace(/^["']|["']$/g,'')==='RikkaKleeOne')sheet.deleteRule(i);}
  await window.rikkaReadyLocalFonts(root);
  return root.querySelectorAll('[data-font="klee-one"]').length;});assert.equal(failure,0);
 results.push({name,dark,scale,hostLocales:5,policyCases:cases.length,snapshots,origins,nfdFonts});await page.close();
}
assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({passed:results.length,hostLocaleScenes:results.length*5,results,remote,errors},null,2));
console.log(JSON.stringify({passed:results.length,hostLocaleScenes:results.length*5,externalRequests:0,errors:0}));
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
