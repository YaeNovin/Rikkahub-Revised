/* App-owned offline sky adapter. Vendor display() and its implicit URL loaders are never invoked. */
(function(global){'use strict';
const base=new URL('./sky-v1/',document.currentScript.src),rad=Math.PI/180,wrap=x=>((x+180)%360+360)%360-180;
const NS='http://www.w3.org/2000/svg';
function svgNode(tag,attrs,parent){const n=document.createElementNS(NS,tag);for(const[k,v]of Object.entries(attrs))n.setAttribute(k,String(v));parent.append(n);return n;}
async function load(data){
 if(data.basemap==='none')return {stars:[],lines:[],milkyWay:[],warning:''};
 const abort=new AbortController(),timer=setTimeout(()=>abort.abort(),6000);
 const stop=()=>abort.abort();global.addEventListener('pagehide',stop,{once:true});
 try{
  const read=async file=>{const response=await fetch(new URL('data/'+file,base),{signal:abort.signal,credentials:'omit',cache:'force-cache'});if(!response.ok)throw new Error(file+' 不可用');const json=await response.json();if(json.type!=='FeatureCollection'||!Array.isArray(json.features))throw new Error('离线星表格式无效');return json.features;};
  const [stars,lines,milkyWay]=await Promise.all([read('stars.6.json'),data.layers.constellations?read('constellations.lines.json'):[],data.layers.milkyWay?read('mw.json'):[]]);
  return {stars:stars.filter(s=>Number.isFinite(s.properties.mag)&&s.properties.mag<=data.basemapMagnitudeLimit),lines,milkyWay,warning:''};
 }catch(error){return {stars:[],lines:[],milkyWay:[],warning:'随包底图暂不可用，保留输入点与坐标网格；未尝试在线补取。'};}
 finally{clearTimeout(timer);global.removeEventListener('pagehide',stop);}
}
function projector(data,width,height){
 if(data.engine!=='celestial'||!global.Celestial||!global.d3)return null;
 const geo=Celestial.projection(data.projection).rotate([-data.center.longitudeDeg,-data.center.latitude,0])
  .translate([width/2,height/2]).scale(data.projection==='orthographic'?Math.min(width,height)/2-18:width/(2*Math.PI))
  .clipExtent([[0,0],[width,height]]).precision(.15);
 if(data.projection==='orthographic')geo.clipAngle(90);
 return {geo,point:(lon,lat)=>{const p=geo([wrap(lon),lat]),visible=RikkaScience.project(lon,lat,data,width,height).visible;
  return {x:p[0],y:p[1],visible};}};
}
function decorateSvg(svg,data,catalog,at,projection,width,height){
 const group=document.createElementNS(NS,'g');group.setAttribute('class','sky-basemap');group.setAttribute('aria-hidden','true');
 svg.insertBefore(group,svg.querySelector('.grid'));
 if(projection){
  const path=d3.geo.path().projection(projection.geo);
  for(const feature of catalog.milkyWay){const d=path(feature);if(d)svgNode('path',{d,class:'catalog-milky-way'},group);}
  for(const feature of catalog.lines){const d=path(feature);if(d)svgNode('path',{d,class:'catalog-constellation'},group);}
  let points='';for(const star of catalog.stars){path.pointRadius(Math.max(.35,Math.min(3.2,3.3*Math.exp(-.25*(star.properties.mag+1.5)))));points+=path(star)||'';}
  if(points)svgNode('path',{d:points,class:'catalog-stars'},group);
 }else{
  // Lightweight fallback keeps the star catalogue, even if D3 or WebGL is unavailable.
  let d='';for(const s of catalog.stars){const p=at(...s.geometry.coordinates),r=Math.max(.4,Math.min(3,3.2-.42*s.properties.mag));
   if(p.visible&&p.x>=0&&p.y>=0&&p.x<=width&&p.y<=height)d+=`M${p.x+r},${p.y}a${r},${r} 0 1,0 ${-2*r},0a${r},${r} 0 1,0 ${2*r},0`;
  }
  if(d)svgNode('path',{d,class:'catalog-stars'},group);
  for(const f of catalog.lines)for(const line of f.geometry.coordinates){let p=null,d='';for(const v of line){const q=at(...v);d+=(p&&q.visible&&Math.abs(q.x-p.x)<width/2?'L':'M')+q.x+','+q.y;p=q.visible?q:null;}
   svgNode('path',{d,class:'catalog-constellation'},group);}
 }
}
function mapGeometry(geometry){
 const pair=v=>[-v[0],v[1]];
 if(geometry.type==='Point')return {type:'Point',coordinates:pair(geometry.coordinates)};
 if(geometry.type==='MultiLineString'){
  const lines=[];for(const input of geometry.coordinates){
   const sampled=[];for(let i=0;i<input.length;i++){
    if(i&&global.d3){const steps=Math.max(1,Math.ceil(d3.geo.distance(input[i-1],input[i])/rad/2)),interpolate=d3.geo.interpolate(input[i-1],input[i]);for(let j=1;j<steps;j++)sampled.push(interpolate(j/steps));}
    sampled.push(input[i]);
   }
   let line=[];for(const v of sampled){const p=pair(v),last=line.at(-1);
    if(last&&Math.abs(p[0]-last[0])>180){const edge=last[0]>0?180:-180,unwrapped=p[0]+(last[0]>0?360:-360),t=(edge-last[0])/(unwrapped-last[0]),lat=last[1]+t*(p[1]-last[1]);
     line.push([edge,lat]);if(line.length>1)lines.push(line);line=[[-edge,lat]];
    }line.push(p);
   }if(line.length>1)lines.push(line);
  }
  return {type:'MultiLineString',coordinates:lines};
 }
 // Reflecting RA reverses ring winding. Preserve holes and use the original upstream polygon topology.
 const rings=polygon=>polygon.map(ring=>ring.map(pair).reverse());
 if(geometry.type==='MultiPolygon')return {type:'MultiPolygon',coordinates:geometry.coordinates.map(rings)};
 if(geometry.type==='Polygon')return {type:'Polygon',coordinates:rings(geometry.coordinates)};
 throw new Error('Unsupported packaged sky geometry');
}
function collection(features){return {type:'FeatureCollection',features};}
function feature(geometry,properties={}){return {type:'Feature',geometry,properties};}
function source(features){return {type:'geojson',data:collection(features),maxzoom:6,tolerance:.2};}
function inputLines(data){
 const points=new Map(data.stars.map(s=>[s.id,s])),lines=[];
 for(const line of data.lines){const a=points.get(line.from),b=points.get(line.to),va=[wrap(a.longitudeDeg),a.latitude],vb=[wrap(b.longitudeDeg),b.latitude];
  const interpolate=global.d3?d3.geo.interpolate(va,vb):null,coords=[];
  if(interpolate){const count=Math.max(2,Math.ceil(d3.geo.distance(va,vb)/rad/2));for(let i=0;i<=count;i++)coords.push(interpolate(i/count));}
  else coords.push(va,vb);
  lines.push(feature(mapGeometry({type:'MultiLineString',coordinates:[coords]})));
 }return lines;
}
async function maplibre(root,data,catalog,ui,onFallback){
 const M=await import(new URL('vendor/maplibre-gl-6.4.1/maplibre-gl.mjs',base));
 M.setWorkerUrl(new URL('vendor/maplibre-gl-6.4.1/maplibre-gl-worker.mjs',base).href);M.setWorkerCount(1);
 const node=ui.node,info=ui.info,full=document.body.hasAttribute('data-scientific-fullscreen'),stage=node('div',undefined,root,'sky-gl-stage');
 stage.setAttribute('role','img');stage.setAttribute('aria-label',data.title+'；赤经反向墨卡托星区视图');
 const css=getComputedStyle(root),fg=css.getPropertyValue('--fg').trim(),bg=css.getPropertyValue('--bg').trim(),accent=css.getPropertyValue('--accent').trim(),gridColor=css.getPropertyValue('--line').trim();
 const usable=catalog.stars.filter(f=>Math.abs(f.geometry.coordinates[1])<=85.05112878);
 const inputs=data.stars.filter(s=>Math.abs(s.latitude)<=85.05112878).map(s=>feature({type:'Point',coordinates:[-wrap(s.longitudeDeg),s.latitude]},{id:s.id}));
 const grid=[];if(data.layers.graticule){for(let lon=-180;lon<=180;lon+=30)grid.push(feature({type:'LineString',coordinates:[[lon,-85],[lon,85]]}));
  for(let lat=-60;lat<=60;lat+=30)grid.push(feature({type:'LineString',coordinates:[[-180,lat],[180,lat]]}));}
 const style={version:8,projection:{type:'mercator'},sources:{
  stars:source(usable.map(f=>feature(mapGeometry(f.geometry),{mag:f.properties.mag}))),
  constellations:source(catalog.lines.map(f=>feature(mapGeometry(f.geometry)))),
  milkyWay:source(catalog.milkyWay.map(f=>feature(mapGeometry(f.geometry)))),
  grid:source(grid),input:source(inputs),connections:source(inputLines(data))},layers:[
  {id:'paper',type:'background',paint:{'background-color':bg}},
  {id:'milkyWay',type:'fill',source:'milkyWay',paint:{'fill-color':accent,'fill-opacity':.10}},
  {id:'grid',type:'line',source:'grid',paint:{'line-color':gridColor,'line-opacity':.5,'line-width':.6}},
  {id:'constellations',type:'line',source:'constellations',paint:{'line-color':accent,'line-opacity':.45,'line-width':.7}},
  {id:'stars',type:'circle',source:'stars',paint:{'circle-color':fg,'circle-opacity':.7,'circle-radius':['max',.5,['-',3.2,['*',.42,['get','mag']]]]}},
  {id:'connections',type:'line',source:'connections',paint:{'line-color':fg,'line-width':1.2}},
  {id:'input',type:'circle',source:'input',paint:{'circle-color':accent,'circle-radius':4,'circle-stroke-color':fg,'circle-stroke-width':1}}
 ]};
 const fitZoom=()=>Math.log2(Math.max(1,Math.min(stage.clientWidth,stage.clientHeight))/512),minimumZoom=()=>Math.max(-2,fitZoom()-Math.log2(5));
 let map,dead=false,exporting=false;const initial=()=>({center:[-wrap(data.center.longitudeDeg),data.center.latitude],zoom:fitZoom()});
 try{map=new M.Map({container:stage,style,...initial(),minZoom:minimumZoom(),maxZoom:8,maxPitch:0,bearing:0,renderWorldCopies:true,
  // A sky image may have empty margins. Geographic latitude constraints otherwise
  // force a tall fullscreen canvas to zoom in and hide part of the initial sky.
  transformConstrain:(center,zoom)=>({center:new M.LngLat(center.lng,Math.max(-85.05112878,Math.min(85.05112878,center.lat))),zoom:Math.max(minimumZoom(),Math.min(8,zoom))}),
  attributionControl:false,interactive:full,cooperativeGestures:false,refreshExpiredTiles:false,fadeDuration:0,trackResize:false,
  canvasContextAttributes:{preserveDrawingBuffer:true,antialias:false,powerPreference:'low-power'},
  transformRequest:()=>{throw new Error('Offline sky forbids resource URLs');}});
  map.touchZoomRotate.disableRotation();
  // Two-finger tap zoom-out can otherwise win over a short pinch. Buttons and
  // continuous pinch own zoom; the shared fullscreen double-click resets.
  map.doubleClickZoom.disable();
 }catch(error){stage.remove();throw error;}
 const cleanup=()=>{if(dead)return;dead=true;observer?.disconnect();map.remove();root.__skyMap=null;};
 let observer;root.__disposeSky=cleanup;
 map.getCanvas().addEventListener('webglcontextlost',e=>{e.preventDefault();if(!dead){cleanup();onFallback('WebGL 上下文已丢失，已切回离线二维星图。');}},{once:true});
 await new Promise((resolve,reject)=>{const timer=setTimeout(()=>{cleanup();reject(new Error('Offline GL initialization timeout'));},10000);
  map.once('idle',()=>{clearTimeout(timer);resolve();});map.once('error',e=>{clearTimeout(timer);cleanup();reject(new Error(e.error?.message||'MapLibre 初始化失败'));});});
 if(dead)return;
 root.__skyMap=map;root.__skyInitial=initial;root.dataset.engine='maplibre';root.dataset.visibleStars=inputs.length;root.dataset.starCount=data.stars.length;
 const selection=node('div','',info,'science-selection');selection.hidden=true;selection.setAttribute('aria-live','polite');
 const detail=s=>`${s.label} (${s.id})\n经度 ${s.longitude} ${data.coordinates.longitudeUnit} / 纬度 ${s.latitude} deg${s.magnitude===undefined?'':'\n星等 '+s.magnitude+' · '+data.magnitudeBand}\n${Math.abs(s.latitude)>85.05112878?'超出墨卡托纬度范围；请切换极区投影':'处于墨卡托可表示范围'}${s.uncertaintyArcsec===undefined?'':'\n输入位置误差 '+s.uncertaintyArcsec+' arcsec'}`;
 const select=s=>{selection.textContent=detail(s);selection.hidden=false;const dialog=info.closest('dialog');if(full&&!dialog.open)dialog.showModal();};
 map.on('click',e=>{const hits=map.queryRenderedFeatures(e.point,{layers:['input']});if(hits.length){const s=data.stars.find(s=>s.id===hits[0].properties.id);if(s)select(s);}});
 node('p','赤经向左增加 · 墨卡托纬度 ±85.05112878°',info,'science-axes');
 ui.table(info,['目标','经度 / '+data.coordinates.longitudeUnit,'纬度 / deg','星等','墨卡托可表示'],data.stars.map(s=>[
  cell=>{node('span',s.label,cell);const b=node('button',undefined,cell);RikkaRenderControls.icon(b,'info','查看 '+s.label);b.addEventListener('click',()=>select(s));},s.longitude,s.latitude,s.magnitude??'未提供',Math.abs(s.latitude)<=85.05112878?'是':'否']));
 observer=new ResizeObserver(()=>{if(!dead){map.setMinZoom(minimumZoom());map.resize();}});observer.observe(stage);
 root.__prepareExport=mode=>{if(mode==='message'&&!exporting&&!dead){exporting=true;window.__rikkaRenderStatus='loading';map.once('idle',()=>{window.__rikkaRenderStatus='ready';});map.resize();map.jumpTo(initial());map.triggerRepaint();}};
}
global.OfflineSky=Object.freeze({load,projector,decorateSvg,maplibre});
})(window);
