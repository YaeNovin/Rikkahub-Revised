// Offline first-round handwriting audit; actual local font identity, Unicode and layout.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const dir=path.resolve(process.argv[2]||path.join(root,'build/latin-handwriting-round1-20261204/report'));
const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
const escape=string=>String(string).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  for(const [index,font] of data.fonts.entries())for(const theme of ['light','dark'])for(const scale of [1,1.3]){
   const page=await browser.newPage({viewport:{width:440,height:960}});
   page.on('pageerror',error=>errors.push({file:font.file,error:String(error)}));
   await page.route('**/*',route=>{
    const url=new URL(route.request().url());
    if(url.origin==='https://font-audit.local'&&url.pathname==='/fixture')return route.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(path.join(dir,`${index}-${theme}.html`))});
    if(url.origin==='https://font-audit.local'&&url.pathname==='/font')return route.fulfill({contentType:'font/ttf',body:fs.readFileSync(font.path)});
    remote.push(url.href);return route.abort();
   });
   await page.goto('https://font-audit.local/fixture');
   await page.evaluate(scale=>document.documentElement.style.setProperty('--audit-scale',String(scale)),scale);
   await page.evaluate(()=>document.fonts.ready);
   assert(await page.evaluate(weight=>document.fonts.check(`${weight} 22px AuditFace`),font.weight),font.file);
   const session=await page.context().newCDPSession(page);
   await session.send('DOM.enable');await session.send('CSS.enable');
   const dom=await session.send('DOM.getDocument'),glyphs={};
   for(const [label,caseInfo] of Object.entries({...font.samples,...font.sequences})){
    const selector=`[data-sample=${JSON.stringify(label)}]`;
    const text=await page.locator(selector).textContent();
    assert.equal(text,caseInfo.text,`${font.file} ${label} changed Unicode`);
    assert(!text.includes('\ufffd'),`${font.file} ${label} replacement character`);
    const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
    glyphs[label]=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
   }
   const originalFace=face=>face.isCustomFont&&font.postscript_names.includes(face.postScriptName)&&face.glyphCount>0;
   assert(glyphs['English and Western European'].some(originalFace),font.file+' must draw Latin itself');
   if(font.family==='Kalam')for(const label of ['Hindi','Devanagari prebase','Devanagari reph','Devanagari conjunct','Nukta decomposed']){
    assert(glyphs[label].some(originalFace),font.file+' '+label+' must draw Devanagari itself');
    assert(glyphs[label].every(face=>face.isCustomFont),font.file+' '+label+' unexpectedly uses fallback');
   }
   const layout=await page.locator('.body-probe').evaluateAll(nodes=>nodes.map(node=>{
    const rect=node.getBoundingClientRect(),style=getComputedStyle(node);
    return {height:rect.height,width:rect.width,scrollHeight:node.scrollHeight,clientHeight:node.clientHeight,fontSize:style.fontSize,lineHeight:style.lineHeight,overflow:style.overflow};
   }));
   for(const block of layout){assert(block.height>0);assert(block.scrollHeight<=block.clientHeight+1,font.file+' clips prose');}
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),font.file+' horizontal overflow');
   assert(await page.locator('.sample').first().evaluate(node=>getComputedStyle(node).fontSynthesis)==='none');
   const screenshot=`${index}-${theme}-${scale===1?'100':'130'}.png`;
   await page.screenshot({path:path.join(dir,screenshot),fullPage:true});
   results.push({file:font.file,theme,scale,textUnchanged:true,glyphs,layout,screenshot});
   await session.detach();await page.close();
  }
  assert.equal(results.length,20);assert.deepEqual(errors,[]);assert.deepEqual(remote,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({results,errors,remote},null,2));
  const cards=data.fonts.map((font,index)=>`<section><h2>${escape(font.file)}</h2><p>${escape(font.binary_versions.join(' / '))}</p><div>${['light','dark'].map(theme=>`<a href="${index}-${theme}-100.png"><img src="${index}-${theme}-100.png"></a>`).join('')}</div></section>`).join('');
  fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><title>拉丁手写首轮测字</title><style>body{font:16px system-ui;margin:24px;background:#eaeaea}section{max-width:1100px;margin:0 auto 32px}section>div{display:flex;gap:16px}a{width:48%}img{width:100%;height:auto;border:1px solid #888}</style><h1>Patrick Hand / Kalam / Neucha</h1><p>字体自身覆盖、系统回退与缺字分开记录；130% 字号截图也位于本目录。</p>${cards}</html>`);
  console.log(JSON.stringify({faces:5,pages:results.length,externalRequests:0,errors:0,unicodeUnchanged:true}));
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
