// Offline calligraphy audit, including actual ornamental raster bounds.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const root=path.resolve(__dirname,'..'),testPath=path.join(root,'web-ui/node_modules/@playwright/test');
const {chromium}=require(testPath);
// Reuse Playwright's bundled PNG reader; no global/package installation.
const coreEntry=require.resolve('playwright-core',{paths:[testPath]});
const {PNG}=require(path.join(path.dirname(coreEntry),'lib/utilsBundle.js'));
const dir=path.resolve(process.argv[2]||path.join(root,'build/latin-calligraphy-round4-20261205/report'));
const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
const escape=s=>String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
function inkBounds(bytes,dark){
 const png=PNG.sync.read(bytes),bg=dark?[23,24,28]:[250,249,246];
 let left=png.width,top=png.height,right=-1,bottom=-1,pixels=0;
 for(let y=0;y<png.height;y++)for(let x=0;x<png.width;x++){
  const offset=(y*png.width+x)*4;
  if(Math.max(...bg.map((c,i)=>Math.abs(png.data[offset+i]-c)))<=20)continue;
  left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);pixels++;
 }
 return {width:png.width,height:png.height,left,right,top,bottom,pixels};
}
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  assert.equal(data.profile,'latin-calligraphy-round4');assert.equal(data.fonts.length,2);
  for(const [index,font] of data.fonts.entries())for(const width of [320,440])for(const theme of ['light','dark'])for(const scale of [1,1.3]){
   const page=await browser.newPage({viewport:{width,height:960}});
   page.on('pageerror',e=>errors.push(String(e)));
   await page.route('**/*',route=>{
    const url=new URL(route.request().url());
    if(url.origin==='https://font-audit.local'&&url.pathname==='/fixture')return route.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(path.join(dir,`${index}-${theme}.html`))});
    if(url.origin==='https://font-audit.local'&&url.pathname==='/font')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(font.path)});
    remote.push(url.href);return route.abort();
   });
   await page.goto('https://font-audit.local/fixture');
   await page.evaluate(scale=>document.documentElement.style.setProperty('--audit-scale',String(scale)),scale);
   await page.evaluate(()=>document.fonts.ready);
   assert(await page.evaluate(()=>document.fonts.check('400 24px AuditFace')));
   const session=await page.context().newCDPSession(page);
   await session.send('DOM.enable');await session.send('CSS.enable');
   const dom=await session.send('DOM.getDocument'),glyphs={};
   for(const [label,info] of Object.entries({...font.samples,...font.sequences})){
    const selector=`[data-sample=${JSON.stringify(label)}]`;
    assert.equal(await page.locator(selector).textContent(),info.text,`${font.family} ${label}: Unicode changed`);
    const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
    glyphs[label]=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
   }
   for(const label of font.native_browser_labels){
    assert(glyphs[label].length>0);
    assert(glyphs[label].every(f=>f.isCustomFont&&font.postscript_names.includes(f.postScriptName)),`${font.family} ${label}: unexpected fallback ${JSON.stringify(glyphs[label])}`);
   }
   const probes=[];
   for(const state of font.visual_states){
    const locator=page.locator(`.ink-row[data-state="${state.id}"]`);
    await locator.scrollIntoViewIfNeeded();
    const box=await locator.boundingBox();assert(box);
    const metrics=await locator.evaluate(row=>{
     const text=row.querySelector('.ink-text'),style=getComputedStyle(text),rect=row.getBoundingClientRect();
     return {fontSize:parseFloat(style.fontSize),weight:style.fontWeight,synthesis:style.fontSynthesis,
       featureSettings:style.fontFeatureSettings,baseline:row.querySelector('.baseline').getBoundingClientRect().top-rect.top,
       advance:text.getBoundingClientRect().width,lineHeight:parseFloat(style.lineHeight),height:rect.height};
    });
    assert.equal(metrics.weight,'400');assert.equal(metrics.synthesis,'none');
    if(state.id!=='default')assert(metrics.featureSettings.includes(state.id));
    // Canvas measureText cannot select arbitrary ss01/salt features. Measure
    // the actual DOM pixels for each state and use HarfBuzz as a separate check.
    const hbInk=font.shaping.visual_states[state.id].baseline_probe.ink_em;
    assert(metrics.baseline-hbInk[3]*metrics.fontSize>=-1);
    assert(metrics.baseline-hbInk[1]*metrics.fontSize<=metrics.height+1);
    const clip={x:0,y:Math.floor(box.y),width,height:Math.ceil(box.y+box.height)-Math.floor(box.y)};
    const png=await page.screenshot({clip});
    const ink=inkBounds(png,theme==='dark');
    assert(Math.abs(ink.height-clip.height)<=1,'Probe screenshot must cover the complete visible line, allowing pixel rounding');
    const raster=`${index}-${width}-${theme}-${scale===1?'100':'130'}-${state.id}-ink.png`;
    fs.writeFileSync(path.join(dir,raster),png);
    assert(ink.pixels>0,`${font.family} ${state.id}: blank raster`);
    assert(ink.top>0&&ink.bottom<ink.height-1,`${font.family} ${state.id}: ink touches vertical crop edge ${JSON.stringify({ink,metrics,clip})}`);
    assert(ink.left>0&&ink.right<ink.width-1,`${font.family} ${state.id}: ink touches screen edge`);
    probes.push({state:state.id,...metrics,ink,raster,sha256:crypto.createHash('sha256').update(png).digest('hex')});
   }
   if(font.family==='Beau Rivage')assert.notEqual(probes.find(p=>p.state==='default').sha256,probes.find(p=>p.state==='ss01').sha256,'ss01 must change actual pixels');
   const layout=await page.evaluate(()=>({documentWidth:document.documentElement.scrollWidth,viewport:innerWidth,proseHeight:document.querySelector('.prose').getBoundingClientRect().height}));
   assert(layout.documentWidth<=width,`${font.family}: document overflows`);assert(layout.proseHeight>0);
   const screenshot=`${index}-${width}-${theme}-${scale===1?'100':'130'}.png`;
   await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
   results.push({family:font.family,width,theme,scale,textUnchanged:true,glyphs,probes,layout,screenshot});
   await session.detach();await page.close();
  }
  assert.equal(results.length,16);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,errors,remote},null,2));
  const gallery=data.fonts.map((f,index)=>`<section><h2>${escape(f.family)}</h2><div>${['light','dark'].map(theme=>`<a href="${index}-440-${theme}-100.png"><img src="${index}-440-${theme}-100.png"></a>`).join('')}</div></section>`).join('');
  fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><style>body{font:16px system-ui;background:#eee;margin:24px}section{max-width:1000px;margin:0 auto 32px}section>div{display:flex;gap:16px}a{width:48%}img{width:100%}</style><h1>第四轮 · 华丽书法</h1>${gallery}</html>`);
  const selected=['Beau Rivage','Mea Culpa'].map(name=>data.fonts.find(f=>f.family===name));
  const css=selected.map((f,i)=>`@font-face{font-family:Face${i};src:url('/font/${i}');font-weight:400;font-display:swap}`).join('');
  const comparison=`<!doctype html><html lang="zh"><meta charset="utf-8"><style>${css}*{box-sizing:border-box}body{margin:0;padding:28px;background:#e5e7eb;color:#20252c;font:16px system-ui}h1{font-size:26px;margin:0 0 8px}header p{font-size:14px;margin:0 0 20px}.grid{display:grid;grid-template-columns:repeat(2,1fr);gap:18px}section{padding:24px 36px;border-radius:14px}.light{background:#faf9f6;color:#222328}.dark{background:#17181c;color:#f3f0ec}h2{font-size:19px;margin:0 0 5px}small{font-size:12px;opacity:.7}.sample{font-size:36px;line-height:2.2;margin:4px 0;font-synthesis:none;letter-spacing:normal;overflow-wrap:anywhere}.small{font-size:25px}.body{font-size:16px}footer{font:12px/1.7 system-ui;opacity:.8}body>footer{font-size:14px;margin-top:18px}</style><header><h1>华丽书法 · 拉丁系列第四轮</h1><p>2026-12-05 · 原 TTF · 静态 400 · 深浅色与装饰状态 · 本机测字</p></header><div class="grid">${['light','dark'].flatMap(theme=>selected.map((f,i)=>`<section class="${theme}"><h2>${f.family}</h2><small>${escape(f.binary_versions[0].split(';')[0])}</small><div class="sample" style="font-family:Face${i},system-ui">Ava &amp; Rose</div><div class="sample" style="font-family:Face${i},system-ui;${i===0?'font-feature-settings:&quot;ss01&quot; 1':''}">${i===0?'Ava &amp; Rose':'Together Forever'}</div><footer>${i===0?'上：默认；下：ss01 装饰字形':'两行均为默认字形；没有 ss01 / salt'}</footer><div class="sample small" lang="en" style="font-family:Face${i},system-ui">Café, naïve, Ångström.</div><div class="sample small" lang="vi" style="font-family:Face${i},system-ui">Tiếng Việt: Trường, ắ ề ữ ộ.</div><div class="sample body" style="font-family:Face${i},system-ui">16px: A little calligraphic note.</div><footer>越南语声调 90/90 · 本轮古典拉丁样本完整</footer></section>`)).join('')}</div><footer>细笔画在小字号下辨认成本较高；更适合名字、题词、邀请卡与短诗。<br>保留正常字距与花体留白；两款均未接入应用。</footer></html>`;
  fs.writeFileSync(path.join(dir,'comparison.html'),comparison);
  const page=await browser.newPage({viewport:{width:1160,height:1300}});
  await page.route('**/*',route=>{
   const url=new URL(route.request().url());
   if(url.origin==='https://font-audit.local'&&url.pathname==='/comparison')return route.fulfill({contentType:'text/html; charset=utf-8',body:comparison});
   if(url.origin==='https://font-audit.local'&&/^\/font\/[01]$/.test(url.pathname))return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(selected[Number(url.pathname.split('/').pop())].path)});
   remote.push(url.href);return route.abort();
  });
  await page.goto('https://font-audit.local/comparison');await page.evaluate(()=>document.fonts.ready);assert.deepEqual(remote,[]);
  await page.screenshot({path:path.join(dir,'comparison.png'),fullPage:true});await page.close();
  console.log(JSON.stringify({files:2,pages:results.length,rasterProbes:results.reduce((n,r)=>n+r.probes.length,0),externalRequests:remote.length,errors:errors.length,browser:browser.version()}));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
