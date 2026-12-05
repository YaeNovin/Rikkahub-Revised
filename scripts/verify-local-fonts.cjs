// Offline browser checks against production Kotlin-generated font fixtures.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const workspace=path.resolve(__dirname,'..'),root=path.resolve(process.argv[2]||workspace);
const {chromium}=require(path.join(workspace,'web-ui/node_modules/@playwright/test'));
const dir=path.join(root,'app/build/reports/local-fonts'),assets=path.join(root,'app/src/main/assets');
(async()=>{
 const browser=await chromium.launch({headless:true}),results=[],remote=[],errors=[];
 try{
  for(const name of fs.readdirSync(dir).filter(name=>name.endsWith('.html'))){
   const page=await browser.newPage({viewport:{width:412,height:915}});
   page.on('pageerror',error=>errors.push({name,error:String(error)}));
   await page.route('**/*',async route=>{
    const url=new URL(route.request().url());let file;
    if(url.origin==='https://rikkahub.local'&&url.pathname==='/fixture')file=path.join(dir,name);
    else if(url.origin==='https://rikkahub.local'&&url.pathname.startsWith('/assets/')){
     file=path.resolve(assets,decodeURIComponent(url.pathname.slice(8)));
     if(!file.startsWith(assets+path.sep))file=null;
    }
    if(!file||!fs.existsSync(file)){remote.push(url.href);return route.abort();}
    const type={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.css':'text/css','.ttf':'font/ttf','.woff2':'font/woff2','.woff':'font/woff'}[path.extname(file)]||'application/octet-stream';
    await route.fulfill({body:fs.readFileSync(file),contentType:type});
   });
   await page.goto('https://rikkahub.local/fixture');
   await page.waitForFunction(()=>window.__rikkaRenderStatus==='ready');await page.evaluate(()=>document.fonts.ready);
   const main=page.locator(name.startsWith('preview-')?'#content':'#academic');
   const handwriting=main.locator('[data-font=caveat]').filter({hasText:'Handwritten'});
   assert.equal(await handwriting.count(),1,name);
   assert((await handwriting.evaluate(node=>getComputedStyle(node).fontFamily)).includes('RikkaCaveat'),name);
   assert.equal(await main.locator('[data-font]:not([data-font=caveat])').count(),0,name);
   const fontForText=async text=>main.evaluate((node,text)=>{
    const walker=document.createTreeWalker(node,NodeFilter.SHOW_TEXT);let item;
    while(item=walker.nextNode())if(item.textContent.includes(text))return getComputedStyle(item.parentElement).fontFamily;
    return null;
   },text);
   assert.equal(await fontForText('Inherited local font'),await main.evaluate(node=>getComputedStyle(node).fontFamily),name+' nested markup falls back');
   for(const text of ['Unknown fallback','Removed serif','Removed mono','Removed generic'])
    assert.equal(await fontForText(text),await main.evaluate(node=>getComputedStyle(node).fontFamily),name+' '+text);
   assert((await main.textContent()).includes('𠮷 e\u0301 か\u3099'),name);
   assert.equal(await main.locator('[data-font=caveat] strong').count(),0,name);
   assert.equal(await main.locator('a[href="https://example.test/font"]').count(),1,name);
   assert.equal(await main.locator('code [data-font],pre [data-font]').count(),0,name);
   assert.equal(await main.locator('[data-font=caveat] code').count(),0,name);
   assert(await main.locator('.symbol-math').count()>=1,name);
   assert.equal(await main.locator('[data-font=caveat] .symbol-emoji').count(),0,name);
   assert.equal(await page.locator('[data-font][onclick],.math-error').count(),0,name);
   assert(await page.locator('[data-font]').evaluateAll(nodes=>nodes.every(n=>!n.style.fontFamily&&!n.style.color&&!n.style.backgroundImage)),name+' no author CSS');
   assert.equal(await main.locator('ruby').count(),1,name);
   if(name==='preview-dark-handwriting-bundled.html')await page.screenshot({path:path.join(dir,'local-fonts-dark-handwriting.png'),fullPage:true});
   results.push({name,localOnly:true,codePreserved:true,fontsUnchanged:true});await page.close();
  }
  assert.equal(results.length,24);assert.deepEqual(remote,[]);assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(dir,'browser-results.json'),JSON.stringify({results,remote,errors},null,2));
  console.log(JSON.stringify({passed:results.length,externalRequests:remote.length,errors:errors.length}));
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
