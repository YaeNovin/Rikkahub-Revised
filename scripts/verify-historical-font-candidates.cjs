// Local rounds 6/7 fixtures, original font sources, Unicode and real pixels.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const root=path.resolve(__dirname,'..'),testPath=path.join(root,'web-ui/node_modules/@playwright/test');
const {chromium}=require(testPath),coreEntry=require.resolve('playwright-core',{paths:[testPath]});
const {PNG}=require(path.join(path.dirname(coreEntry),'lib/utilsBundle.js'));
const dir=path.resolve(process.argv[2]);const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
function inkBounds(bytes,dark){const p=PNG.sync.read(bytes),bg=dark?[23,24,28]:[250,249,246];let left=p.width,right=-1,top=p.height,bottom=-1,pixels=0;
 for(let y=0;y<p.height;y++)for(let x=0;x<p.width;x++){const k=(y*p.width+x)*4;if(Math.max(...bg.map((c,i)=>Math.abs(p.data[k+i]-c)))<=20)continue;
  left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);pixels++;}return {width:p.width,height:p.height,left,right,top,bottom,pixels};}
const fontMatches=(face,font)=>face.isCustomFont&&(font.postscript_names.includes(face.postScriptName)||font.variable_ps_prefixes.some(prefix=>face.postScriptName.startsWith(prefix)));
const escape=s=>String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
async function platformFonts(page,selector){const session=await page.context().newCDPSession(page);try{await session.send('DOM.enable');await session.send('CSS.enable');const dom=await session.send('DOM.getDocument');const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});return (await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;}finally{await session.detach();}}
const afterPaint=page=>page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));

async function round6(browser){
 const results=[],remote=[],errors=[];
 for(const profile of data.profiles){const partner=data.partners[profile.partner_index];
  for(const width of [320,440])for(const theme of ['light','dark'])for(const scale of [1,1.3]){
   const page=await browser.newPage({viewport:{width,height:960}});page.on('pageerror',e=>errors.push(String(e)));
   await page.route('**/*',route=>{const u=new URL(route.request().url());
    if(u.origin==='https://font-audit.local'&&u.pathname==='/fixture')return route.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(path.join(dir,`${profile.id}-${theme}.html`))});
    if(u.origin==='https://font-audit.local'&&u.pathname==='/henta')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(data.hentaigana.path)});
    if(u.origin==='https://font-audit.local'&&u.pathname==='/partner')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(partner.path)});
    remote.push(u.href);return route.abort();});
   await page.goto('https://font-audit.local/fixture');await page.evaluate(scale=>document.documentElement.style.setProperty('--audit-scale',String(scale)),scale);await page.evaluate(()=>document.fonts.ready);
   const glyphs={};for(const label of ['mixed','henta','modern','dakuten','ruby','archaic','ivs','nfd','all-henta'])glyphs[label]=await platformFonts(page,`[data-sample="${label}"]`);
   assert(glyphs.henta.length>0&&glyphs.henta.every(f=>fontMatches(f,data.hentaigana)),`Historical glyph source ${partner.file}`);
   assert(glyphs['all-henta'].every(f=>fontMatches(f,data.hentaigana)),'All 286 must draw with Noto Hentaigana');
   assert(glyphs.modern.length>0&&glyphs.modern.every(f=>fontMatches(f,partner)),`Modern text must draw with ${partner.file}`);
   assert.equal(await page.locator('[data-sample="henta"]').textContent(),'𛀆𛀇𛀈𛀉');
   assert.equal(await page.locator('[data-sample="mixed"]').textContent(),'古い仮名𛀆𛀇𛀈𛀉と漢字を比べる。ゐゑヰヱ。');
   assert.equal(await page.locator('[data-sample="ivs"]').textContent(),'辻\u{E0100} 葛\u{E0100} 𠮷');
   assert.equal(await page.locator('[data-sample="nfd"]').textContent(),'か\u3099 は\u309a');
   const cells=await page.locator('.henta-cell').allTextContents();assert.equal(cells.length,286);for(let i=0;i<cells.length;i++)assert.equal(cells[i],String.fromCodePoint(0x1b001+i));
   await page.locator('[data-sample="mixed"]').selectText();assert.equal(await page.evaluate(()=>getSelection().toString()),'古い仮名𛀆𛀇𛀈𛀉と漢字を比べる。ゐゑヰヱ。');await page.evaluate(()=>getSelection().removeAllRanges());
   const vertical=await page.locator('.vertical').evaluate(node=>{const r=node.getBoundingClientRect(),wrap=node.parentElement,style=getComputedStyle(node);const before=wrap.scrollLeft;wrap.scrollLeft=-100;const after=wrap.scrollLeft;return {height:r.height,width:r.width,writingMode:style.writingMode,orientation:style.textOrientation,scrollWidth:wrap.scrollWidth,clientWidth:wrap.clientWidth,before,after,rubyCount:node.querySelectorAll('ruby').length,tcy:getComputedStyle(node.querySelector('.tcy')).textCombineUpright};});
   assert.equal(vertical.writingMode,'vertical-rl');assert.equal(vertical.tcy,'all');assert(vertical.rubyCount>=3);
   if(vertical.scrollWidth>vertical.clientWidth+1)assert.notEqual(vertical.after,vertical.before,'Vertical content must horizontally scroll');
   // Capture both start/end of the vertical reading pane for visual review.
   await page.locator('.vertical-scroll').evaluate(n=>n.scrollLeft=0);
   const verticalFile=`${profile.id}-${width}-${theme}-${scale===1?'100':'130'}-vertical.png`;
   await page.locator('.vertical-scroll').screenshot({path:path.join(dir,verticalFile)});
   await page.locator('.vertical-scroll').evaluate(n=>n.scrollLeft=-n.scrollWidth);
   const verticalEnd=`${profile.id}-${width}-${theme}-${scale===1?'100':'130'}-vertical-end.png`;
   await page.locator('.vertical-scroll').screenshot({path:path.join(dir,verticalEnd)});
   const probe=page.locator('.boundary');await probe.scrollIntoViewIfNeeded();const box=await probe.boundingBox();assert(box);
   const metrics=await probe.evaluate(n=>{const text=n.querySelector('.ink-text'),style=getComputedStyle(text),rect=n.getBoundingClientRect();return {fontSize:parseFloat(style.fontSize),variation:style.fontVariationSettings,synthesis:style.fontSynthesis,height:rect.height,baseline:n.querySelector('.baseline').getBoundingClientRect().top-rect.top};});
   assert(metrics.variation.includes(String(profile.henta_weight)));assert.equal(metrics.synthesis,'none');
   const png=await page.screenshot({clip:{x:0,y:Math.floor(box.y),width,height:Math.ceil(box.y+box.height)-Math.floor(box.y)}});const ink=inkBounds(png,theme==='dark');
   assert(ink.pixels>0&&ink.top>0&&ink.bottom<ink.height-1&&ink.left>0&&ink.right<ink.width-1,`Historical dakuten crop ${partner.file} ${JSON.stringify(ink)}`);
   const layout=await page.evaluate(()=>({documentWidth:document.documentElement.scrollWidth,viewport:innerWidth}));assert(layout.documentWidth<=width,`${partner.file} page overflow`);
   const screenshot=`${profile.id}-${width}-${theme}-${scale===1?'100':'130'}.png`;await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
   results.push({profile:profile.id,partner:partner.file,hentaWeight:profile.henta_weight,strategy:profile.strategy,width,theme,scale,glyphs,vertical,metrics,ink,layout,screenshot,verticalFile,verticalEnd});
   await page.close();
  }
  if((profile.id+1)%8===0)console.log(JSON.stringify({round:6,profilesComplete:profile.id+1,pages:results.length}));
 }
 assert.equal(results.length,256);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
 return {browser:browser.version(),results,remote,errors};
}

async function round7(browser){
 const results=[],remote=[],errors=[];
 for(const profile of data.profiles){const font=data.fonts[profile.id],babel=font.family==='BabelStone Runic';
  for(const width of [320,440])for(const theme of ['light','dark'])for(const scale of [1,1.3]){
   const page=await browser.newPage({viewport:{width,height:960}});page.on('pageerror',e=>errors.push(String(e)));
   await page.route('**/*',route=>{const u=new URL(route.request().url());
    if(u.origin==='https://font-audit.local'&&u.pathname==='/fixture')return route.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(path.join(dir,`${profile.id}-${theme}.html`))});
    if(u.origin==='https://font-audit.local'&&u.pathname==='/font')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(font.path)});
    remote.push(u.href);return route.abort();});
   await page.goto('https://font-audit.local/fixture');await page.evaluate(scale=>document.documentElement.style.setProperty('--audit-scale',String(scale)),scale);await page.evaluate(()=>document.fonts.ready);
   const glyphs={};for(const label of ['bind','unknown','Latin reference','Mixed preservation','Unspecified variation','all-runes'])glyphs[label]=await platformFonts(page,`[data-sample="${label}"]`);
   for(const label of ['bind','unknown','all-runes'])assert(glyphs[label].length>0&&glyphs[label].every(f=>fontMatches(f,font)),`${font.family}: rune font identity`);
   assert.equal(glyphs['all-runes'].reduce((n,f)=>n+f.glyphCount,0),89);
   // Chromium counts the zero-ink ZWJ glyph on unjoined sequences as well.
   assert.equal(glyphs.bind.reduce((n,f)=>n+f.glyphCount,0),babel?1:3);
   assert.equal(glyphs.unknown.reduce((n,f)=>n+f.glyphCount,0),3);
   const bindings=[];
   for(let i=0;i<data.declared_binds.length;i++){
    const selector=`.joined[data-bind="${i}"]`,expected=data.declared_binds[i].text;
    assert.equal(await page.locator(selector).textContent(),expected);
    const joined=await platformFonts(page,selector),plain=await platformFonts(page,`[data-plain="${i}"]`);
    assert(joined.length>0&&joined.every(f=>fontMatches(f,font)));
    assert.equal(joined.reduce((n,f)=>n+f.glyphCount,0),babel?1:3,`${font.family} bind ${i}`);
    assert(plain.length>0&&plain.every(f=>fontMatches(f,font)));assert.equal(plain.reduce((n,f)=>n+f.glyphCount,0),2);
    const control=page.locator(selector);
    await control.evaluate(n=>n.style.fontFeatureSettings='"liga" 0');await afterPaint(page);const off=await platformFonts(page,selector);assert.equal(off.reduce((n,f)=>n+f.glyphCount,0),3);await control.evaluate(n=>n.style.fontFeatureSettings='');
    await control.evaluate(n=>n.textContent=n.textContent.replaceAll('\u200d','\u200c'));await afterPaint(page);const zwnj=await platformFonts(page,selector);assert.equal(zwnj.reduce((n,f)=>n+f.glyphCount,0),3);await control.evaluate((n,text)=>n.textContent=text,expected);
    const plainText=await page.locator(selector).evaluate(n=>n.nextElementSibling.textContent);
    assert.equal(plainText,expected.replaceAll('\u200d',''));
    bindings.push({index:i,text:expected,joined,plain,off,zwnj,plainText});
   }
   const cells=await page.locator('.rune-cell').allTextContents();assert.equal(cells.join(''),font.shaping.cases['Runic assigned inventory'].text);
   for(const label of ['bind','unknown','Mixed preservation']){
    const node=page.locator(`[data-sample="${label}"]`),original=await node.textContent();await node.selectText();
    assert.equal(await page.evaluate(()=>getSelection().toString()),original);await page.evaluate(()=>getSelection().removeAllRanges());
   }
   const directions=await page.locator('[data-dir]').evaluateAll(nodes=>nodes.map(n=>{const child=n.querySelector('bdo')||n,text=child.firstChild;return {mode:n.dataset.dir,text:text.textContent,unicodeBidi:getComputedStyle(child).unicodeBidi,direction:getComputedStyle(child).direction,positions:Array.from(text.textContent,(_,i)=>{const r=document.createRange();r.setStart(text,i);r.setEnd(text,i+1);return r.getBoundingClientRect().x;})};}));
   for(const row of directions){assert.equal(row.text,'ᚠᚢᚦᚨᚱᚲ');const increasing=['ltr','rtl-base'].includes(row.mode);assert(row.positions.every((x,i)=>!i||(increasing?x>row.positions[i-1]:x<row.positions[i-1])),`${font.family} ${row.mode} visual order`);}
   // Toggle on the same DOM node at the same raster location, so subpixel scroll
   // differences between two separate rows cannot masquerade as glyph mirroring.
   const mirror=page.locator('[data-dir="rtl-override"]');await mirror.scrollIntoViewIfNeeded();
   const mirrorOn=await mirror.screenshot();await mirror.evaluate(n=>n.style.fontFeatureSettings='"rtlm" 0');const mirrorOff=await mirror.screenshot();await mirror.evaluate(n=>n.style.fontFeatureSettings='');
   const digest=b=>crypto.createHash('sha256').update(PNG.sync.read(b).data).digest('hex');
   const mirrorPixels={enabled:digest(mirrorOn),disabled:digest(mirrorOff),different:digest(mirrorOn)!==digest(mirrorOff)};
   assert.equal(mirrorPixels.different,babel,`${font.family} rtlm raster`);
   fs.writeFileSync(path.join(dir,`${profile.id}-${width}-${theme}-${scale}-rtl.png`),mirrorOn);
   fs.writeFileSync(path.join(dir,`${profile.id}-${width}-${theme}-${scale}-rtl-off.png`),mirrorOff);
   const probe=page.locator('.clip-probe');await probe.scrollIntoViewIfNeeded();const box=await probe.boundingBox();assert(box);
   const metrics=await probe.evaluate(n=>{const r=n.getBoundingClientRect(),s=getComputedStyle(n);return {fontSize:parseFloat(s.fontSize),height:r.height,baseline:n.querySelector('.baseline').getBoundingClientRect().top-r.top,synthesis:s.fontSynthesis};});assert.equal(metrics.synthesis,'none');
   const bytes=await page.screenshot({clip:{x:0,y:Math.floor(box.y),width,height:Math.ceil(box.y+box.height)-Math.floor(box.y)}}),ink=inkBounds(bytes,theme==='dark');
   assert(ink.pixels>0&&ink.top>0&&ink.bottom<ink.height-1&&ink.left>0&&ink.right<ink.width-1,`${font.family} ink crop ${JSON.stringify(ink)}`);
   const layout=await page.evaluate(()=>({documentWidth:document.documentElement.scrollWidth,viewport:innerWidth}));assert(layout.documentWidth<=width,'Runic page overflow');
   const screenshot=`${profile.id}-${width}-${theme}-${scale===1?'100':'130'}.png`;await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
   results.push({profile:profile.id,family:font.family,width,theme,scale,glyphs,bindings,directions,mirrorPixels,metrics,ink,layout,screenshot});await page.close();
  }
 }
 assert.equal(results.length,16);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
 return {browser:browser.version(),results,remote,errors};
}

async function comparison(browser){
 const page=await browser.newPage({viewport:{width:1100,height:900}}),fonts=data.profile==='hentaigana-round6'?[data.hentaigana,...data.partners]:data.fonts;
 const remote=[];page.on('pageerror',e=>{throw e;});await page.route('**/*',route=>{const u=new URL(route.request().url()),i=Number(u.pathname.slice(2));if(u.origin==='https://font-audit.local'&&u.pathname.startsWith('/f')&&Number.isInteger(i)&&fonts[i])return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(fonts[i].path)});remote.push(u.href);return route.abort();});
 const faces=fonts.map((f,i)=>`@font-face{font-family:F${i};src:url(https://font-audit.local/f${i});font-weight:${f.axes?.length?'200 900':f.weight}}`).join('');
 let content;
 if(data.profile==='hentaigana-round6'){
  content=`<h1>第六轮 · 变体假名与日文字体混排</h1><p>Noto Serif Hentaigana 1.000 · 同一原文 · 原字库本机绘制</p><div class="columns">`+data.partners.map((f,i)=>`<section><h2>${escape(f.family)} ${f.weight}</h2><div class="japanese" style="font-family:F${i+1},F0,system-ui;font-weight:${f.weight};font-variation-settings:'wght' 400">古い仮名𛀆𛀇𛀈𛀉と漢字。<br><ruby>𛀆<rt>い</rt></ruby>・<ruby>物語<rt>ものがたり</rt></ruby>・が・𛀆゙</div></section>`).join('')+`</div><h2>同一字库的字重：200 / 400 / 900</h2><div class="weights">`+[200,400,900].map(w=>`<div style="font-family:F0;font-variation-settings:'wght' ${w}">𛀆𛀇𛀈𛀉 <small>${w}</small></div>`).join('')+'</div><p>合成测字语料；全 286 个变体假名覆盖，不代表所有历史假名或 IVS 都支持。</p>';
 }else{
  content='<h1>第七轮 · Noto Sans Runic / BabelStone Runic</h1><p>同一 Unicode 原文 · 相同 30px 字号 · 字形、合字与镜像分别比较</p><div class="columns">'+fonts.map((f,i)=>`<section><h2>${escape(f.family)}</h2><p>${escape(f.binary_versions[0])}</p><div class="runes" style="font-family:F${i},system-ui"><label>Elder Futhark</label>ᚠᚢᚦᚨᚱᚲᚷᚹ ᚺᚾᛁᛃ<br>ᛇᛈᛉᛊ ᛏᛒᛖᛗᛚᛜᛞᛟ<label>Younger / Anglo-Saxon</label>ᚬᚭᚼᚽᚿᛆᛌᛐᛙᛧ ᚩᚪᚫᛡ<label>ZWJ bind / plain</label>ᚷ‍ᚨ / ᚷᚨ　ᛖ‍ᚱ / ᛖᚱ<br>ᚠ‍ᚠ / ᚠᚠ　ᛞ‍ᛞ / ᛞᛞ<label>LTR</label>ᚠᚢᚦᚨᚱᚲ<label>RTL override · rtlm on</label><bdo dir="rtl">ᚠᚢᚦᚨᚱᚲ</bdo><label>RTL override · rtlm off</label><bdo dir="rtl" style="font-feature-settings:'rtlm' 0">ᚠᚢᚦᚨᚱᚲ</bdo><label>Punctuation / Unicode 7</label>᛫᛬᛭ ᛮᛯᛰ　ᛱᛲᛳᛴᛵᛶᛷᛸ</div></section>`).join('')+'</div><p>两款均覆盖 89 个已分配字符；BabelStone 支持已验证的 26 组 ZWJ 合字及 RTL 镜像，未知组合保留分字。</p>';
 }
 const html=`<!doctype html><html lang="zh"><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';font-src https://font-audit.local"><style>${faces}*{box-sizing:border-box}body{margin:0;padding:32px;background:#faf9f6;color:#222328;font:15px system-ui}h1{font-size:24px;margin:0 0 8px}h2{font-size:17px;margin:0 0 10px}p{line-height:1.7;color:#565860}.columns{display:grid;grid-template-columns:1fr 1fr;gap:18px}section{padding:18px;border:1px solid #ccc9be;border-radius:12px}.japanese{font-size:25px;line-height:2.4;font-synthesis:none}rt{font-size:.5em}.weights{display:flex;justify-content:space-between;font-size:40px;line-height:1.8}.weights small{font:14px system-ui}.runes{font-size:30px;line-height:1.8;font-synthesis:none}label{display:block;font:12px system-ui;color:#62656c;margin-top:14px}</style>${content}</html>`;
 fs.writeFileSync(path.join(dir,'comparison.html'),html);await page.setContent(html);await page.evaluate(()=>document.fonts.ready);await page.screenshot({path:path.join(dir,'comparison.png'),fullPage:true});assert.deepEqual(remote,[]);await page.close();
}

async function main(){const browser=await chromium.launch({headless:true});try{
 if(process.argv.includes('--comparison-only')){await comparison(browser);console.log(JSON.stringify({comparison:path.join(dir,'comparison.png')}));return;}
 const result=data.profile==='hentaigana-round6'?await round6(browser):await round7(browser);
 fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify(result,null,2));
 const cards=result.results.filter(r=>r.width===440&&r.theme==='light'&&r.scale===1).map(r=>`<section><h2>${escape(r.partner||r.family)} · ${r.hentaWeight||r.label||''}</h2><a href="${r.screenshot}"><img src="${r.screenshot}"></a></section>`).join('');
 fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><style>body{font:16px system-ui;margin:24px;background:#eee}section{max-width:440px;margin:0 auto 30px}img{width:100%}</style><h1>${data.profile}</h1>${cards}</html>`);
 await comparison(browser);
 console.log(JSON.stringify({profile:data.profile,pages:result.results.length,externalRequests:result.remote.length,errors:result.errors.length}));
}finally{await browser.close();}}
main().catch(e=>{console.error(e);process.exitCode=1;});
