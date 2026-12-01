// Production pages, real canvas bitmaps and fixed export code. Entirely offline.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),assets=path.join(root,'app/src/main/assets'),dir=path.join(root,'app/build/reports/renderer-interactions');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));}
(async()=>{const browser=await chromium.launch({channel:'msedge',headless:true}),results=[];
 try{for(const file of ['pattern-dark-full.html','pattern-light-full.html','echarts-dark-full.html']){
  const page=await browser.newPage({viewport:{width:412,height:780}}),external=[],errors=[];
  await page.route('**/*',route=>{const u=new URL(route.request().url());if(u.origin!=='https://rikkahub.local'){external.push(u.href);return route.abort();}
   const name=u.pathname==='/'?path.join(dir,file):path.join(assets,u.pathname.slice(8));
   return route.fulfill({path:name,contentType:u.pathname==='/'?'text/html':name.endsWith('.css')?'text/css':'text/javascript'});});
  await page.context().setOffline(true);page.on('pageerror',e=>errors.push(e.message));await page.goto('https://rikkahub.local/');await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');
  await page.waitForTimeout(1200);
  await page.evaluate(()=>{window.rikkaPrepareExport?.('snapshot');window.qaCanvases=[...document.querySelectorAll('canvas')].filter(c=>c.checkVisibility()&&c.getBoundingClientRect().bottom>0&&c.getBoundingClientRect().top<innerHeight);});
  const before=await page.evaluate(()=>qaCanvases.map(c=>({rect:c.getBoundingClientRect().toJSON(),uri:c.toDataURL()})));assert(before.length);
  await page.evaluate(fs.readFileSync(path.join(assets,'html/canvas-snapshot.js'),'utf8'));
  await page.evaluate(()=>window.rikkaCanvasSnapshot.prepare());assert.equal(await page.evaluate(()=>rikkaCanvasSnapshot.status),'ready');
  const images=await page.locator('img[data-rikka-canvas-snapshot]').evaluateAll(nodes=>nodes.map(n=>({rect:n.getBoundingClientRect().toJSON(),uri:n.src,loaded:n.complete&&n.naturalWidth>0})));
  assert.equal(images.length,before.length);images.forEach((image,i)=>{assert(image.loaded);assert(image.uri===before[i].uri,file+' stable bitmap payload');for(const key of ['x','y','width','height'])assert(Math.abs(image.rect[key]-before[i].rect[key])<1,file+' layout changed');});
  await page.evaluate(()=>{rikkaCanvasSnapshot.restore();window.rikkaFinishExport?.('snapshot');});
  assert(await page.evaluate(()=>qaCanvases.every(c=>c.isConnected)));assert.equal(await page.locator('img[data-rikka-canvas-snapshot]').count(),0);
  // Cancellation while decoding must not later reinsert an export-only image.
  await page.evaluate(async()=>{const job=rikkaCanvasSnapshot.prepare();rikkaCanvasSnapshot.restore();await job;});
  assert.equal(await page.locator('img[data-rikka-canvas-snapshot]').count(),0);assert.deepEqual(external,[]);assert.deepEqual(errors,[]);
  results.push({file,canvases:before.length,passed:true});await page.close();
 }fs.writeFileSync(path.join(dir,'canvas-snapshot-results.json'),JSON.stringify({results,externalRequests:0},null,2));console.log(JSON.stringify({canvasSnapshotCases:results.length,externalRequests:0}));}
 finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
