// Exercise the app-owned fullscreen path with real browser touch input.
const assert=require('node:assert/strict');
async function touch(page,kind,factor=1.3){
 const b=await page.locator('.science-viewport').boundingBox(),x=b.x+b.width*.5,y=b.y+b.height*.6;
 const cdp=await page.context().newCDPSession(page);
 const points=t=>kind==='pinch'?[{x:x-35*t,y,id:1},{x:x+35*t,y,id:2}]:[{x:x+45*(t-1),y:y+30*(t-1),id:1}];
 try{
  await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:points(1)});
  for(let i=1;i<=6;i++){
   await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:points(1+(factor-1)*i/6)});
   await page.waitForTimeout(18);
  }
  await cdp.send('Input.dispatchTouchEvent',{type:kind==='cancel'?'touchCancel':'touchEnd',touchPoints:[]});
  await page.waitForTimeout(150);
 }finally{await cdp.detach();}
}
async function gestures(page,map=false){
 const read=()=>page.evaluate(map=>map?{scale:document.getElementById('renderer').__skyMap.getZoom(),x:document.getElementById('renderer').__skyMap.getCenter().lng}:document.querySelector('.science-viewport').__scienceTransform,map);
 const original=await read();
 await page.getByRole('button',{name:'缩小',exact:true}).click();assert((await read()).scale<original.scale,'Fullscreen must allow zooming out from fit');
 await page.getByRole('button',{name:'复位',exact:true}).click();
 const afterReset=await read();assert(Math.abs(afterReset.scale-original.scale)<.001,'Reset before pinch '+JSON.stringify({original,afterReset}));
 await touch(page,'pinch');const enlarged=await read();assert(enlarged.scale>original.scale,'Pinch must zoom '+JSON.stringify({original,enlarged,map}));
 await touch(page,'drag',2);const moved=await read();assert(Math.abs(moved.x-enlarged.x)>1,'Touch must pan');
 await touch(page,'cancel',1.3);await page.getByRole('button',{name:'复位',exact:true}).click();
 let reset=await read();assert(Math.abs(reset.scale-original.scale)<.001,'Reset must restore fit');
 await page.getByRole('button',{name:'放大',exact:true}).click();const zoomed=await read();assert(zoomed.scale>reset.scale);
 await page.evaluate(()=>window.rikkaPrepareExport('snapshot'));assert.equal((await read()).scale,zoomed.scale,'PNG snapshot must preserve current zoom');
 await page.getByRole('button',{name:'复位',exact:true}).click();
 if(!map){
  const b=await page.locator('.science-viewport').boundingBox();await page.mouse.move(b.x+b.width*.5,b.y+b.height*.6);await page.mouse.wheel(0,-120);
  assert((await read()).scale>original.scale,'Wheel must zoom');
  await page.mouse.dblclick(b.x+b.width*.4,b.y+b.height*.7);reset=await read();assert(Math.abs(reset.scale-original.scale)<.001);
 }
 assert.equal(await page.locator('.science-info').isVisible(),false,'Drag must not open point details');
}
async function openInfo(page,full){
 assert.equal(await page.locator('.science-info').isVisible(),false);
 assert.equal(await page.getByRole('button',{name:'图表信息',exact:true}).count(),full?1:0);
 // Inline data stays accessible to the harness; only fullscreen provides a user entry.
 if(full)await page.getByRole('button',{name:'图表信息',exact:true}).click();
 else await page.locator('.science-info').evaluate(n=>n.showModal());
}
async function closeInfo(page){await page.mouse.click(1,1);assert.equal(await page.locator('.science-info').isVisible(),false);}
module.exports={gestures,openInfo,closeInfo,touch};
