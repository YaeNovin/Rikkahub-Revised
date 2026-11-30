// Feasibility only: run the pinned browser build in a disposable Worker, outside application assets.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'build/reports/astronomy-engine-evaluation');
const {chromium}=require(path.join(root,'web-ui/node_modules/@playwright/test'));
const refs=JSON.parse(fs.readFileSync(path.join(__dirname,'fixtures/astronomy-horizons-20261129.json'),'utf8'));
const worker=`importScripts('/astronomy.browser.min.js');onmessage=function(e){try{const begin=performance.now();const positions=e.data.map(ref=>{const v=Astronomy.GeoVector(ref.body,new Date(ref.date),false),q=Astronomy.EquatorFromVector(v);return {body:ref.body,date:ref.date,raDeg:q.ra*15,decDeg:q.dec};});postMessage({positions,elapsedMs:performance.now()-begin});}catch(error){postMessage({error:String(error)});}};`;
(async()=>{
 const browser=await chromium.launch({channel:'msedge',headless:true});
 try{
  const context=await browser.newContext(),remote=[];
  await context.route('**/*',route=>{const url=new URL(route.request().url());
   if(url.origin!=='https://astronomy-eval.local'){remote.push(url.href);return route.abort();}
   if(url.pathname==='/')return route.fulfill({contentType:'text/html',body:'<!doctype html><title>Local astronomy engine evaluation</title>'});
   if(url.pathname==='/worker.js')return route.fulfill({contentType:'text/javascript',body:worker});
   if(url.pathname==='/astronomy.browser.min.js')return route.fulfill({contentType:'text/javascript',path:path.join(dir,'astronomy.browser.min.js')});
   return route.fulfill({status:404,body:'missing'});
  });
  const page=await context.newPage();await page.goto('https://astronomy-eval.local/');
  const out=await page.evaluate(refs=>new Promise((resolve,reject)=>{
   const worker=new Worker('/worker.js'),timer=setTimeout(()=>{worker.terminate();reject(new Error('Engine worker timeout'));},10000);
   worker.onmessage=e=>{clearTimeout(timer);worker.terminate();resolve(e.data);};worker.onerror=e=>{clearTimeout(timer);worker.terminate();reject(new Error(e.message));};worker.postMessage(refs);
  }),refs);
  assert(!out.error,out.error);assert.equal(out.positions.length,refs.length);assert.deepEqual(remote,[]);
  const rad=Math.PI/180;
  out.comparisons=out.positions.map((p,i)=>{const q=refs[i],d=(p.raDeg-q.raDeg)*rad,a=p.decDeg*rad,b=q.decDeg*rad;
   const delta=Math.acos(Math.min(1,Math.max(-1,Math.sin(a)*Math.sin(b)+Math.cos(a)*Math.cos(b)*Math.cos(d))))/rad*3600;
   assert(delta<60);return {body:p.body,date:p.date,angularSeparationArcsec:delta};
  });
  out.externalRequests=remote.length;out.workerTerminated=true;out.version='2.1.19';out.runtimeBundled=false;
  out.browserBuildBytes=fs.statSync(path.join(dir,'astronomy.browser.min.js')).size;
  fs.writeFileSync(path.join(dir,'browser-worker-results.json'),JSON.stringify(out,null,2));
  console.log(JSON.stringify(out));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
