// Review standalone test fonts. Does not load the app or call any external URL.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const dir=path.resolve(process.argv[2]||path.join(root,'build/font-fontid-20261204/report'));
const data=JSON.parse(fs.readFileSync(path.join(dir,'coverage.json'),'utf8'));
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  for(const [index,font] of data.fonts.entries())for(const theme of ['light','dark']){
   const page=await browser.newPage({viewport:{width:440,height:960}});
   page.on('pageerror',error=>errors.push(String(error)));
   await page.route('**/*',route=>{
    const url=new URL(route.request().url());let file,type;
    if(url.origin==='https://font-audit.local'&&url.pathname==='/fixture'){
     file=path.join(dir,`${index}-${theme}.html`);type='text/html; charset=utf-8';
    }else if(url.origin==='https://font-audit.local'&&url.pathname===`/fonts/${index}`){file=font.path;type='font/ttf';}
    if(!file){remote.push(url.href);return route.abort();}
    return route.fulfill({contentType:type,body:fs.readFileSync(file)});
   });
   await page.goto('https://font-audit.local/fixture');
   await page.evaluate(()=>document.fonts.ready);
   assert(await page.evaluate(()=>document.fonts.check('22px AuditFace')),font.file);
   const session=await page.context().newCDPSession(page);
   await session.send('DOM.enable');await session.send('CSS.enable');
   const dom=await session.send('DOM.getDocument'),glyphs={};
   for(const [label,sample] of Object.entries({...font.samples,...font.sequences})){
    const selector=`[data-sample=${JSON.stringify(label)}]`;
    assert.equal(await page.locator(selector).textContent(),sample.text,`${font.file} ${label}: Unicode changed`);
    const node=await session.send('DOM.querySelector',{nodeId:dom.root.nodeId,selector});
    glyphs[label]=(await session.send('CSS.getPlatformFontsForNode',{nodeId:node.nodeId})).fonts;
   }
   assert(Object.values(glyphs).some(fonts=>fonts.some(face=>face.isCustomFont&&face.glyphCount>0)),font.file+' must actually draw some glyphs');
   if(font.postscript_names?.length)assert(Object.values(glyphs).some(fonts=>fonts.some(face=>
    face.isCustomFont&&font.postscript_names.includes(face.postScriptName)&&face.glyphCount>0)),font.file+' PostScript font identity mismatch');
   const metrics=await page.locator('.rich').evaluate(node=>({height:node.offsetHeight,lineHeight:getComputedStyle(node).lineHeight}));
   assert(metrics.height>0);
   await page.screenshot({path:path.join(dir,`${index}-${theme}.png`),fullPage:true});
   results.push({file:font.file,theme,textUnchanged:true,glyphs,metrics});
   await session.detach();await page.close();
  }
  assert.deepEqual(errors,[]);assert.deepEqual(remote,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({results,errors,remote},null,2));
  const cards=data.fonts.map((font,index)=>`<section><h2>${font.file}</h2><p>${font.binary_versions.join(' / ')}</p><div><a href="${index}-light.png"><img src="${index}-light.png"></a><a href="${index}-dark.png"><img src="${index}-dark.png"></a></div></section>`).join('');
  fs.writeFileSync(path.join(dir,'gallery.html'),`<!doctype html><html lang="zh"><meta charset="utf-8"><title>候选字体测字</title><style>body{font:16px system-ui;margin:24px;background:#eaeaea}section{max-width:1100px;margin:auto auto 40px}section>div{display:flex;gap:16px}a{width:48%}img{width:100%;height:auto;border:1px solid #888}</style><h1>候选字体测字：本机浏览器</h1><p>图片包含系统回退；真实字体覆盖与回退字形见 coverage.json 和 browser-results.json。</p>${cards}</html>`);
  console.log(JSON.stringify({fonts:data.fonts.length,pages:results.length,unicodeUnchanged:true,errors:errors.length,externalRequests:remote.length}));
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
