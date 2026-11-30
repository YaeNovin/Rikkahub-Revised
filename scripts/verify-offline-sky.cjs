// Real d3-celestial projection + MapLibre WebGL/Worker. All responses are packaged local assets.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/offline-sky'),assetRoot=path.join(root,'app/src/main/assets');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const {gestures,openInfo,closeInfo}=require('./scientific-gesture-helpers.cjs');
const smoke=process.argv.includes('--smoke');
const only=process.argv.find(a=>a.startsWith('--case='))?.slice(7);
const onlyFault=process.argv.find(a=>a.startsWith('--fault='))?.slice(8);
async function main(){
 const browser=await chromium.launch({headless:true,channel:'msedge',args:['--enable-unsafe-swiftshader']}),results=[];
 async function scenario(name,width,fault='',height){
  const full=name.startsWith('fullscreen');
  const context=await browser.newContext({viewport:{width,height:height||(full?820:280)},isMobile:true,hasTouch:true}),remote=[],errors=[],requests=[],workers=[];
  if(fault==='no-webgl')await context.addInitScript(()=>{const original=HTMLCanvasElement.prototype.getContext;HTMLCanvasElement.prototype.getContext=function(type,...rest){return /webgl/.test(type)?null:original.call(this,type,...rest);};});
  await context.route('**/*',route=>{
   const url=new URL(route.request().url());requests.push(url.href);
   if(url.origin!=='https://rikkahub.local'){remote.push(url.href);return route.abort();}
   const file=url.pathname==='/'?path.join(dir,name):url.pathname.startsWith('/assets/')?path.resolve(assetRoot,decodeURIComponent(url.pathname.slice(8))):null;
   if(!file||url.pathname!=='/'&&!file.startsWith(assetRoot+path.sep))return route.fulfill({status:403,body:'blocked'});
   if(fault==='missing-catalog'&&file.endsWith('stars.6.json')||fault==='missing-celestial'&&file.endsWith('celestial.min.js'))return route.fulfill({status:404,body:'fixture failure'});
   const type={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.mjs':'text/javascript; charset=utf-8','.css':'text/css; charset=utf-8','.json':'application/json'}[path.extname(file)]||'application/octet-stream';
   return fs.existsSync(file)?route.fulfill({path:file,contentType:type}):route.fulfill({status:404,body:'missing'});
  });
  // Route fulfillment still works offline. No response can come from DNS, HTTP cache, tiles or a CDN.
  await context.setOffline(true);
  const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));page.on('worker',worker=>workers.push(worker));
  try{
   await page.goto('https://rikkahub.local/');await page.waitForFunction(()=>['ready','error'].includes(window.__rikkaRenderStatus));
   assert.equal(await page.evaluate(()=>window.__rikkaRenderStatus),'ready',name+' '+await page.locator('#render-error').textContent());
   const state=await page.locator('#renderer').evaluate(n=>({engine:n.dataset.engine,catalog:Number(n.dataset.catalogStarCount),reason:n.querySelector('.sky-engine-content')?.dataset.fallbackReason}));
   const expected=fault==='no-webgl'||fault==='missing-celestial'?'svg':name.includes('maplibre')?'maplibre':'celestial';
   assert.equal(state.engine,expected,JSON.stringify({name,fault,state}));
   if(name.startsWith('none')||fault==='missing-catalog')assert.equal(state.catalog,0);else assert(state.catalog>4000);
   if(state.engine==='maplibre'){
    assert(workers.length>=1,'Actual GL worker must run');assert(workers.every(w=>w.url().startsWith('https://rikkahub.local/assets/html/renderers/sky-v1/vendor/')));
    const snapshot=await page.evaluate(()=>{const map=document.getElementById('renderer').__skyMap,style=map.getStyle();
     return {stars:map.queryRenderedFeatures({layers:['stars']}).length,inputs:map.queryRenderedFeatures({layers:['input']}).length,
      sources:style.sources,glyphs:style.glyphs,sprite:style.sprite,center:map.project([0,0]),east:map.project([-30,0]),image:map.getCanvas().toDataURL().length,zoom:map.getZoom()};});
    if(state.catalog)assert(snapshot.stars>100);else assert.equal(snapshot.stars,0);
    assert(snapshot.inputs>0);assert(snapshot.east.x<snapshot.center.x);assert(snapshot.image>5000);
    assert(!snapshot.glyphs&&!snapshot.sprite);for(const source of Object.values(snapshot.sources)){assert.equal(source.type,'geojson');assert.equal(typeof source.data,'object');assert(!source.url&&!source.tiles);}
    assert.equal(await page.evaluate(()=>document.getElementById('renderer').__skyMap.dragPan.isEnabled()),full);
    const seam=await page.evaluate(async()=>{const map=document.getElementById('renderer').__skyMap;
     await new Promise(resolve=>{map.once('idle',resolve);map.jumpTo({center:[180,0]});map.triggerRepaint();});
     const ids=[...new Set(map.queryRenderedFeatures({layers:['input']}).map(f=>f.properties.id))];map.jumpTo({center:[0,0]});return ids;});
    assert.equal(seam.length,3,'RA seam must not leave half the star map empty');
   }else{
    assert.equal(workers.length,0);assert.equal(await page.locator('.star').count(),3);
    if(state.catalog)assert((await page.locator('.catalog-stars').getAttribute('d')).length>1000);
    if(name.startsWith('polar'))assert.equal(await page.locator('.sky-svg .catalog-milky-way').count()>0,true);
    if(state.engine==='celestial'&&!name.startsWith('polar')){
     const p=await page.evaluate(()=>{const at=document.getElementById('renderer').__skyProject;return {center:at(0,0),east:at(30,0),north:at(0,30)};});
     assert(p.east.x<p.center.x);assert(p.north.y<p.center.y);
    }
   }
   if(full)await gestures(page,state.engine==='maplibre');
   await openInfo(page,full);
   await page.locator('summary').filter({hasText:'原始数据 /'}).click();await page.waitForFunction(()=>document.querySelectorAll('.science-table tbody tr').length===3);
   await page.locator('.science-table button').first().click();assert((await page.locator('.science-selection').textContent()).includes('经度'));
   await page.locator('summary').filter({hasText:'原始数据 /'}).click();
   await closeInfo(page);
   if(full&&width===412&&!fault)await page.screenshot({path:path.join(dir,name.replace('.html','-ui.png'))});
   const probe=fs.readFileSync(path.join(dir,'export-probe.js'),'utf8');JSON.parse(await page.evaluate(probe));
   await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');assert.equal(JSON.parse(await page.evaluate(probe)).status,'ready');
   if(state.engine==='maplibre')assert(await page.evaluate(()=>document.getElementById('renderer').__skyMap.getCanvas().toDataURL().length)>5000);
   if(!fault&&width===412&&(name.endsWith('dark-1.html')||full))await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
   if(fault==='context-loss'){
    await page.evaluate(()=>document.getElementById('renderer').__skyMap.getCanvas().dispatchEvent(new Event('webglcontextlost',{cancelable:true})));
    await page.waitForFunction(()=>document.getElementById('renderer').dataset.engine==='svg');assert.equal(await page.locator('.star').count(),3);
    if(full){
     await page.locator('#renderer').evaluate(n=>n.classList.remove('science-export'));
     assert.equal(await page.locator('.science-controls').count(),1,'Fallback must replace old controls');
     await gestures(page);await openInfo(page,true);await closeInfo(page);
    }
   }
   if(state.engine==='maplibre'&&!fault){
    await page.evaluate(()=>{window.__skyOldCanvas=document.getElementById('renderer').__skyMap.getCanvas();document.getElementById('renderer').__disposeSky();});
    assert(await page.evaluate(()=>!window.__skyOldCanvas.isConnected&&!document.getElementById('renderer').__skyMap),'Map must release its canvas when disposed');
   }
   if(!fault)assert.deepEqual(errors,[]);
   assert.deepEqual(remote,[]);assert(!requests.some(u=>/demotiles|\.pbf|\.png|sprite|glyphs/.test(u)),'No tiles, sprites or glyph requests');
   results.push({name,width,fault,engine:state.engine,catalog:state.catalog,workers:workers.length,externalRequests:remote.length,requests:requests.length});
  }catch(error){console.error({name,width,fault});throw error;}
  finally{await context.close();}
 }
 try{
  const files=fs.readdirSync(dir).filter(n=>n.endsWith('.html')&&(!only||n===only)&&(!smoke||['celestial-dark-1.html','maplibre-dark-1.html'].includes(n)));
  assert.equal(files.length,only?1:smoke?2:18);
  for(const file of files)for(const width of onlyFault?[320]:smoke?[412]:[320,412])await scenario(file,width,onlyFault||'');
  if(!smoke&&!only){for(const name of ['fullscreen-celestial.html','fullscreen-maplibre.html'])await scenario(name,820,'',412);for(const fault of ['no-webgl','missing-catalog','context-loss'])await scenario('maplibre-dark-1.html',320,fault);await scenario('celestial-dark-1.html',320,'missing-celestial');await scenario('fullscreen-maplibre.html',320,'context-loss');}
  fs.writeFileSync(path.join(dir,onlyFault?'fault-results.json':only?'targeted-results.json':smoke?'smoke-results.json':'browser-results.json'),JSON.stringify({results,externalRequests:0},null,2));
  console.log(JSON.stringify({offlineSkyPassed:results.length,externalRequests:0,actualGlCases:results.filter(r=>r.engine==='maplibre').length}));
 }finally{await browser.close();}
}
main().catch(error=>{console.error(error);process.exitCode=1;});
