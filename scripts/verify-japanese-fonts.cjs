// Production HTML with staged Japanese originals; no production-font activation.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/japanese-fonts');
const audit=path.join(root,'build/japanese-font-p1-20261205');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const assets=path.join(root,'app/src/main/assets');
const families={'klee-one':['RikkaKleeOne','KleeOne-Regular.ttf'],'hina-mincho':['RikkaHinaMincho','HinaMincho-Regular.ttf']};
(async()=>{const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
try{for(const name of fs.readdirSync(dir).filter(n=>n.endsWith('.html'))){
 const id=name.includes('klee-one')?'klee-one':'hina-mincho',family=families[id][0];
 for(const width of [320,440])for(const scale of [1,1.3]){
  const page=await browser.newPage({viewport:{width,height:960}});
  page.on('pageerror',e=>errors.push(String(e)));
  await page.route('**/*',route=>{
   const u=new URL(route.request().url());let file;
   if(u.origin==='https://rikkahub.local'&&u.pathname==='/fixture')file=path.join(dir,name);
   else if(u.origin==='https://rikkahub.local'&&u.pathname==='/assets/html/renderers/japanese-font-probe.css')file=path.join(audit,'font-probe.css');
   else if(u.origin==='https://rikkahub.local'&&Object.values(families).some(([,f])=>u.pathname==='/assets/html/renderers/fonts/'+f))file=path.join(audit,'device-assets/font-probe',path.basename(u.pathname));
   else if(u.origin==='https://rikkahub.local'&&u.pathname.startsWith('/assets/')){
    file=path.resolve(assets,decodeURIComponent(u.pathname.slice(8)));if(!file.startsWith(assets+path.sep))file=null;
   }
   if(!file||!fs.existsSync(file)){remote.push(u.href);return route.abort();}
   return route.fulfill({body:fs.readFileSync(file),contentType:({'.html':'text/html; charset=utf-8','.css':'text/css','.js':'text/javascript','.ttf':'font/ttf','.woff2':'font/woff2'})[path.extname(file)]||'application/octet-stream'});
  });
  await page.goto('https://rikkahub.local/fixture');await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
  const selector=name.startsWith('preview-')?'#content':'#academic',content=page.locator(selector);
  await page.addStyleTag({content:`html{background:${name.includes('dark')?'#1c1b20':'#fffbff'}}`});
  await content.evaluate(async(n,{scale,family})=>{n.style.fontSize=(16*scale)+'px';await document.fonts.load(`400 ${16*scale}px ${family}`);await document.fonts.ready;window.rikkaMeasureLocalFonts(n);},{scale,family});
  const text=await content.textContent();
  for(const preserved of ['か\u3099','は\u309a','𠮷𩸽','辻\u{E0100}','葛\u{E0100}','‖―　′″'])assert(text.includes(preserved),name+' source '+preserved);
  assert.equal(await content.locator('[data-font]:not([data-font="'+id+'"])').count(),0);
  assert.equal(await content.locator('code [data-font],.prose-math [data-font],rt [data-font]').count(),0);
  assert.equal(await content.locator('[data-font]').evaluateAll(nodes=>nodes.filter(n=>['か','辻'].includes(n.textContent)).length),0,'no partial clusters');
  assert.equal(await page.locator('.math-error').count(),0);
  const bodyFamily=await content.evaluate(n=>getComputedStyle(n).fontFamily);
  assert((await content.locator('[data-font] ruby rt').evaluateAll(ns=>ns.map(n=>getComputedStyle(n).fontFamily))).every(f=>f===bodyFamily),'Ruby font isolation');
  assert(await content.locator('[data-font]').first().evaluate((n,f)=>getComputedStyle(n).fontFamily.includes(f),family));
  const chosen=content.locator('[data-font]').first(),chosenText=await chosen.textContent();
  await chosen.selectText();assert.equal(await page.evaluate(()=>getSelection().toString()),chosenText);
  await page.evaluate(()=>getSelection().removeAllRanges());
  const client=await page.context().newCDPSession(page);await client.send('DOM.enable');await client.send('CSS.enable');
  const {root:document}=await client.send('DOM.getDocument');
  const {nodeId}=await client.send('DOM.querySelector',{nodeId:document.nodeId,selector:selector+' [data-font]'});
  const actual=await client.send('CSS.getPlatformFontsForNode',{nodeId});
  assert(actual.fonts.some(f=>f.isCustomFont&&f.glyphCount>0&&/Klee|Hina/i.test(f.familyName)),'real selected font');
  // Missing source glyphs are queried separately from the mixed prose.
  await content.evaluate((n,family)=>{for(const [suffix,value] of [['base','春'],['missing-bar','‖'],['voiced-repetition','ヾ']]){
   const span=document.createElement('span');span.id='font-source-'+suffix;span.style.fontFamily=family+',system-ui';span.textContent=value;n.append(span);
  }},family);
  const origins={};for(const suffix of ['base','missing-bar','voiced-repetition']){
   const {nodeId:probe}=await client.send('DOM.querySelector',{nodeId:document.nodeId,selector:'#font-source-'+suffix});
   origins[suffix]=(await client.send('CSS.getPlatformFontsForNode',{nodeId:probe})).fonts;
  }
  assert(origins.base.some(f=>f.isCustomFont&&f.glyphCount>0));
  if(id==='hina-mincho')assert(origins['missing-bar'].every(f=>!f.isCustomFont),'Hina missing double bar uses system font');
  assert.equal(await content.locator('.vertical-rl').count(),1,'vertical fixture present');
  assert((await content.locator('.vertical-rl').evaluate(n=>getComputedStyle(n).writingMode))==='vertical-rl');
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),'no horizontal page overflow');
  await page.evaluate(()=>window.rikkaPrepareExport?.());
  assert.equal(await page.locator('.math-error').count(),0);
  if(width===320&&scale===1.3)await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
  results.push({name,width,scale,actual_font_origins:actual.fonts,probe_font_origins:origins,source_preserved:true});
  await page.close();
 }
}
assert.equal(results.length,32);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,remote,errors},null,2));
console.log(JSON.stringify({passed:results.length,externalRequests:0,errors:0}));
}finally{await browser.close();}})().catch(error=>{console.error(error);process.exitCode=1;});
