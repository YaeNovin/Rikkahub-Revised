// Real production pages and the bundled ECharts SVG backend. No external resource requests.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/build/reports/scientific-renderers');
let chromium;try{({chromium}=require('playwright'));}catch(e){if(e.code!=='MODULE_NOT_FOUND')throw e;({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));}
function near(a,b,t=1e-7){assert(Math.abs(a-b)<t,`${a} != ${b}`);}
// Verify the painted error-bar shafts and both caps, rather than only the option data.
async function paintedErrorBars(page){
 return page.evaluate(()=>{
  const chart=document.getElementById('renderer').__scienceChart,option=chart.getOption();
  const lines=[...document.querySelectorAll('.science-chart svg path')].map(p=>{
   if(!/^M[-\d.]+ [-\d.]+L[-\d.]+ [-\d.]+$/.test(p.getAttribute('d')||''))return null;
   return p.getAttribute('d').match(/-?\d+(?:\.\d+)?/g).map(Number);
  }).filter(Boolean);
  let count=0;const missing=[];
  for(const series of option.series.filter(s=>s.type==='custom'))for(const d of series.data){
   const a=chart.convertToPixel({gridIndex:0},d.slice(0,2)),b=chart.convertToPixel({gridIndex:0},d.slice(2,4)),cap=d[4]===1?[4,0]:[0,4];
   const expected=[[...a,...b],[a[0]-cap[0],a[1]-cap[1],a[0]+cap[0],a[1]+cap[1]],[b[0]-cap[0],b[1]-cap[1],b[0]+cap[0],b[1]+cap[1]]];
   for(const e of expected){count++;if(!lines.some(l=>l.every((v,i)=>Math.abs(v-e[i])<.01)))missing.push(e);}
  }
  return {count,missing};
 });
}
const {gestures,openInfo,closeInfo}=require('./scientific-gesture-helpers.cjs');
let scenario='';
const fullscreenOnly=process.argv.includes('--fullscreen-only');
async function main(){
 const browser=await chromium.launch({headless:true,channel:'msedge'}),results=[],issues=[];
 try{
  const files=fs.readdirSync(dir).filter(n=>n.endsWith('.html')&&(!fullscreenOnly||n.startsWith('fullscreen')));
  assert.equal(files.length,fullscreenOnly?2:42,'Expected 40 inline and 2 fullscreen production fixtures');
  for(const name of files)for(const width of [320,412]){
   scenario=name+' @ '+width;
   const full=name.startsWith('fullscreen');
   const page=await browser.newPage({viewport:{width,height:full?820:280},isMobile:true,hasTouch:true}),remote=[],errors=[];
   page.on('pageerror',e=>errors.push(e.message));
   await page.route('**/*',async route=>{
    const url=new URL(route.request().url());
    if(url.origin!=='https://rikkahub.local'){remote.push(url.href);return route.abort();}
    let file;if(url.pathname==='/')file=path.join(dir,name);else if(url.pathname.startsWith('/assets/'))file=path.resolve(root,'app/src/main/assets',decodeURIComponent(url.pathname.slice(8)));
    if(!file||!fs.existsSync(file)||url.pathname!=='/'&&!file.startsWith(path.join(root,'app/src/main/assets')+path.sep))return route.fulfill({status:404,body:'missing'});
    const type={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.css':'text/css; charset=utf-8'}[path.extname(file)]||'application/octet-stream';
    return route.fulfill({path:file,contentType:type});
   });
   const started=performance.now();await page.goto('https://rikkahub.local/');
   await page.waitForFunction(()=>['ready','error'].includes(window.__rikkaRenderStatus));
   const readyMs=performance.now()-started,status=await page.evaluate(()=>window.__rikkaRenderStatus);
   if(name.startsWith('invalid')){assert.equal(status,'error');assert(await page.locator('#render-error').isVisible());}
   else{
    assert.equal(status,'ready',name+' '+await page.locator('#render-error').textContent());
    assert.equal(await page.locator('#renderer img,#renderer script,#renderer a,iframe').count(),0);
    assert.equal(await page.locator('.science-info').isVisible(),false);
    assert.equal(await page.locator('.science-controls').isVisible(),full);
    assert.equal(await page.locator('.science-table').count(),0,'Tables must remain lazy');
    assert(await page.locator('#renderer svg').count()>0);
    const contrast=await page.evaluate(()=>{const c=getComputedStyle(document.getElementById('renderer'));const lum=s=>{const v=s.match(/[\d.]+/g).slice(0,3).map(Number).map(v=>v/255).map(v=>v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4));return v[0]*.2126+v[1]*.7152+v[2]*.0722;};const fg=lum(c.color),bg=lum(getComputedStyle(document.body).backgroundColor);return (Math.max(fg,bg)+.05)/(Math.min(fg,bg)+.05);});
    assert(contrast>=4.5,name+' text contrast '+contrast);
    const kind=await page.locator('#renderer').getAttribute('data-renderer');
    if(kind==='scientific_chart'){
     const chart=await page.evaluate(()=>{const c=document.getElementById('renderer').__scienceChart,o=c.getOption();return {x:o.xAxis[0],y:o.yAxis[0],series:o.series.map(s=>({type:s.type,data:s.data,symbol:s.symbol,symbolRotate:s.symbolRotate})),height:c.getHeight()};});
     assert.equal(chart.height,340);
     if(name.startsWith('chart')){assert(chart.y.inverse);assert.equal(chart.series[0].data[1][1],null);assert.equal(chart.series[0].data[3][1],null);assert(chart.series.some(s=>s.type==='custom'));}
     if(name.startsWith('spectrum')){assert.equal(chart.y.type,'log');assert.equal(chart.x.type,'value');assert(chart.series.some(s=>s.symbol==='triangle'&&s.symbolRotate===180));}
     if(name.startsWith('literal'))assert((await page.locator('h2').textContent()).includes('<img src='));
     assert(await page.locator('.science-chart svg path').count()>0);
     const bars=await paintedErrorBars(page);assert.deepEqual(bars.missing,[],'Missing painted error bars');
     if(name.startsWith('chart')||name.startsWith('spectrum')||name.startsWith('dense-chart'))assert(bars.count>=3);
     const clippedLabels=await page.locator('.science-chart svg').evaluate(svg=>{const box=svg.getBoundingClientRect();return [...svg.querySelectorAll('text')].filter(t=>{const b=t.getBoundingClientRect();return b.width>0&&(b.left<box.left-1||b.right>box.right+1||b.top<box.top-1||b.bottom>box.bottom+1);}).map(t=>t.textContent);});
     assert.deepEqual(clippedLabels,[],'Axis labels outside chart');
    }else{
     const projection=await page.evaluate(()=>{const d={projection:'orthographic',center:{longitudeDeg:0,latitude:0},coordinates:{system:'equatorial'}};
      return {center:RikkaScience.project(0,0,d,400,400),east:RikkaScience.project(30,0,d,400,400),north:RikkaScience.project(0,30,d,400,400),back:RikkaScience.project(180,0,d,400,400),wrap:RikkaScience.wrap(359)};});
     near(projection.center.x,200);near(projection.center.y,200);assert(projection.east.x<200);assert(projection.north.y<200);assert(!projection.back.visible);near(projection.wrap,-1);
     if(name.startsWith('polar')){assert.equal(await page.locator('.star').count(),2);assert.equal(await page.locator('[data-star-id=b]').count(),0);}
     if(name.startsWith('seam')){
      const maxSegment=await page.locator('.sky-connection').evaluateAll(paths=>Math.max(0,...paths.flatMap(p=>{const segments=p.getAttribute('d').match(/[ML][^ML]+/g)||[];let last=null,out=[];for(const s of segments){const v=s.slice(1).trim().split(/\s+/).map(Number);if(s[0]==='L'&&last)out.push(Math.abs(v[0]-last[0]));last=v;}return out;})));
      assert(maxSegment<width/2,'Seam-spanning connection');
     }
    }
    if(full){
     await gestures(page);
     if(kind==='sky_map'){
      await page.locator('.star').first().tap();
      assert(await page.locator('.science-info').isVisible(),'A star tap must retain its target after pointer capture');
      assert((await page.locator('.science-selection').innerText()).includes('经度'));await closeInfo(page);
     }
    }
    await openInfo(page,full);
    assert((await page.locator('.science-meta').innerText()).includes('精度'));
    await page.locator('.science-sources summary').click();assert((await page.locator('.science-source-list').innerText()).includes('demo'));
    await page.locator('.science-sources summary').click();
    const tableSummary=page.locator('summary').filter({hasText:'原始数据 /'});
    await tableSummary.click();await page.waitForFunction(()=>document.querySelectorAll('.science-table tbody tr').length>0);
    if(name.startsWith('dense-chart'))assert.equal(await page.locator('.science-table tbody tr').count(),1500);
    if(name.startsWith('dense-sky'))assert.equal(await page.locator('.science-table tbody tr').count(),512);
    if(name.startsWith('polar')){await page.locator('.science-table button').filter({hasText:'背面示意'}).click();assert((await page.locator('.science-selection').innerText()).includes('投影外'));}
    if(name==='fullscreen.html')assert.equal(await page.locator('body').getAttribute('data-scientific-fullscreen'),'true');
    await tableSummary.click();await closeInfo(page);
    const beforeExport=await page.locator('#renderer svg').evaluateAll(nodes=>nodes.map(n=>({width:n.getBoundingClientRect().width,height:n.getBoundingClientRect().height})));
    if(full&&width===412)await page.screenshot({path:path.join(dir,name.replace('.html','-ui.png'))});
    const probe=fs.readFileSync(path.join(dir,'export-probe.js'),'utf8');
    const firstExport=JSON.parse(await page.evaluate(probe));assert(['layout','ready'].includes(firstExport.status));
    const secondExport=JSON.parse(await page.evaluate(probe));assert.equal(secondExport.status,'ready');
    assert(await page.locator('#renderer svg').evaluateAll(nodes=>nodes.every(n=>n.getBoundingClientRect().height>100)),'Export SVG was collapsed');
    const afterExport=await page.locator('#renderer svg').evaluateAll(nodes=>nodes.map(n=>({width:n.getBoundingClientRect().width,height:n.getBoundingClientRect().height})));
    assert.equal(afterExport.length,beforeExport.length);afterExport.forEach((size,i)=>{
     near(size.width,beforeExport[i].width,.5);near(size.height,beforeExport[i].height,.5);
    });
    if(kind==='scientific_chart')assert.deepEqual((await paintedErrorBars(page)).missing,[],'Export changed error bars');
    if(width===412&&['chart-dark-1.html','sky-dark-1.html','polar-light-1.html','spectrum-light-1.html','fullscreen.html','fullscreen-chart.html'].includes(name))await page.screenshot({path:path.join(dir,name.replace('.html','.png')),fullPage:true});
   }
   assert.deepEqual(remote,[],name);assert.deepEqual(errors,[],name);
   const metrics=await page.evaluate(()=>({domNodes:document.getElementsByTagName('*').length,jsHeapBytes:performance.memory?.usedJSHeapSize||null}));
   results.push({name,width,status,readyMs,...metrics});await page.close();
  }
  fs.writeFileSync(path.join(dir,fullscreenOnly?'fullscreen-results.json':'browser-results.json'),JSON.stringify({results,issues,externalRequests:0},null,2));
  console.log(JSON.stringify({passed:results.length,externalRequests:0,readyMsMax:Math.max(...results.map(r=>r.readyMs))}));
 }finally{await browser.close();}
}
main().catch(e=>{console.error(scenario,e);process.exitCode=1;});
