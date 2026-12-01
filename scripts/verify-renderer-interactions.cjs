// Render every registered WebView route from production Kotlin fixtures, offline.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/renderer-interactions'),assets=path.join(root,'app/src/main/assets');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));}
const cameraTypes=new Set(['svg','mermaid','railroad','wavedrom','graphviz','smiles']);
const only=process.argv.find(s=>s.startsWith('--case='))?.slice(7);
const report=[];
async function main(){
 const browser=await chromium.launch({channel:'msedge',headless:true,args:['--enable-unsafe-swiftshader']});
 const catalog=JSON.parse(fs.readFileSync(path.join(dir,'catalog.json')));assert.equal(catalog.length,31);
 try{
  const all=fs.readdirSync(dir).filter(n=>n.endsWith('.html'));assert.equal(all.length,108);
  const files=all.filter(n=>!only||n===only);assert(files.length);
  for(const file of files){
   const id=file.split(/-(?:dark|light)-/)[0],full=file.endsWith('-full.html'),width=file.includes('-light-')?320:412;
   const context=await browser.newContext({viewport:{width,height:full?760:320},isMobile:true,hasTouch:true}),errors=[],external=[];
   await context.route('**/*',route=>{
    const u=new URL(route.request().url());if(u.origin!=='https://rikkahub.local'){external.push(u.href);return route.abort();}
    const name=u.pathname==='/'?path.join(dir,file):u.pathname.startsWith('/assets/')?path.resolve(assets,decodeURIComponent(u.pathname.slice(8))):null;
    if(!name||u.pathname!=='/'&&!name.startsWith(assets+path.sep)||!fs.existsSync(name))return route.fulfill({status:404,body:'missing'});
    const type={'.html':'text/html','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.wasm':'application/wasm','.json':'application/json','.woff2':'font/woff2'}[path.extname(name)]||'text/plain';
    return route.fulfill({path:name,contentType:type});
   });
   await context.setOffline(true);const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));
   try{
    await page.goto('https://rikkahub.local/');await page.waitForFunction(()=>['ready','error'].includes(window.__rikkaRenderStatus),null,{timeout:25000});
    assert.equal(await page.evaluate(()=>window.__rikkaRenderStatus),'ready',file+' '+await page.locator('#render-error,#error').allTextContents());
    const iconButtons=await page.locator('.rikka-icon-button').evaluateAll(nodes=>nodes.map(n=>({label:n.getAttribute('aria-label'),text:n.textContent,icon:n.querySelectorAll('svg').length,size:Math.min(n.getBoundingClientRect().width,n.getBoundingClientRect().height),visible:!!n.getClientRects().length})));
    assert(iconButtons.every(b=>b.label&&b.text===''&&b.icon===1),'Icon-only controls retain labels');
    assert(iconButtons.filter(b=>b.visible).every(b=>b.size>=44),'Minimum touch target');
    for(const controls of await page.locator('#controls,.score-pager,.tracery-controls,.science-controls,.leaflet-control-zoom').all())assert.equal(await controls.isVisible(),full,file+' controls are fullscreen-only');
    if(full&&await page.locator('.score-pager').count()){
     assert((await page.locator('.score-pager').boundingBox()).height<=44.1,file+' compact pager');
     const borders=await page.locator('.score-pager button').evaluateAll(nodes=>nodes.map(n=>getComputedStyle(n).borderWidth));assert(borders.every(w=>w==='0px'),'Borderless score buttons');
    }
    if(full&&cameraTypes.has(id)){
     const scene=page.locator('#renderer,#diagram-container,#rikkahub-pan-scene').first();await scene.waitFor();
     assert.equal(await scene.getAttribute('tabindex'),'0');await scene.focus();
     await page.keyboard.press('+');let transform=await scene.evaluate(n=>n.style.transform);assert(transform.includes('scale(1.25)'),file);
     await page.keyboard.press('ArrowRight');assert.notEqual(await scene.evaluate(n=>n.style.transform),transform);
     await page.keyboard.press('Home');assert.equal(await scene.evaluate(n=>n.style.transform),'');
     await page.mouse.move(width/2,500);await page.mouse.wheel(0,-100);assert((await scene.evaluate(n=>n.style.transform)).includes('scale('));
     await page.evaluate(()=>window.rikkaResetPan());
     await page.evaluate(()=>window.rikkaZoomPan(1.5));assert((await scene.evaluate(n=>n.style.transform)).includes('scale(1.5)'));
     await page.evaluate(()=>window.rikkaResetPan());
    }
    if(id==='echarts')assert.equal(await page.evaluate(()=>echarts.getInstanceByDom(document.getElementById('renderer')).getOption().toolbox[0].show),full,'ECharts toolbox is fullscreen-only');
    if(['echarts','vega','leaflet'].includes(id)){
     assert.equal(await page.locator('#renderer').getAttribute('data-rikka-interaction'),'native');
     assert.equal(await page.locator('#renderer').evaluate(n=>n.style.transform),'');
     assert.equal(await page.evaluate(()=>typeof window.rikkaResetPan),'function');
     if(full)await page.evaluate(()=>window.rikkaResetPan());
    }
    if(id==='echarts-controls.html'){
     const chart=()=>page.evaluate(()=>{const c=echarts.getInstanceByDom(document.getElementById('renderer'));return {legend:c.getOption().legend[0].selected,zoom:c.getOption().dataZoom[0].start};});
     // Exercise ECharts' real hit-test and click path using its computed component bounds.
     const hit=await page.evaluate(()=>{const c=echarts.getInstanceByDom(document.getElementById('renderer')),v=c.getViewOfComponentModel(c.getModel().getComponent('legend')),b=v.group.getBoundingRect(),p=v.group.transformCoordToGlobal(b.x+16,b.y+b.height/2),r=c.getZr().painter.getViewportRoot().getBoundingClientRect();return {x:r.left+p[0],y:r.top+p[1]};});
     await page.touchscreen.tap(hit.x,hit.y);assert.equal((await chart()).legend.One,false,'Native legend tap must toggle');
     await page.evaluate(()=>window.rikkaZoomPan(2));assert((await chart()).zoom>0,'Zoom control must change data range');
     await page.evaluate(()=>echarts.getInstanceByDom(document.getElementById('renderer')).dispatchAction({type:'dataZoom',start:35,end:100}));assert((await chart()).zoom>=35);
     await page.evaluate(()=>window.rikkaResetPan());assert.notEqual((await chart()).legend.One,false);assert.equal((await chart()).zoom,0);
     const disposed=await page.evaluate(()=>{const c=echarts.getInstanceByDom(document.getElementById('renderer'));window.dispatchEvent(new Event('pagehide'));return c.isDisposed();});assert(disposed,'Chart must dispose on pagehide');
    }
    if(id==='vega-selection.html'){
     const bars=page.locator('.mark-rect path');assert.equal(await bars.count(),2);await bars.first().tap();
     const colors=await bars.evaluateAll(nodes=>nodes.map(n=>n.getAttribute('fill')));assert.notEqual(colors[0],colors[1],'Native Vega tap must update selection');
     await page.evaluate(()=>window.rikkaResetPan());await page.waitForFunction(()=>new Set([...document.querySelectorAll('.mark-rect path')].map(n=>n.getAttribute('fill'))).size===1);
    }
    if(id==='leaflet'&&full){
     const marker=page.locator('.leaflet-overlay-pane path').last();
     const before=await marker.getAttribute('d');
     await page.locator('.leaflet-control-zoom-in').click();await page.waitForTimeout(400);
     assert.equal(await page.locator('#renderer').evaluate(n=>n.style.transform),'','Map zoom must not transform the outer scene');
     await page.evaluate(()=>window.rikkaResetPan());await page.waitForTimeout(300);
     assert.equal(await marker.getAttribute('d'),before,'Map reset must restore its initial framing');
    }
    if(id==='tracery'){
     await page.evaluate(()=>window.rikkaPrepareExport('snapshot'));assert.equal(await page.locator('.tracery-controls').isVisible(),false);
     await page.evaluate(()=>window.rikkaFinishExport('snapshot'));assert.equal(await page.locator('.tracery-controls').isVisible(),full);
     if(full)await page.getByRole('button',{name:'再来一组',exact:true}).click();await page.waitForFunction(()=>document.getElementById('renderer').dataset.status==='ready'&&window.__rikkaRenderStatus==='ready');
    }
    if(full&&['scientific_chart','sky_map'].includes(id)){
     const view=page.locator('.science-viewport');await view.focus();const before=await view.evaluate(n=>n.__scienceTransform.scale);
     await page.keyboard.press('+');assert((await view.evaluate(n=>n.__scienceTransform.scale))>before);await page.keyboard.press('Home');
     if(id==='sky_map'){
      await page.getByRole('button',{name:'图表信息',exact:true}).click();
      await page.locator('.science-info summary').filter({hasText:'原始数据 /'}).click();
      const target=page.locator('.science-table button').first(),label=(await target.getAttribute('aria-label')).replace(/^查看 /,'');
      assert.equal(await target.textContent(),'');await target.click();assert((await page.locator('.science-selection').textContent()).includes(label));
      await page.evaluate(()=>document.querySelector('.science-info').close());
     }
    }
    if(full&&['pattern','sigil'].includes(id)){
     const initialZoom=await page.evaluate(()=>window.rikkaRenderDiagnostics().camera.zoom);
     await page.getByRole('button',{name:'放大',exact:true}).click();assert((await page.evaluate(()=>window.rikkaRenderDiagnostics().camera.zoom))>initialZoom);
     await page.getByRole('button',{name:'重置',exact:true}).click();assert.equal(await page.evaluate(()=>window.rikkaRenderDiagnostics().camera.zoom),initialZoom);
     const before=await page.evaluate(()=>window.rikkaRenderDiagnostics().active);await page.evaluate(()=>window.rikkaPrepareExport('snapshot'));
     assert.equal(await page.evaluate(()=>window.rikkaRenderDiagnostics().active),false);await page.evaluate(()=>window.rikkaFinishExport('snapshot'));
     assert.equal(await page.evaluate(()=>window.rikkaRenderDiagnostics().active),before,'Snapshot must restore playback state');
    }
    assert.deepEqual(external,[],file+' external request');assert.deepEqual(errors,[],file+' runtime errors');
    if(full&&['mermaid','railroad','wavedrom','graphviz','smiles','sky_map'].includes(id)&&file.includes('-dark-'))await page.screenshot({path:path.join(dir,file.replace('.html','.png'))});
    report.push({file,id,full,passed:true,externalRequests:0});
    if(report.length%12===0)console.log('PASS renderer interaction pages:',report.length);
   }catch(e){await page.screenshot({path:path.join(dir,'failure.png')}).catch(()=>{});throw Error(file+': '+e.stack);}
   finally{await context.close();}
  }
  fs.writeFileSync(path.join(dir,only?'targeted-results.json':'browser-results.json'),JSON.stringify({registered:31,native:catalog.filter(x=>x.route==='compose').map(x=>x.id),results:report,externalRequests:0},null,2));
  console.log(JSON.stringify({registeredRenderers:31,browserCases:report.length,externalRequests:0}));
 }finally{await browser.close();}
}
main().catch(e=>{console.error(e);process.exitCode=1;});
