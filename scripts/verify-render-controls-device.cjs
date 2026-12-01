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
 const result={fixture,mode,passed:false,requests,exceptions,consoles,workerTargets,actions:[]};
 async function zoomState(){return evaluate(`(()=>{const viewport=document.querySelector('.science-viewport'),map=document.getElementById('renderer')?.__skyMap;
  if(map)return map.getZoom();if(viewport)return viewport.__scienceTransform.scale;
  if(document.querySelector('meta[name=rikkahub-geometry-kind]')?.content==='math_plot')return JSON.stringify(Object.values(JXG.boards)[0].getBoundingBox());
  if(window.rikkaRenderDiagnostics)return JSON.stringify(window.rikkaRenderDiagnostics().camera);
  return document.getElementById('rikkahub-pan-scene')?.style.transform||document.getElementById('renderer')?.style.transform||document.getElementById('diagram-container')?.style.transform||visualViewport.scale;})()`);}
 async function nativeZoom(){
  const nodes=ui('zoom-controls'),zoom=nodes.find(n=>n.includes('content-desc="放大预览"'));
  if(zoom){const before=await zoomState();tap('放大预览');await delay(350);
   // Native WebView zoom can be observed through the visual viewport. Script cameras expose a transform.
   const after=await zoomState();assert.notEqual(after,before,'Fullscreen zoom button must change view');
   tap('重置视图');await delay(300);let reset=await zoomState();
   assert(typeof before==='number'?Math.abs(reset-before)<.02:reset===before,'Reset must restore the original scale');
   tap('缩小预览');tap('重置视图');await delay(300);reset=await zoomState();
   assert(typeof before==='number'?Math.abs(reset-before)<.02:reset===before,'Zoom-out reset must restore original scale');result.actions.push('fullscreen zoom in/out/reset');
  }
 }
 async function save(kind){
  const cameraBefore=await zoomState();
  const label=kind==='pdf'?'整谱 PDF':'保存当前图形预览';tap(label);await delay(650);
  let nodes=ui('picker-'+kind),field=nodes.find(n=>n.includes('class="android.widget.EditText"')&&/text="(?:graph_|score_)/.test(n));
  assert(field,'CreateDocument must open with generated filename');const name=field.match(/text="([^"]+)"/)[1];
  if((['svg','pattern','maplibre'].includes(fixture)&&kind==='png')||(fixture==='abc-long'&&kind==='pdf')){
   const saveNode=nodes.find(n=>/text="(?:保存|SAVE|Save)"/.test(n)&&n.includes('clickable="true"'));
   assert(saveNode,'Document picker save action missing');const[l,t,r,b]=bounds(saveNode);adb('shell','input','tap',(l+r)/2|0,(t+b)/2|0);
   // Document creation and the activity result are asynchronous on third-party ROMs.
   // Wait for the application to resume and for the newly generated file to contain data.
   let exported;const deadline=Date.now()+40000;
   while(Date.now()<deadline){
    const top=adb('shell','dumpsys','activity','activities').toString('utf8');
    if(/topResumedActivity=.*offlinerenderqa/.test(top)){
     for(const candidate of ['/sdcard/Download/'+name,'/sdcard/Documents/'+name]){
      try{if(Number(adb('shell','stat','-c','%s',candidate).toString('utf8').trim())>1000){
       const tail=adb('exec-out','tail','-c',kind==='png'?12:2048,candidate);
       const complete=kind==='png'?tail.equals(Buffer.from('0000000049454e44ae426082','hex')):tail.includes(Buffer.from('%%EOF'));
       if(complete){exported=candidate;break;}
      }}catch{}
     }
    }
    if(exported)break;await delay(300);
   }
   assert(exported,'Export file missing after system picker completion');const local=path.join(output,name);adb('pull',exported,local);
   const bytes=fs.readFileSync(local);assert(bytes.length>1000);assert(kind==='png'?bytes.subarray(-12).equals(Buffer.from('0000000049454e44ae426082','hex')):bytes.subarray(-2048).includes(Buffer.from('%%EOF')),'Complete export footer required');assert(kind==='pdf'?bytes.subarray(0,4).toString()==='%PDF':bytes.subarray(0,8).equals(Buffer.from('89504e470d0a1a0a','hex')));
   if(kind==='png'&&['pattern','maplibre'].includes(fixture)){
    const uri='data:image/png;base64,'+bytes.toString('base64');
    const colors=await evaluate(`(async()=>{const image=new Image();image.src=${JSON.stringify(uri)};await image.decode();const canvas=new OffscreenCanvas(image.width,image.height),c=canvas.getContext('2d');c.drawImage(image,0,0);const pixels=c.getImageData(Math.floor(image.width/6),Math.floor(image.height/4),Math.floor(image.width*2/3),Math.floor(image.height/2)).data,colors=new Set();for(let i=0;i<pixels.length;i+=4){colors.add([pixels[i],pixels[i+1],pixels[i+2],pixels[i+3]].join(','));if(colors.size>8)break;}return colors.size;})()`);
    assert(colors>1,'Saved canvas image is blank');result.actions.push('saved canvas pixels verified');
   }
   // Remove only the generated artifact that was just verified and copied to the report.
   adb('shell','rm',exported);(result.exports??=[]).push({kind,file:name});result.actions.push(kind+' saved and signature checked');
  }else{adb('shell','input','keyevent','4');await delay(450);result.actions.push(kind+' picker cancellation');}
  assert(await evaluate("document.readyState==='complete'"));
  assert.equal(await zoomState(),cameraBefore,'Save/cancellation must preserve the current view');
 }
 try{
  await send('Network.enable');await send('Runtime.enable');
  await wait("['ready','error'].includes(window.__rikkaRenderStatus)");
  assert.equal(await evaluate('window.__rikkaRenderStatus'),'ready');
  if(mode==='chat'){
   tap('预览');await delay(650);ws.close();
   const child=path.join(output,'fullscreen-entry');fs.mkdirSync(child,{recursive:true});
   execFileSync(process.execPath,[__filename,String(port),adbPath,serial,fixture,'controls',child],{timeout:180000,maxBuffer:8*1024*1024});
   assert(JSON.parse(fs.readFileSync(path.join(child,'result.json'),'utf8')).passed);
   adb('shell','input','keyevent','4');await delay(350);ui('returned-chat');shot('returned-chat');result.actions.push('chat preview entry and back');
  }else{
   result.buttons=await evaluate("[...document.querySelectorAll('.rikka-icon-button')].map(n=>({label:n.getAttribute('aria-label'),text:n.textContent,svg:n.querySelectorAll('svg').length}))");
   assert(result.buttons.every(b=>b.label&&b.text===''&&b.svg===1));
   const geometry=await evaluate("!!window.rikkaRenderDiagnostics"),science=await evaluate("!!window.rikkaScienceZoom");
   if(geometry||science){
    const before=await zoomState();tap('放大');await delay(180);assert.notEqual(await zoomState(),before);
    tap(geometry?'重置':'复位');await delay(180);assert.equal(await zoomState(),before);
    tap('缩小');await delay(180);assert.notEqual(await zoomState(),before);tap(geometry?'重置':'复位');result.actions.push('renderer zoom in/out/reset');
   }else await nativeZoom();
   if(fixture==='svg'){
    const web=ui('image-surface').find(n=>n.includes('class="android.webkit.WebView"'));assert(web);const[l,t,r,b]=bounds(web);
    const x=(l+r)/2|0,y=t+(b-t)*.5|0,before=await zoomState();
    adb('shell','input','swipe',x,y,x+(r-l)*.12|0,y+70,350);await delay(150);assert.notEqual(await zoomState(),before);tap('重置视图');
    const size=await evaluate('({width:innerWidth,height:innerHeight})'),points=f=>[{x:size.width/2-35*f,y:size.height/2,id:1},{x:size.width/2+35*f,y:size.height/2,id:2}];
    await send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:points(1)});
    for(let i=1;i<=6;i++){await send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:points(1+.6*i/6)});await delay(30);}
    await send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});assert.notEqual(await zoomState(),before);assert.equal(await evaluate('visualViewport.scale'),1);tap('重置视图');result.actions.push('native drag and touch pinch');
   }
   if(fixture==='pattern'){
    tap('变换');await wait("document.getElementById('status').textContent.includes('43')");tap('重置');
    const play=ui('playback').find(n=>n.includes('content-desc="播放"')||n.includes('content-desc="暂停"'));
    if(play&&play.includes('enabled="true"')){tap(play.includes('content-desc="暂停"')?'暂停':'播放');result.actions.push('playback toggle');}
    result.actions.push('variation and reset');
   }
   if(fixture==='leaflet'){
    const shape="document.querySelector('.leaflet-overlay-pane path').getAttribute('d')",before=await evaluate(shape);
    tap('放大地图');await delay(400);assert.notEqual(await evaluate(shape),before);tap('重置视图');await delay(400);assert.equal(await evaluate(shape),before);result.actions.push('native map zoom/reset');
   }
   if(fixture==='tracery'){
    tap('再来一组');await wait("document.getElementById('renderer').dataset.seed==='43'");tap('复现初始');await wait("document.getElementById('renderer').dataset.seed==='42'");result.actions.push('regenerate/reproduce');
   }
   if(await evaluate("typeof window.rikkaScoreInfo==='function'")){
    const count=await evaluate('window.rikkaScoreInfo().pages');result.scorePages=count;
    if(count>1){tap('下一页');await wait('window.__rikkaScore.page===2');tap('上一页');await wait('window.__rikkaScore.page===1');result.actions.push('page navigation');}
    await save('pdf');
   }
   if(science){tap('图表信息');await wait("document.querySelector('.science-info').open");
    const web=ui('information').find(n=>n.includes('class="android.webkit.WebView"'));const[l,t]=bounds(web);adb('shell','input','tap',l+3,t+3);
    await wait("!document.querySelector('.science-info').open");result.actions.push('information open/dismiss');}
   await save('png');
   if(geometry||science){const before=await zoomState();tap('放大');await delay(180);assert.notEqual(await zoomState(),before);tap(geometry?'重置':'复位');result.actions.push('canvas interaction after export');}
   shot('controls');ui('controls');
   result.resources=await evaluate("performance.getEntriesByType('resource').map(r=>r.name)");
   assert.deepEqual([...requests.map(r=>r.url),...result.resources].filter(url=>/^https?:/.test(url)&&!url.startsWith('https://rikkahub.local/')),[]);
   assert.deepEqual(exceptions,[]);result.actions.push('icon labels and offline resources');
  }
  result.passed=true;console.log(JSON.stringify({fixture,mode,passed:true,actions:result.actions}));
 }catch(error){result.failure=String(error.stack||error);try{shot('failure');ui('failure');result.diagnostics=await evaluate("({status:window.__rikkaRenderStatus,text:document.body.innerText.slice(0,1800)})");}catch{}throw error;}
 finally{fs.writeFileSync(path.join(output,'result.json'),JSON.stringify(result,null,2));ws.close();for(const p of pending.values())clearTimeout(p.timer);}
}
main().catch(error=>{console.error(error);process.exitCode=1;});
