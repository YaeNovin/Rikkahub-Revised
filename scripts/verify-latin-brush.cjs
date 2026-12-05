// Offline third-round brush audit, actual font sources and Latin/Thai ink probes.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),{chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const dir=path.resolve(process.argv[2]||path.join(root,'build/latin-brush-round3-20261205/report'));
const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
const escape=text=>String(text).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  assert.equal(data.profile,'latin-brush-round3');assert.equal(data.fonts.length,3);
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
   assert(await page.evaluate(()=>document.fonts.check('400 24px AuditFace')),font.family+' failed to load');
   const session=await page.context().newCDPSession(page);
   await session.send('DOM.enable');await session.send('CSS.enable');
   const dom=await session.send('DOM.getDocument'),glyphs={};
   for(const [label,info] of Object.entries({...font.samples,...font.sequences})){
    const selector=`[data-sample=${JSON.stringify(label)}]`;
    assert.equal(await page.locator(selector).textContent(),info.text,`${font.family} ${label}: changed Unicode`);
    const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
    glyphs[label]=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
   }
   for(const label of font.native_browser_labels){
    assert(glyphs[label].length>0);
    assert(glyphs[label].every(f=>f.isCustomFont&&font.postscript_names.includes(f.postScriptName)),`${font.family} ${label}: unexpected source ${JSON.stringify(glyphs[label])}`);
   }
   const layout=await page.evaluate(()=>{
    const probes=[...document.querySelectorAll('.ink-row')].map(row=>{
     const text=row.querySelector('.ink-text'),style=getComputedStyle(text),rect=row.getBoundingClientRect();
     const baseline=row.querySelector('.baseline').getBoundingClientRect().top-rect.top;
     const ctx=document.createElement('canvas').getContext('2d');ctx.font=`${style.fontWeight} ${style.fontSize} ${style.fontFamily}`;
     const ink=ctx.measureText(text.textContent);
     return {text:text.textContent,weight:style.fontWeight,synthesis:style.fontSynthesis,fontSize:style.fontSize,
       lineHeight:style.lineHeight,height:rect.height,advance:ink.width,
       inkTop:baseline-ink.actualBoundingBoxAscent,inkBottom:baseline+ink.actualBoundingBoxDescent,
       inkLeft:-ink.actualBoundingBoxLeft,inkRight:ink.actualBoundingBoxRight};
    });
    return {probes,documentWidth:document.documentElement.scrollWidth,viewport:innerWidth,
      prose:[...document.querySelectorAll('.prose')].map(p=>({height:p.getBoundingClientRect().height,lineHeight:getComputedStyle(p).lineHeight}))};
   });
   for(const probe of layout.probes){
    assert.equal(probe.weight,'400');assert.equal(probe.synthesis,'none');
    assert(probe.inkTop>=-1,`${font.family}: ink extends above probe line`);
    assert(probe.inkBottom<=probe.height+1,`${font.family}: ink extends below probe line`);
   }
   assert(layout.documentWidth<=width,`${font.family}: horizontal overflow ${width}`);
   assert(layout.prose.every(p=>p.height>0));
   const screenshot=`${index}-${width}-${theme}-${scale===1?'100':'130'}.png`;
   await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
   results.push({family:font.family,width,theme,scale,textUnchanged:true,glyphs,layout,screenshot});
   await session.detach();await page.close();
  }
  assert.equal(results.length,24);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,errors,remote},null,2));
  const gallery=data.fonts.map((font,index)=>`<section><h2>${escape(font.family)}</h2><div>${['light','dark'].map(theme=>`<a href="${index}-440-${theme}-100.png"><img src="${index}-440-${theme}-100.png"></a>`).join('')}</div></section>`).join('');
  fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><style>body{font:16px system-ui;background:#eee;margin:24px}section{max-width:1000px;margin:0 auto 32px}section>div{display:flex;gap:16px}a{width:48%}img{width:100%}</style><h1>第三轮 · 刷笔与记号笔</h1>${gallery}</html>`);
  const selected=['Sriracha','Caveat Brush','Courgette'].map(name=>data.fonts.find(f=>f.family===name));
  const css=selected.map((f,i)=>`@font-face{font-family:Face${i};src:url('/font/${i}');font-weight:400;font-display:swap}`).join('');
  const notes=['越南语 90/90 · 泰文 87/87','越南语 14/90 · 泰文使用系统回退','越南语 2/90 · 泰文使用系统回退'];
  const comparison=`<!doctype html><html lang="zh"><meta charset="utf-8"><style>${css}*{box-sizing:border-box}body{margin:0;padding:28px;background:#e5e7eb;color:#20252c;font:16px system-ui}h1{font-size:26px;margin:0 0 8px}header p{font-size:14px;margin:0 0 20px}.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:18px}section{padding:24px;border-radius:14px}.light{background:#faf9f6;color:#222328}.dark{background:#17181c;color:#f3f0ec}h2{font-size:19px;margin:0 0 5px}small{font-size:12px;opacity:.7}.sample{font-size:32px;line-height:1.9;margin:12px 0;font-synthesis:none;letter-spacing:normal;overflow-wrap:anywhere}.small{font-size:23px}.body{font-size:16px}footer{font:12px/1.7 system-ui;opacity:.8}body>footer{font-size:14px;margin-top:18px}</style><header><h1>刷笔与记号笔 · 拉丁系列第三轮</h1><p>2026-12-05 · 实际 TTF · 静态 400 · 深浅色对照 · 本机测字</p></header><div class="grid">${['light','dark'].flatMap(theme=>selected.map((f,i)=>`<section class="${theme}"><h2>${f.family}</h2><small>${escape(f.binary_versions[0].split(';')[0])}</small><div class="sample" style="font-family:Face${i},system-ui">Brush &amp; Notes<br>Hello, tomorrow!</div><div class="sample small" lang="en" style="font-family:Face${i},system-ui">Café, naïve, Ångström.</div><div class="sample small" lang="vi" style="font-family:Face${i},system-ui">Tiếng Việt: Trường, ắ ề ữ ộ.</div><div class="sample small" lang="th" style="font-family:Face${i},system-ui">ภาษาไทย: กิ่ กุ้ น้ำ ญู</div><div class="sample body" style="font-family:Face${i},system-ui">16px: A little handwritten note.</div><footer>${notes[i]}<br>缺字由系统补充，不等于该字体原生支持</footer></section>`)).join('')}</div><footer>三款均完整覆盖本轮西欧、中东欧、土耳其与波罗的海参考集合；仍有额外字符缺口。<br>Caveat Brush 与应用已有 Caveat 是不同字体；本轮三款均未接入应用。</footer></html>`;
  fs.writeFileSync(path.join(dir,'comparison.html'),comparison);
  const page=await browser.newPage({viewport:{width:1320,height:1200}});
  await page.route('**/*',route=>{
   const url=new URL(route.request().url());
   if(url.origin==='https://font-audit.local'&&url.pathname==='/comparison')return route.fulfill({contentType:'text/html; charset=utf-8',body:comparison});
   if(url.origin==='https://font-audit.local'&&/^\/font\/[0-2]$/.test(url.pathname))return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(selected[Number(url.pathname.split('/').pop())].path)});
   remote.push(url.href);return route.abort();
  });
  await page.goto('https://font-audit.local/comparison');await page.evaluate(()=>document.fonts.ready);assert.deepEqual(remote,[]);
  await page.screenshot({path:path.join(dir,'comparison.png'),fullPage:true});await page.close();
  console.log(JSON.stringify({files:3,pages:results.length,externalRequests:remote.length,errors:errors.length,browser:browser.version()}));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
