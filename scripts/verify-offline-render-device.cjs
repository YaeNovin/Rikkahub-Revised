// CDP observes only the ADB-forwarded synthetic Debug WebView; touches use UI-tree bounds.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),{execFileSync}=require('node:child_process');
const [portArg,adbPath,serial,fixture,mode,outputArg]=process.argv.slice(2),port=Number(portArg),output=path.resolve(outputArg);
assert(Number.isInteger(port)&&port>1024&&port<65536&&adbPath&&serial&&fixture&&mode);
fs.mkdirSync(output,{recursive:true});
const adb=(...args)=>execFileSync(adbPath,['-s',serial,...args.map(String)],{timeout:25000,maxBuffer:32*1024*1024});
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
function ui(name){const raw=adb('exec-out','uiautomator','dump','/dev/tty').toString('utf8'),start=raw.indexOf('<hierarchy'),end=raw.lastIndexOf('</hierarchy>');assert(start>=0&&end>start);const xml=raw.slice(start,end+12);fs.writeFileSync(path.join(output,name+'.xml'),xml);return [...xml.matchAll(/<node\b[^>]*>/g)].map(m=>m[0]);}
function bounds(node){const m=node.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);assert(m);return m.slice(1).map(Number);}
function tap(text){let nodes=ui('tap-'+text),node=nodes.find(n=>n.includes(`text="${text}"`)||n.includes(`content-desc="${text}"`));
 if(!node){const web=nodes.find(n=>n.includes('class="android.webkit.WebView"'));if(web){const[l,t,r,b]=bounds(web),x=Math.round((l+r)/2);adb('shell','input','swipe',x,Math.round(t+(b-t)*.75),x,Math.round(t+(b-t)*.25),350);nodes=ui('tap-retry-'+text);node=nodes.find(n=>n.includes(`text="${text}"`)||n.includes(`content-desc="${text}"`));}}
 assert(node,'Native UI target missing after scroll: '+text);const [l,t,r,b]=bounds(node);assert(r>l&&b>t);adb('shell','input','tap',Math.round((l+r)/2),Math.round((t+b)/2));}
function shot(name){const raw=adb('exec-out','screencap','-p'),i=raw.indexOf(Buffer.from('89504e470d0a1a0a','hex'));assert(i>=0);fs.writeFileSync(path.join(output,name+'.png'),raw.subarray(i));}
async function main(){
 let targets;for(let i=0;i<40;i++){try{targets=await(await fetch(`http://127.0.0.1:${port}/json/list`)).json();
  if(targets.length>1){const visible=targets.filter(t=>{try{return JSON.parse(t.description).visible===true;}catch{return false;}});if(visible.length===1)targets=visible;}
  if(targets.length===1)break;}catch{}await delay(200);}
 assert.equal(targets?.length,1,'Expected exactly one isolated QA WebView');const endpoint=new URL(targets[0].webSocketDebuggerUrl);endpoint.hostname='127.0.0.1';endpoint.port=String(port);
 const ws=new WebSocket(endpoint.href),pending=new Map(),requests=[],exceptions=[],consoles=[],workerTargets=[];let id=0;
 await new Promise((resolve,reject)=>{ws.addEventListener('open',resolve,{once:true});ws.addEventListener('error',reject,{once:true});});
 function send(method,params={},sessionId){return new Promise((resolve,reject)=>{const key=++id,timer=setTimeout(()=>{pending.delete(key);reject(Error('CDP timeout '+method));},15000);pending.set(key,{resolve,reject,timer});ws.send(JSON.stringify({id:key,method,params,...(sessionId?{sessionId}:{})}));});}
 ws.addEventListener('message',event=>{const m=JSON.parse(event.data);if(m.id){const p=pending.get(m.id);if(p){pending.delete(m.id);clearTimeout(p.timer);m.error?p.reject(Error(JSON.stringify(m.error))):p.resolve(m.result);}return;}
  if(m.method==='Network.requestWillBeSent')requests.push({url:m.params.request.url,type:m.params.type,worker:!!m.sessionId});
  if(m.method==='Runtime.exceptionThrown')exceptions.push(m.params.exceptionDetails);
  if(m.method==='Runtime.consoleAPICalled')consoles.push({type:m.params.type,text:m.params.args.map(a=>a.value||a.description||'').join(' ')});
  if(m.method==='Target.attachedToTarget'){workerTargets.push(m.params.targetInfo);send('Network.enable',{},m.params.sessionId).catch(()=>{});send('Runtime.enable',{},m.params.sessionId).catch(()=>{});}
 });
 const evaluate=async expression=>{const r=await send('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});if(r.exceptionDetails)throw Error(JSON.stringify(r.exceptionDetails));return r.result.value;};
 async function wait(expression,timeout=25000){const until=Date.now()+timeout;let last;while(Date.now()<until){last=await evaluate(expression);if(last)return last;await delay(150);}throw Error('WebView condition timeout: '+expression);}
 const full=mode!=='chat';
 const result={fixture,mode,passed:false,requests,exceptions,consoles,workerTargets};
 const camera=()=>evaluate(`(()=>{const root=document.getElementById('renderer'),m=root.__skyMap;
  return m?{scale:m.getZoom(),x:m.getCenter().lng,y:m.getCenter().lat}:{...document.querySelector('.science-viewport').__scienceTransform};})()`);
 async function cameraWait(predicate,label){const until=Date.now()+4000;let value;while(Date.now()<until){value=await camera();if(predicate(value))return value;await delay(100);}throw Error(label+' '+JSON.stringify(value));}
 async function scienceGestures(){
  assert(await evaluate("document.body.hasAttribute('data-scientific-fullscreen')"));
  assert.equal(await evaluate("document.querySelector('.science-info').open"),false);
  const initial=await camera();tap('放大');await cameraWait(c=>c.scale>initial.scale,'Native zoom button failed');
  tap('复位');await cameraWait(c=>Math.abs(c.scale-initial.scale)<.001,'Native reset failed');
  tap('缩小');await cameraWait(c=>c.scale<initial.scale,'Native zoom out failed');tap('复位');
  const web=ui('gesture-surface').find(n=>n.includes('class="android.webkit.WebView"'));assert(web);
  const[l,t,r,b]=bounds(web),cx=Math.round((l+r)/2),cy=Math.round(t+(b-t)*.6);
  const before=await camera();adb('shell','input','swipe',cx,cy,Math.round(cx+(r-l)*.16),Math.round(cy+(b-t)*.08),350);
  const panned=await cameraWait(c=>Math.abs(c.x-before.x)>.01||Math.abs(c.y-before.y)>.01,'Native drag failed');
  assert.equal(await evaluate('scrollY'),0);tap('复位');await cameraWait(c=>Math.abs(c.scale-initial.scale)<.001,'Pan reset failed');
  const size=await evaluate('({width:innerWidth,height:innerHeight})'),x=size.width*.5,y=size.height*.6,radius=Math.min(40,size.width*.12);
  const points=f=>[{x:x-radius*f,y,id:1},{x:x+radius*f,y,id:2}];
  await send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:points(1)});
  for(let i=1;i<=8;i++){await send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:points(1+.7*i/8)});await delay(40);}
  await send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
  const pinched=await cameraWait(c=>c.scale>initial.scale,'WebView touch pinch failed');
  assert.equal(await evaluate('visualViewport.scale'),1,'Native page zoom must remain disabled');
  await evaluate("window.rikkaPrepareExport('snapshot')");assert(Math.abs((await camera()).scale-pinched.scale)<.02,'Snapshot changed camera');
  shot('zoomed');tap('复位');await cameraWait(c=>Math.abs(c.scale-initial.scale)<.001,'Pinch reset failed');
  tap('图表信息');assert(await evaluate("document.querySelector('.science-info').open"));
  result.info=await evaluate("({metadata:document.querySelector('.science-meta').innerText,sources:document.querySelector('.science-source-list').textContent,tableSummaries:[...document.querySelectorAll('.science-info summary')].map(n=>n.textContent)})");
  assert(result.info.metadata.includes('精度'));assert(result.info.tableSummaries.some(s=>s.startsWith('原始数据 /')));shot('information');
  adb('shell','input','tap',l+3,t+3);await wait("!document.querySelector('.science-info').open");
  result.gestures={initial,panned,pinched,pageZoom:await evaluate('visualViewport.scale'),nativePan:true,nativeButtons:true,touchPinch:true};
 }

 try{
  await send('Network.enable');await send('Runtime.enable');await send('Target.setAutoAttach',{autoAttach:true,waitForDebuggerOnStart:false,flatten:true});
  if(mode==='full'){await wait("document.title==='Offline QA ready'");tap('加载本地样例');}
  await wait("['ready','error'].includes(window.__rikkaRenderStatus)");
  result.status=await evaluate("({page:window.__rikkaRenderStatus,error:document.getElementById('render-error')?.textContent,engine:document.getElementById('renderer')?.dataset.engine,generation:document.getElementById('renderer')?.dataset.status})");
  assert.equal(result.status.page,'ready',JSON.stringify(result.status));
  const marker=await evaluate("document.querySelector('meta[name=rikkahub-preview]')?.content");result.marker=marker;
  if(fixture.startsWith('tracery')){
   assert.equal(marker,'tracery-v1');
   if(fixture==='tracery-recursive'){assert.equal(result.status.generation,'error');assert.match(await evaluate("document.querySelector('.tracery-status').textContent"),/递归|限制/);}
   else{
    assert.equal(result.status.generation,'ready');const original=await evaluate("[...document.querySelectorAll('.tracery-output')].map(n=>n.textContent)");assert.equal(original.length,3);result.original=original;
    assert.equal(await evaluate("document.querySelectorAll('#renderer img,#renderer script,#renderer a').length"),0);
    if(fixture==='tracery-literal')assert.equal(await evaluate('window.injected===true'),false);
    if(full&&fixture==='tracery'){
     tap('再来一组');await wait("document.getElementById('renderer').dataset.seed==='43' && document.getElementById('renderer').dataset.status==='ready'");
     tap('复现初始');await wait("document.getElementById('renderer').dataset.seed==='42'");assert.deepEqual(await evaluate("[...document.querySelectorAll('.tracery-output')].map(n=>n.textContent)"),original);
     result.nativeRegenerateAndReset=true;
    }
   }
  }else{
   assert.equal(marker,'scientific-v1');
   if(fixture==='chart'){assert.equal(result.status.engine,'echarts');assert(await evaluate("document.querySelectorAll('.science-chart svg path').length>10"));}
   else{
    result.catalogStars=await evaluate("Number(document.getElementById('renderer').dataset.catalogStarCount)");assert(result.catalogStars>4000,'Packaged catalogue failed');
    if(fixture==='maplibre'){
     result.fallback=await evaluate("document.querySelector('.sky-engine-content')?.dataset.fallbackReason||''");assert.equal(result.status.engine,'maplibre',result.fallback);
     result.gl=await evaluate("(()=>{const m=document.getElementById('renderer').__skyMap;return {stars:m.queryRenderedFeatures({layers:['stars']}).length,inputs:m.queryRenderedFeatures({layers:['input']}).length,image:m.getCanvas().toDataURL().length,zoom:m.getZoom()};})()");
     assert(result.gl.stars>100&&result.gl.inputs>0&&result.gl.image>5000);
     if(mode==='full'){
      tap('放大');await delay(250);assert(await evaluate('document.getElementById(\'renderer\').__skyMap.getZoom()')>result.gl.zoom);tap('复位');result.nativeZoom=true;
      result.seam=await evaluate("(async()=>{const m=document.getElementById('renderer').__skyMap;await new Promise(r=>{m.once('idle',r);m.jumpTo({center:[180,0]});m.triggerRepaint();});const ids=[...new Set(m.queryRenderedFeatures({layers:['input']}).map(f=>f.properties.id))];m.jumpTo({center:[0,0]});return ids;})()");assert.equal(result.seam.length,3);
     }
    }else{
     assert.equal(result.status.engine,'celestial');assert(await evaluate("document.querySelector('.catalog-stars').getAttribute('d').length>1000"));

    }
   }
  }
  if(marker==='scientific-v1'){
   if(full)await scienceGestures();
   else{
    assert.equal(await evaluate("document.querySelector('.science-info').open"),false);
    assert.equal(await evaluate("getComputedStyle(document.querySelector('.science-controls')).display"),'none');
    result.inline=await evaluate("({height:innerHeight,width:innerWidth,pageZoom:visualViewport.scale,visibleText:document.body.innerText})");
    assert(!/数据来源|原始数据|精度|点选星点|北向上/.test(result.inline.visibleText));
   }
  }
  shot('rendered');const tree=ui('rendered');
  if(full&&fixture!=='tracery-recursive'){
   const probe=fs.readFileSync(path.resolve(__dirname,'../app/build/reports/'+(marker==='scientific-v1'?'scientific-renderers':'tracery-renderers')+'/export-probe.js'),'utf8');
   result.exportFirst=JSON.parse(await evaluate(probe));await delay(200);await wait("window.__rikkaRenderStatus==='ready'");
   result.exportFinal=JSON.parse(await evaluate(probe));assert.equal(result.exportFinal.status,'ready');
   if(fixture==='maplibre'){
    const uri=await evaluate("document.getElementById('renderer').__skyMap.getCanvas().toDataURL()");assert(uri.length>5000);
    fs.writeFileSync(path.join(output,'gl-canvas.png'),Buffer.from(uri.split(',')[1],'base64'));
   }
  }
  if(full&&marker!=='scientific-v1'){
   const web=tree.find(n=>n.includes('class="android.webkit.WebView"'));assert(web);const[l,t,r,b]=bounds(web),x=Math.round((l+r)/2);
   const before=await evaluate('scrollY');adb('shell','input','swipe',x,Math.round(t+(b-t)*.85),x,Math.round(t+(b-t)*.25),350);await delay(200);
   result.scroll={before,after:await evaluate('scrollY')};shot('after-swipe');
  }
  result.resources=await evaluate("performance.getEntriesByType('resource').map(r=>({name:r.name,initiator:r.initiatorType}))");
  const remote=[...requests.map(r=>r.url),...result.resources.map(r=>r.name)].filter(url=>/^https?:/.test(url)&&!url.startsWith('https://rikkahub.local/'));
  assert.deepEqual(remote,[],'External render requests');result.externalRequests=remote.length;assert.deepEqual(exceptions,[],'Uncaught JavaScript errors');
  if(mode==='chat'&&marker==='scientific-v1'){
   tap('预览');await delay(700);ws.close();
   const child=path.join(output,'fullscreen-entry');fs.mkdirSync(child,{recursive:true});
   execFileSync(process.execPath,[__filename,String(port),adbPath,serial,fixture,'preview',child],{timeout:120000,maxBuffer:8*1024*1024});
   result.fullscreenEntry=JSON.parse(fs.readFileSync(path.join(child,'result.json'),'utf8')).passed;assert(result.fullscreenEntry);
   adb('shell','input','keyevent','4');await delay(600);ui('returned-chat');shot('returned-chat');
  }
  result.passed=true;console.log(JSON.stringify({fixture,mode,passed:true,engine:result.status.engine,externalRequests:0}));
 }catch(error){result.failure=String(error.stack||error);try{result.diagnostics=await evaluate("({status:window.__rikkaRenderStatus,text:document.body.innerText.slice(0,2400),html:document.documentElement.outerHTML.slice(0,1200)})");shot('failure');}catch{}throw error;}
 finally{fs.writeFileSync(path.join(output,'result.json'),JSON.stringify(result,null,2));ws.close();for(const p of pending.values())clearTimeout(p.timer);}
}
main().catch(error=>{console.error(error);process.exitCode=1;});
