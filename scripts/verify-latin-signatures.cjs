// Actual local font identity, Unicode preservation and signature ink bounds.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const dir=path.resolve(process.argv[2]||path.join(root,'build/latin-signatures-round2-20261205/report'));
const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
const escape=text=>String(text).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  assert.equal(data.fonts.length,6);
  for(const [index,font] of data.fonts.entries())for(const theme of ['light','dark'])for(const scale of [1,1.3]){
   const page=await browser.newPage({viewport:{width:440,height:960}});
   page.on('pageerror',error=>errors.push(String(error)));
   await page.route('**/*',route=>{
    const url=new URL(route.request().url());
    if(url.origin==='https://font-audit.local'&&url.pathname==='/fixture')return route.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(path.join(dir,`${index}-${theme}.html`))});
    if(url.origin==='https://font-audit.local'&&url.pathname==='/font')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(font.path)});
    remote.push(url.href);return route.abort();
   });
   await page.goto('https://font-audit.local/fixture');
   await page.evaluate(scale=>document.documentElement.style.setProperty('--audit-scale',String(scale)),scale);
   await page.evaluate(()=>document.fonts.ready);
   assert(await page.evaluate(weight=>document.fonts.check(`${weight} 24px AuditFace`),font.instance_weight));
   const session=await page.context().newCDPSession(page);
   await session.send('DOM.enable');await session.send('CSS.enable');
   const dom=await session.send('DOM.getDocument'),glyphs={};
   for(const [label,caseInfo] of Object.entries({...font.samples,...font.sequences})){
    const selector=`[data-sample=${JSON.stringify(label)}]`;
    assert.equal(await page.locator(selector).textContent(),caseInfo.text,`${font.family}: ${label} changed Unicode`);
    const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
    glyphs[label]=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
   }
   for(const label of ['Western Latin','Signature','Vietnamese','Latin NFD','Vietnamese NFD']){
    assert(glyphs[label].length>0);
    const names=[...font.postscript_names,...font.variable_postscript_prefixes,...font.instance_postscript_names];
    assert(glyphs[label].every(face=>face.isCustomFont&&names.includes(face.postScriptName)),`${font.family} ${label} font identity: ${JSON.stringify(glyphs[label])}; expected ${JSON.stringify(names)}`);
   }
   const layout=await page.evaluate(()=>{
    const row=document.querySelector('.ink-row'),text=row.querySelector('.ink-text'),marker=row.querySelector('.baseline');
    const style=getComputedStyle(text),rect=row.getBoundingClientRect(),baseline=marker.getBoundingClientRect().top;
    const canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');
    ctx.font=`${style.fontWeight} ${style.fontSize} ${style.fontFamily}`;
    const m=ctx.measureText(text.textContent),baselineOffset=baseline-rect.top;
    const prose=document.querySelector('.prose'),ps=getComputedStyle(prose);
    return {font:ctx.font,weight:style.fontWeight,fontSynthesis:style.fontSynthesis,lineHeight:parseFloat(style.lineHeight),
      rowHeight:rect.height,baselineOffset,ascent:m.actualBoundingBoxAscent,descent:m.actualBoundingBoxDescent,
      inkTop:baselineOffset-m.actualBoundingBoxAscent,inkBottom:baselineOffset+m.actualBoundingBoxDescent,
      inkLeft:-m.actualBoundingBoxLeft,inkRight:m.actualBoundingBoxRight,advance:m.width,
      proseHeight:prose.getBoundingClientRect().height,proseLineHeight:ps.lineHeight,
      documentWidth:document.documentElement.scrollWidth,viewport:innerWidth};
   });
   assert.equal(layout.weight,String(font.instance_weight));assert.equal(layout.fontSynthesis,'none');
   assert(layout.inkTop>=-1,`${font.family} upper signature ink exceeds probe line`);
   assert(layout.inkBottom<=layout.rowHeight+1,`${font.family} lower signature ink exceeds probe line`);
   assert(layout.documentWidth<=layout.viewport,`${font.family} horizontal overflow`);
   assert(layout.proseHeight>0);
   const screenshot=`${index}-${theme}-${scale===1?'100':'130'}.png`;
   await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
   results.push({family:font.family,weight:font.instance_weight,theme,scale,textUnchanged:true,glyphs,layout,screenshot});
   await session.detach();await page.close();
  }
  assert.equal(results.length,24);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,errors,remote},null,2));
  const cards=data.fonts.map((font,index)=>`<section><h2>${escape(font.family)} ${font.instance_weight}</h2><div>${['light','dark'].map(theme=>`<a href="${index}-${theme}-100.png"><img src="${index}-${theme}-100.png"></a>`).join('')}</div></section>`).join('');
  fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><title>连笔与签名字体测字</title><style>body{font:16px system-ui;margin:24px;background:#eee}section{max-width:1000px;margin:0 auto 32px}section>div{display:flex;gap:16px}a{width:48%}img{width:100%;height:auto}</style><h1>第二轮 · 连笔与签名</h1>${cards}</html>`);
  // Same original binaries; no external CSS, web fonts or image downloads.
  const selected=['Dancing Script','Great Vibes','Alex Brush'].map(name=>data.fonts.find(f=>f.family===name&&f.instance_weight===400));
  const css=selected.map((f,i)=>`@font-face{font-family:Face${i};src:url('/font/${i}');font-weight:${f.css_weight_range};font-display:swap}`).join('');
  const notes=['400–700 可变字重；轻快连笔','新版 2025 字形；花体与替代字形较多','短升降部刷笔；较紧凑'];
  const comparison=`<!doctype html><html lang="zh"><meta charset="utf-8"><style>${css}*{box-sizing:border-box}body{margin:0;padding:28px;background:#e5e7eb;color:#20252c;font:16px system-ui}header h1{font-size:26px;margin:0 0 8px}header p{font-size:14px;margin:0 0 20px}.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:18px}section{padding:24px;border-radius:14px;overflow:visible}.light{background:#faf9f6;color:#222328}.dark{background:#17181c;color:#f3f0ec}h2{font-size:19px;margin:0 0 5px}small{font-size:12px;opacity:.7}.sample{font-size:34px;line-height:1.9;margin:12px 0;font-synthesis:none;letter-spacing:normal}.small{font-size:23px}.body{font-size:16px}footer{font:12px/1.7 system-ui;opacity:.8}body>footer{font-size:14px;margin-top:18px}</style><header><h1>连笔与签名字体 · 拉丁系列第二轮</h1><p>2026-12-05 · 实际 TTF · 字重 400 · 深浅色对照 · 本机测字</p></header><div class="grid">${['light','dark'].flatMap(theme=>selected.map((f,i)=>`<section class="${theme}"><h2>${f.family}</h2><small>${escape(f.binary_versions[0].split(';')[0])}</small><div class="sample" style="font-family:Face${i},system-ui">Ava Elizabeth<br>William &amp; Rose</div><div class="sample small" style="font-family:Face${i},system-ui" lang="vi">Café, naïve, Ångström.<br>Tiếng Việt: Trường, ắ ề ữ ộ.</div><div class="sample body" style="font-family:Face${i},system-ui">16px: A little handwritten note.</div><footer>${notes[i]}<br>原生越南语声调集合 90/90；并非完整 IPA 字库</footer></section>`)).join('')}</div><footer>Dancing Script 的 400 / 500 / 600 / 700 均已测；其他两款为静态 400。<br>建议词组或整词使用，避免逐字符换字体或增加字距；尚未打包到应用。</footer></html>`;
  fs.writeFileSync(path.join(dir,'comparison.html'),comparison);
  const page=await browser.newPage({viewport:{width:1320,height:1100}});
  await page.route('**/*',route=>{
   const url=new URL(route.request().url());
   if(url.origin==='https://font-audit.local'&&url.pathname==='/comparison')return route.fulfill({contentType:'text/html; charset=utf-8',body:comparison});
   if(url.origin==='https://font-audit.local'&&/^\/font\/[0-2]$/.test(url.pathname))return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(selected[Number(url.pathname.split('/').pop())].path)});
   remote.push(url.href);return route.abort();
  });
  await page.goto('https://font-audit.local/comparison');await page.evaluate(()=>document.fonts.ready);assert.deepEqual(remote,[]);
  await page.screenshot({path:path.join(dir,'comparison.png'),fullPage:true});await page.close();
  console.log(JSON.stringify({files:3,instances:6,pages:results.length,externalRequests:remote.length,errors:errors.length,browser:browser.version()}));
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
