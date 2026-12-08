// Offline browser checks use HTML emitted by the production Kotlin renderer.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const {chromium}=require('playwright'),root=path.resolve(__dirname,'..'),fixture=path.join(root,'app/build/entertainment-fixtures'),assets=path.join(root,'app/src/main/assets');
const out=path.join(root,'build/entertainment-runtime/browser');fs.mkdirSync(out,{recursive:true});
async function main(){
 const browser=await chromium.launch({channel:'msedge',headless:true});const results=[];
 try{for(const width of [320,412,1000])for(const file of fs.readdirSync(fixture).filter(x=>x.endsWith('.html'))){
  const context=await browser.newContext({viewport:{width,height:1000},hasTouch:width<500,isMobile:width<500});
  const errors=[],external=[],requests=[];context.on('page',page=>page.on('pageerror',e=>errors.push(e.message)));
  await context.route('**/*',route=>{
   const u=new URL(route.request().url());if(u.origin!=='https://rikkahub.local'){external.push(u.href);return route.abort();}
   const p=u.pathname.startsWith('/assets/')?path.join(assets,decodeURIComponent(u.pathname.slice(8))):path.join(fixture,path.basename(u.pathname));
   if(!p.startsWith(root+path.sep)||!fs.existsSync(p))return route.fulfill({status:404,body:'missing'});
   requests.push(u.pathname);return route.fulfill({contentType:p.endsWith('.html')?'text/html':'text/javascript',body:fs.readFileSync(p)});
  });
  await context.setOffline(true);
  const page=await context.newPage();await page.goto('https://rikkahub.local/'+file);
  await page.waitForFunction(()=>['ready','error'].includes(window.__rikkaRenderStatus));
  assert.equal(await page.evaluate(()=>window.__rikkaRenderStatus),'ready',await page.locator('#render-error').textContent());
  const kind=await page.locator('body').getAttribute('data-entertainment-kind');
  assert.equal(await page.locator('h2').first().textContent(),kind==='bazi'?'八字排盘':kind==='astrology'?'占星轮盘':'每日星座');
  const stats=await page.evaluate(()=>({width:innerWidth,body:document.documentElement.scrollWidth,fg:getComputedStyle(document.body).color,bg:getComputedStyle(document.body).backgroundColor}));
  assert(stats.body<=stats.width+1,'outer horizontal overflow');
  function luminance(s){const v=s.match(/\d+/g).slice(0,3).map(x=>{const n=Number(x)/255;return n<=.04045?n/12.92:((n+.055)/1.055)**2.4});return v[0]*.2126+v[1]*.7152+v[2]*.0722;}
  const a=luminance(stats.fg),b=luminance(stats.bg),contrast=(Math.max(a,b)+.05)/(Math.min(a,b)+.05);assert(contrast>=4.5);
  const before=await page.locator('#renderer').evaluate(n=>n.scrollHeight);await page.locator('details summary').first().click();const after=await page.locator('#renderer').evaluate(n=>n.scrollHeight);assert.notEqual(before,after);
  if(kind==='bazi'){
   assert.equal(await page.locator('.bazi-pillar-details section').count(),4);
   const relation=page.locator('[data-bazi-section="relations"]');await relation.locator('summary').click();
   const button=relation.getByRole('button').first();await button.click();assert.equal(await button.getAttribute('aria-pressed'),'true');
   assert.equal(await page.locator('.pillars .is-related').count(),8);await button.click();assert.equal(await page.locator('.pillars .is-related').count(),0);
   for(const section of ['minor','monthly','terms'])await page.locator(`[data-bazi-section="${section}"] summary`).click();
   assert.equal(await page.locator('[data-bazi-section="monthly"] tbody tr').count(),12);
   assert.equal(await page.locator('[data-bazi-section="minor"] tbody tr').count(),3);
   const compared=file.includes('compare');assert.equal(await page.locator('[data-bazi-section="comparison"]').count(),compared?1:0);
   if(compared){await page.locator('[data-bazi-section="comparison"] summary').click();assert.equal(await page.locator('[data-bazi-section="comparison"] tbody tr').count(),4);}
   assert.equal(await page.locator('th:not([scope="col"])').count(),0);
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
  }
  if(kind==='astrology'){
   assert.equal(await page.locator('.science-controls').isVisible(),false);
   assert.equal(await page.locator('.science-scene > svg').evaluate(n=>/NaN|Infinity/.test(n.outerHTML)),false);
   assert.equal(await page.locator('[id$="-radix-axis"]').count(),0,'no misleading MC angle from equal/whole-sign cusps');
   await page.evaluate(()=>{document.body.setAttribute('data-scientific-fullscreen','true');RikkaScienceGestures.install(document.querySelector('.science-viewport'));});
   assert(await page.locator('.science-controls').isVisible());
   const initial=await page.evaluate(()=>document.querySelector('.science-viewport').__scienceTransform.scale);
   await page.getByRole('button',{name:'放大',exact:true}).click();assert(await page.evaluate(()=>document.querySelector('.science-viewport').__scienceTransform.scale)>initial);
   await page.getByRole('button',{name:'复位',exact:true}).click();
   const viewport=page.locator('.science-viewport'),box=await viewport.boundingBox();await page.mouse.move(box.x+box.width/2,box.y+box.height/2);await page.mouse.down();await page.mouse.move(box.x+box.width/2+40,box.y+box.height/2+20);await page.mouse.up();
   const dragged=await page.evaluate(()=>document.querySelector('.science-viewport').__scienceTransform);assert(Number.isFinite(dragged.x));
   await page.getByRole('button',{name:'图表信息',exact:true}).click();assert(await page.locator('dialog').isVisible());await page.keyboard.press('Escape');
   await page.getByRole('button',{name:'复位',exact:true}).click();
  }
  assert.deepEqual(errors,[]);assert.deepEqual(external,[]);
  if(width===412)await page.screenshot({path:path.join(out,file.replace('.html','.png')),fullPage:true});
  results.push({file,width,kind,contrast,requests:requests.length});await context.close();
 }}finally{await browser.close();}
 fs.writeFileSync(path.join(out,'results.json'),JSON.stringify(results,null,2));console.log(`Passed ${results.length} production cards, theme/scale/narrow layout, details, offline and fullscreen checks.`);
}
main().catch(e=>{console.error(e);process.exitCode=1;});
