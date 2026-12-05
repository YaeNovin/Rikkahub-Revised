// Offline round 5: real static faces, variable optical sizes, fallback and ink.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),testPath=path.join(root,'web-ui/node_modules/@playwright/test');
const {chromium}=require(testPath),coreEntry=require.resolve('playwright-core',{paths:[testPath]});
const {PNG}=require(path.join(path.dirname(coreEntry),'lib/utilsBundle.js'));
const dir=path.resolve(process.argv[2]||path.join(root,'build/latin-gothic-reference-round5-20261205/report'));
const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
const escape=s=>String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
function inkBounds(bytes,dark){
 const p=PNG.sync.read(bytes),bg=dark?[23,24,28]:[250,249,246];let left=p.width,top=p.height,right=-1,bottom=-1,pixels=0;
 for(let y=0;y<p.height;y++)for(let x=0;x<p.width;x++){
  const k=(y*p.width+x)*4;if(Math.max(...bg.map((c,i)=>Math.abs(p.data[k+i]-c)))<=20)continue;
  left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);pixels++;
 }return {width:p.width,height:p.height,left,right,top,bottom,pixels};
}
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  assert.equal(data.profile,'latin-gothic-reference-round5');assert.equal(data.files.length,18);assert.equal(data.instances.length,28);
  for(const instance of data.instances){
   const font=data.files[instance.file_index];
   const widths=[440,...(instance.label==='default'&&instance.css_weight===400?[320]:[])];
   for(const width of widths)for(const theme of ['light','dark'])for(const scale of [1,1.3]){
    const page=await browser.newPage({viewport:{width,height:960}});
    page.on('pageerror',e=>errors.push(String(e)));
    await page.route('**/*',route=>{
     const url=new URL(route.request().url());
     if(url.origin==='https://font-audit.local'&&url.pathname==='/fixture')return route.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(path.join(dir,`${instance.id}-${theme}.html`))});
     if(url.origin==='https://font-audit.local'&&url.pathname==='/font')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(font.path)});
     remote.push(url.href);return route.abort();
    });
    await page.goto('https://font-audit.local/fixture');
    await page.evaluate(scale=>document.documentElement.style.setProperty('--audit-scale',String(scale)),scale);
    await page.evaluate(()=>document.fonts.ready);
    assert(await page.evaluate(({style,weight})=>document.fonts.check(`${style} ${weight} 24px AuditFace`),{style:font.style,weight:instance.css_weight}));
    const session=await page.context().newCDPSession(page);await session.send('DOM.enable');await session.send('CSS.enable');
    const dom=await session.send('DOM.getDocument'),glyphs={};
    for(const [label,info] of Object.entries({...font.samples,...font.sequences})){
     const selector=`[data-sample=${JSON.stringify(label)}]`;
     assert.equal(await page.locator(selector).textContent(),info.text,`${font.file} ${label}: Unicode changed`);
     const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
     glyphs[label]=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
    }
    const matches=face=>face.isCustomFont&&(font.postscript_names.includes(face.postScriptName)||font.variable_ps_prefixes.some(prefix=>face.postScriptName.startsWith(prefix)));
    for(const label of instance.native_browser_labels){
     assert(glyphs[label].length>0);assert(glyphs[label].every(matches),`${font.file} ${label}: unexpected fallback ${JSON.stringify(glyphs[label])}`);
    }
    let frakturSpacing;
    if(font.family==='UnifrakturMaguntia'){
     frakturSpacing={};
     for(const label of ['normal','spaced']){
      const selector=`[data-fraktur="${label}"]`,node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
      const faces=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
      assert(faces.every(matches));
      frakturSpacing[label]={text:await page.locator(selector).textContent(),glyphCount:faces.reduce((n,f)=>n+f.glyphCount,0)};
     }
     assert.equal(frakturSpacing.normal.text,frakturSpacing.spaced.text);
     assert.equal(frakturSpacing.spaced.glyphCount-frakturSpacing.normal.glyphCount,2,'Letter spacing splits optional fi/fl while required Fraktur ligatures remain');
    }
    const locator=page.locator('.ink-row');await locator.scrollIntoViewIfNeeded();const box=await locator.boundingBox();assert(box);
    const metrics=await locator.evaluate(row=>{
     const span=row.querySelector('.ink-text'),style=getComputedStyle(span),rect=row.getBoundingClientRect();
     return {fontSize:parseFloat(style.fontSize),weight:style.fontWeight,style:style.fontStyle,synthesis:style.fontSynthesis,
      opticalSizing:style.fontOpticalSizing,variations:style.fontVariationSettings,
      baseline:row.querySelector('.baseline').getBoundingClientRect().top-rect.top,height:rect.height,advance:span.getBoundingClientRect().width};
    });
    assert.equal(metrics.weight,String(instance.css_weight));assert.equal(metrics.style,font.style);
    assert.equal(metrics.synthesis,'none');assert.equal(metrics.opticalSizing,'none');
    for(const tag of Object.keys(instance.variations))assert(metrics.variations.includes(`"${tag}" ${instance.variations[tag]}`),metrics.variations);
    const hb=instance.baseline_probe.ink_em;
    assert(metrics.baseline-hb[3]*metrics.fontSize>=-1,`${font.file} predicted ink above line`);
    assert(metrics.baseline-hb[1]*metrics.fontSize<=metrics.height+1,`${font.file} predicted ink below line`);
    const clip={x:0,y:Math.floor(box.y),width,height:Math.ceil(box.y+box.height)-Math.floor(box.y)};
    const png=await page.screenshot({clip}),ink=inkBounds(png,theme==='dark');
    assert(Math.abs(ink.height-clip.height)<=1,'Complete probe must be captured');
    assert(ink.pixels>0&&ink.top>0&&ink.bottom<ink.height-1&&ink.left>0&&ink.right<ink.width-1,`${font.file}: probe ink touches edge ${JSON.stringify(ink)}`);
    const layout=await page.evaluate(()=>({documentWidth:document.documentElement.scrollWidth,viewport:innerWidth,proseHeight:document.querySelector('.prose').getBoundingClientRect().height}));
    assert(layout.documentWidth<=width,`${font.file}: horizontal overflow`);assert(layout.proseHeight>0);
    const screenshot=`${instance.id}-${width}-${theme}-${scale===1?'100':'130'}.png`;
    await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
    results.push({id:instance.id,file:font.file,family:font.family,label:instance.label,weight:instance.css_weight,style:font.style,width,theme,scale,
      textUnchanged:true,glyphs,metrics,ink,layout,screenshot,frakturSpacing});
    await session.detach();await page.close();
   }
  }
  assert.equal(results.length,136);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
  for(const file of data.files.filter(f=>f.family==='Literata')){
   const set=results.filter(r=>r.file===file.file&&r.width===440&&r.theme==='light'&&r.scale===1);
   const regular=set.find(r=>r.label==='default');
   for(const label of ['weight-min','weight-max','opsz-min','opsz-max'])assert.notEqual(regular.metrics.advance,set.find(r=>r.label===label).metrics.advance,`${file.file} ${label}: variation must change browser advance`);
  }
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({browser:browser.version(),results,errors,remote,axisChecks:8,frakturSpacingChecks:results.filter(r=>r.frakturSpacing).length},null,2));
  const gallery=data.instances.map(i=>`<section><h2>${escape(i.file)} · ${i.label}</h2><div>${['light','dark'].map(t=>`<a href="${i.id}-440-${t}-100.png"><img src="${i.id}-440-${t}-100.png"></a>`).join('')}</div></section>`).join('');
  fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><style>body{font:16px system-ui;background:#eee;margin:24px}section{max-width:1000px;margin:0 auto 32px}section>div{display:flex;gap:16px}a{width:48%}img{width:100%}</style><h1>第五轮 · 哥特与扩展拉丁参考</h1>${gallery}</html>`);
  const selected=['Pirata One','UnifrakturMaguntia','Literata','Alegreya Sans'].map(name=>data.instances.find(i=>i.family===name&&i.label==='default'&&i.css_weight===400&&data.files[i.file_index].style==='normal'));
  const css=selected.map((i,index)=>`@font-face{font-family:Face${index};src:url('/font/${index}');font-weight:${data.files[i.file_index].css_weight_range};font-style:normal;font-display:swap}`).join('');
  const notes=['哥特标题；无长 s，非完整古文献字库','有长 s、required/regular 合字；扩展字符有限','光学尺寸 7–72、字重 200–900；阅读参考','7 组正体/斜体；扩展拉丁阅读参考'];
  const comparison=`<!doctype html><html lang="zh"><meta charset="utf-8"><style>${css}*{box-sizing:border-box}body{margin:0;padding:24px;background:#e5e7eb;color:#20252c;font:16px system-ui}h1{font-size:26px;margin:0 0 8px}header p{font-size:14px;margin:0 0 20px}.grid{display:grid;grid-template-columns:repeat(4,1fr);gap:16px}section{padding:22px;border-radius:14px}.light{background:#faf9f6;color:#222328}.dark{background:#17181c;color:#f3f0ec}h2{font-size:18px;margin:0 0 5px}small{font-size:12px;opacity:.7}.sample{font:400 27px/1.9 system-ui;margin:12px 0;font-synthesis:none;font-optical-sizing:none;overflow-wrap:anywhere}.small{font-size:19px}.body{font-size:16px}footer{font:12px/1.7 system-ui;opacity:.8}body>footer{font-size:14px;margin-top:16px}</style><header><h1>哥特视觉与扩展拉丁参考 · 第五轮</h1><p>2026-12-05 · 实际 TTF · 默认正体 400 · Literata 光学尺寸 12 · 深浅色</p></header><div class="grid">${['light','dark'].flatMap(theme=>selected.map((i,index)=>{
   const f=data.files[i.file_index],style=`font-family:Face${index},system-ui;${f.axes.length?'font-variation-settings:&quot;opsz&quot; 12,&quot;wght&quot; 400':''}`;
   return `<section class="${theme}"><h2>${f.family}</h2><small>${escape(f.binary_versions[0].trim().split(';')[0])}</small><div class="sample" style="${style}">Books &amp; Stories</div><div class="sample body" style="${style}">Every book carries a history of its own. Café, naïve, Ångström.</div><div class="sample small" lang="la" style="${style}">Lingua Latīna:<br>ā ē ī ō ū ȳ</div><div class="sample small" lang="de" style="${style}">Fraktur: ſtark.<br>ch ck ſt tz fi fl</div><div class="sample small" lang="vi" style="${style}">Tiếng Việt: Trường,<br>ắ ề ữ ộ.</div><footer>${notes[index]}<br>文字可见包含系统回退；不等于字库全覆盖</footer></section>`;
  })).join('')}</div><footer>Priata One 按官方名称 Pirata One 测试。四款均未接入应用。<br>哥特视觉不等于完整中世纪文献支持；Literata / Alegreya Sans 也不是完整 IPA 或历史拉丁字库。</footer></html>`;
  fs.writeFileSync(path.join(dir,'comparison.html'),comparison);
  const page=await browser.newPage({viewport:{width:1680,height:1400}});
  await page.route('**/*',route=>{
   const url=new URL(route.request().url());
   if(url.origin==='https://font-audit.local'&&url.pathname==='/comparison')return route.fulfill({contentType:'text/html; charset=utf-8',body:comparison});
   if(url.origin==='https://font-audit.local'&&/^\/font\/[0-3]$/.test(url.pathname))return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(data.files[selected[Number(url.pathname.split('/').pop())].file_index].path)});
   remote.push(url.href);return route.abort();
  });
  await page.goto('https://font-audit.local/comparison');await page.evaluate(()=>document.fonts.ready);assert.deepEqual(remote,[]);
  await page.screenshot({path:path.join(dir,'comparison.png'),fullPage:true});await page.close();
  console.log(JSON.stringify({files:18,instances:28,pages:results.length,axisChecks:8,frakturSpacingChecks:results.filter(r=>r.frakturSpacing).length,externalRequests:remote.length,errors:errors.length,browser:browser.version()}));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
