const fs=require('fs'),path=require('path'),assert=require('assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.resolve(__dirname,'../web-ui/node_modules/@playwright/test')));}
(async()=>{
 const root=path.resolve(__dirname,'..'),browser=await chromium.launch({channel:'msedge',headless:true});
 try {
 const page=await browser.newPage({viewport:{width:393,height:780},isMobile:true,hasTouch:true}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',route=>{
 const u=new URL(route.request().url());
 if(u.host!=='rikkahub.local')return route.abort();
 if(u.pathname!=='/' && !u.pathname.startsWith('/assets/html/'))return route.abort();
 const file=u.pathname==='/'?'app/build/reports/fullscreen-pan/preview.html':'app/src/main'+u.pathname;
 return route.fulfill({body:fs.readFileSync(path.join(root,file)),contentType:u.pathname==='/'?'text/html':'text/javascript'});
 });
 await page.goto('https://rikkahub.local/');
 const before=await page.locator('svg').boundingBox();
 assert.ok(Math.abs(before.y+before.height/2-390)<2,'initially centered');
 await page.mouse.move(before.x+70,before.y+70);await page.mouse.down();await page.mouse.move(before.x+110,before.y+130);await page.mouse.up();
 const after=await page.locator('svg').boundingBox();
 assert.ok(Math.abs(after.x-before.x-40)<2);assert.ok(Math.abs(after.y-before.y-60)<2);
 assert.equal(await page.locator('rect').evaluate(n=>n.style.transform),'','inner SVG untouched');
 await page.locator('svg').dblclick();
 assert.equal(await page.locator('svg').evaluate(n=>n.style.transform),'');
 const cdp=await page.context().newCDPSession(page);
 const points=f=>[{x:196-40*f,y:390,id:1},{x:196+40*f,y:390,id:2}];
 await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:points(1)});
 for(let i=1;i<=6;i++){await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:points(1+.6*i/6)});await page.waitForTimeout(20);}
 await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await cdp.detach();
 const scaled=await page.locator('svg').boundingBox();assert(Math.abs(scaled.width/before.width-1.6)<.02);
 assert(Math.abs(scaled.x+scaled.width/2-196.8)<2,'Pinch keeps its midpoint anchored');
 assert(Math.abs(scaled.y+scaled.height/2-390)<2);
 await page.evaluate(()=>window.rikkaResetPan());
 // Move from empty space, beyond the original preview's boundaries. It must remain visible.
 await page.mouse.move(20,100);await page.mouse.down();await page.mouse.move(40,300);await page.mouse.up();
 const moved=await page.locator('svg').boundingBox();
 assert.ok(Math.abs(moved.y-before.y-200)<2);
 const hit=await page.evaluate(({x,y})=>Boolean(document.elementFromPoint(x,y)?.closest('svg')),{x:moved.x+30,y:moved.y+30});
 assert.ok(hit,'scene visible beyond original diagram bounds');
 // Background toggles change styling only; they must not recreate the scene or reset the view.
 await page.evaluate(()=>{document.body.style.backgroundColor='rgb(20, 30, 40)';window.sceneBeforeToggle=document.querySelector('#rikkahub-pan-scene');});
 const transformBefore=await page.locator('#rikkahub-pan-scene').evaluate(n=>n.style.transform);
 await page.evaluate(()=>window.rikkaSetPreviewBackground(true));
 assert.equal(await page.locator('body').evaluate(n=>getComputedStyle(n).backgroundColor),'rgba(0, 0, 0, 0)');
 await page.evaluate(()=>window.rikkaSetPreviewBackground(false));
 assert.equal(await page.locator('body').evaluate(n=>getComputedStyle(n).backgroundColor),'rgb(20, 30, 40)');
 assert.equal(await page.locator('#rikkahub-pan-scene').evaluate(n=>n.style.transform),transformBefore);
 assert.ok(await page.evaluate(()=>window.sceneBeforeToggle===document.querySelector('#rikkahub-pan-scene')));
 await page.evaluate(()=>window.rikkaResetPan());
 // A click retains its original hit target. A drag cannot accidentally activate it.
 await page.locator('rect').evaluate(n=>n.addEventListener('click',()=>window.diagramClicks=(window.diagramClicks||0)+1));
 await page.locator('rect').tap({position:{x:20,y:20}});assert.equal(await page.evaluate(()=>window.diagramClicks),1);
 const box=await page.locator('rect').boundingBox();await page.mouse.move(box.x+50,box.y+40);await page.mouse.down();await page.mouse.move(box.x+90,box.y+70);await page.mouse.up();
 assert.equal(await page.evaluate(()=>window.diagramClicks),1);
 await page.evaluate(()=>window.rikkaResetPan());
 await page.locator('#rikkahub-pan-scene').focus();await page.keyboard.press('+');await page.keyboard.press('ArrowDown');
 assert((await page.locator('#rikkahub-pan-scene').evaluate(n=>n.style.transform)).includes('scale(1.25)'));
 await page.keyboard.press('Home');assert.equal(await page.locator('#rikkahub-pan-scene').evaluate(n=>n.style.transform),'');
 await page.mouse.move(196,390);await page.mouse.wheel(0,-100);
 assert((await page.locator('svg').boundingBox()).width>before.width);
 await page.evaluate(()=>window.rikkaResetPan());
 const cancelSession=await page.context().newCDPSession(page);
 await cancelSession.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:100,y:390,id:1}]});
 await cancelSession.send('Input.dispatchTouchEvent',{type:'touchCancel',touchPoints:[]});await cancelSession.detach();
 await page.mouse.move(196,390);await page.mouse.down();await page.mouse.move(216,410);await page.mouse.up();
 const recovered=await page.locator('svg').boundingBox();assert(Math.abs(recovered.x-before.x-20)<2,'A cancelled gesture must release its pointers');
 assert.deepEqual(errors,[]);console.log('PASS center, anchored pinch, drag, reset, tap targets, drag suppression, wheel, keyboard and cancellation');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
