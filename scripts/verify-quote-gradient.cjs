// Offline Chromium verification of the production DOM companion. No network.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),out=path.join(root,'build/quote-gradient-local');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test')));}
(async()=>{
 fs.mkdirSync(out,{recursive:true});const browser=await chromium.launch({headless:true});const results=[];
 try{
  for(const dpr of [1,2]){
   const page=await browser.newPage({viewport:{width:640,height:640},deviceScaleFactor:dpr});
   const errors=[];page.on('pageerror',e=>errors.push(String(e)));await page.route('**/*',r=>r.abort());
   await page.setContent(`<style>body{margin:0;background:#000;color:#0f0}
    #host{position:relative;margin:30px;padding:7px 11px;width:550px;line-height:1.05;font:64px serif}
    .quote-accent{color:#fff}code{color:#f00}rt{color:#0f0;font:20px serif}</style>
    <div id="host"><span class="quote-accent">田田 é ä fi<br>العربية ➜ 𠮷 🙂<br><ruby>字<rt>じ</rt></ruby> <code>code</code></span></div>`);
   await page.addScriptTag({path:path.join(root,'app/src/main/assets/html/renderers/quote-glyphs-v1.js')});
   const original=await page.locator('#host').textContent();
   await page.evaluate(()=>{
    const c=document.createElement('canvas');c.width=320;c.height=320;const ctx=c.getContext('2d'),data=ctx.createImageData(320,320);
    for(let y=0;y<320;y++)for(let x=0;x<320;x++){
     const i=(y*320+x)*4;data.data[i]=30+Math.round(x*.6);data.data[i+1]=50+Math.round(y*.5);
     data.data[i+2]=220-Math.round(x*.4);data.data[i+3]=255;
    }
    ctx.putImageData(data,0,0);window.__field={pixels:[...data.data],width:320,height:320,url:c.toDataURL()};
    window.RikkaQuoteGlyphs.setField(window.__field.url);
   });
   for(const {move,transform} of [0,.25,17.5].map(move=>({move,transform:{left:0,top:0,width:640,height:640}})).concat([
    {move:0,transform:{left:100,top:100,width:260,height:160}},
    {move:.25,transform:{left:100,top:100,width:260,height:160}},
    {move:17.5,transform:{left:100,top:100,width:260,height:160}}
   ])){
    await page.evaluate(({move,transform})=>{
     document.getElementById('host').style.top=`${move}px`;
     window.dispatchEvent(new Event('resize'));
     window.RikkaQuoteGlyphs.gradient(transform);
    },{move,transform});
    await page.waitForFunction(()=>[...document.querySelectorAll('.rikka-quote-glyph')].every(g=>g.style.backgroundClip==='text'));
    const boxes=await page.evaluate(()=>window.RikkaQuoteGlyphs.measure());
    const color=await page.screenshot();
    // Font/resize observers may finish during the screenshot. A test-only CSS
    // mask must remain white even if the production observer repaints inline styles.
    await page.addStyleTag({content:`.rikka-quote-glyph{background-image:none!important;
     background-color:transparent!important;color:white!important;-webkit-text-fill-color:white!important}`});
    const mask=await page.screenshot();
    await page.locator('style').last().evaluate(element=>element.remove());
    const stats=await page.evaluate(async({color,mask,boxes,dpr,transform})=>{
     async function decode(base64){const i=new Image();i.src='data:image/png;base64,'+base64;await i.decode();
      const c=document.createElement('canvas');c.width=i.width;c.height=i.height;const ctx=c.getContext('2d');ctx.drawImage(i,0,0);
      return {pixels:ctx.getImageData(0,0,c.width,c.height).data,width:c.width,height:c.height};}
     const a=await decode(color),m=await decode(mask),f=window.__field;let samples=0,mismatch=0,maxError=0,multi=0;
     function sample(x,y,ch){const xx=Math.max(0,Math.min(f.width-1,x)),yy=Math.max(0,Math.min(f.height-1,y)),
      x0=Math.floor(xx),y0=Math.floor(yy),x1=Math.min(x0+1,f.width-1),y1=Math.min(y0+1,f.height-1);
      const c=(x,y)=>f.pixels[(y*f.width+x)*4+ch],top=c(x0,y0)*(1-xx+x0)+c(x1,y0)*(xx-x0),
       bottom=c(x0,y1)*(1-xx+x0)+c(x1,y1)*(xx-x0);return top*(1-yy+y0)+bottom*(yy-y0);}
     for(const b of boxes){const channels=[[],[],[]];
      for(let y=Math.max(0,Math.ceil(b[1]*dpr));y<Math.min(a.height,Math.floor(b[3]*dpr));y++)
       for(let x=Math.max(0,Math.ceil(b[0]*dpr));x<Math.min(a.width,Math.floor(b[2]*dpr));x++){
        const i=(y*a.width+x)*4;if(m.pixels[i]<254||m.pixels[i+1]<254||m.pixels[i+2]<254)continue;
        let error=0;for(let ch=0;ch<3;ch++){
         const expected=sample(((x+.5)/dpr-transform.left)*f.width/transform.width-.5,
          ((y+.5)/dpr-transform.top)*f.height/transform.height-.5,ch);
         error=Math.max(error,Math.abs(a.pixels[i+ch]-Math.round(expected)));channels[ch].push(a.pixels[i+ch]);
        }samples++;maxError=Math.max(maxError,error);if(error>3)mismatch++;
       }
      if(channels.some(c=>c.length>10&&Math.max(...c)-Math.min(...c)>8))multi++;
     }
     return {samples,mismatch,maxError,multicolorGlyphs:multi};
    },{color:color.toString('base64'),mask:mask.toString('base64'),boxes,dpr,transform});
    fs.writeFileSync(path.join(out,`dpr-${dpr}-inset-${transform.left}-move-${move}.png`),color);
    const result={dpr,move,transform,...stats};results.push(result);console.log(JSON.stringify(result));
    assert(stats.samples>1000);assert.equal(stats.mismatch,0,JSON.stringify(result));assert(stats.multicolorGlyphs>0);
   }
   assert.equal(await page.locator('#host').textContent(),original);
   assert.equal(await page.locator('code .rikka-quote-glyph,rt .rikka-quote-glyph').count(),0);
   assert.equal(await page.locator('.rikka-quote-glyph').filter({hasText:'🙂'}).count(),0);
   await page.evaluate(()=>window.RikkaQuoteGlyphs.reset());
   assert.equal(await page.locator('.rikka-quote-glyph[style*="transparent"]').count(),0);
   assert.deepEqual(errors,[]);await page.close();
  }
 }finally{await browser.close();fs.writeFileSync(path.join(out,'results.json'),JSON.stringify(results,null,2));}
})().catch(e=>{console.error(e);process.exitCode=1;});
