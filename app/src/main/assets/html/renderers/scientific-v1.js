/* Rikka scientific schema v1. App-owned plotting code; input is data, never callbacks or HTML. */
(function(global){'use strict';
const NS='http://www.w3.org/2000/svg',rad=Math.PI/180;
const wrap=x=>((x+180)%360+360)%360-180;
function project(lon,lat,data,width,height){
  const c=data.center,dl=wrap(lon-c.longitudeDeg)*rad,p=lat*rad,p0=c.latitude*rad;
  const direction=data.coordinates.system==='equatorial'?-1:1;
  if(data.projection==='mercator'){
    const m=lat=>Math.log(Math.tan(Math.PI/4+Math.max(-85.05112878,Math.min(85.05112878,lat))*rad/2));
    const x=width/2+direction*wrap(lon-c.longitudeDeg)/360*width,y=height/2-width/(2*Math.PI)*(m(lat)-m(c.latitude));
    return {x,y,visible:Math.abs(lat)<=85.05112878&&x>=0&&x<=width&&y>=0&&y<=height};
  }
  if(data.projection==='equirectangular')return {x:width/2+direction*wrap(lon-c.longitudeDeg)/360*width,y:height*(90-lat)/180,visible:true};
  const r=Math.min(width,height)/2-18,z=Math.sin(p0)*Math.sin(p)+Math.cos(p0)*Math.cos(p)*Math.cos(dl);
  return {x:width/2+direction*r*Math.cos(p)*Math.sin(dl),y:height/2-r*(Math.cos(p0)*Math.sin(p)-Math.sin(p0)*Math.cos(p)*Math.cos(dl)),visible:z>=-1e-10};
}
function node(tag,text,parent,cls){const n=document.createElement(tag);if(text!==undefined)n.textContent=text;if(cls)n.className=cls;if(parent)parent.append(n);return n;}
function svgNode(tag,attrs,parent,text){const n=document.createElementNS(NS,tag);for(const [k,v]of Object.entries(attrs||{}))n.setAttribute(k,String(v));if(text!==undefined)n.textContent=text;if(parent)parent.append(n);return n;}
function timeText(t){return `${t.value===undefined?'':t.value+' '}${t.format} · ${t.scale} · ${t.referencePosition}`;}
function coordinatesText(c){
  if(c.system==='equatorial')return `赤道 · ${c.frame} · ${c.referencePosition} · 位置历元 ${c.epoch}${c.equinox?' · 分点 '+c.equinox:''} · 赤经 ${c.longitudeUnit} / 赤纬 deg`;
  return `站心地平 · 方位角北 0°、东 90° · ${timeText(c.time)}\n地点 ${c.observer.latitudeDeg}°, ${c.observer.longitudeDeg}° / ${c.observer.elevationM} m · 折射 ${c.refraction==='included'?'输入已包含':'未包含'}`;
}
function originText(o){return ({observed:'观测数据（来源声明）',derived:'推导数据',simulated:'模拟数据',illustrative:'教学示意数据'})[o.kind]+` · ${o.sourceId}${o.method?' · '+o.method:''}`;}
function metadata(root,data){
  node('h2',data.title,root);node('p',originText(data.origin),root,'science-state');
  const dl=node('dl',undefined,root,'science-meta');
  const add=(title,value)=>{node('dt',title,dl);node('dd',value,dl);};
  add('精度 / 适用范围（来源声明）',data.precision.statement+(data.precision.significantDigits?' · 声明有效数字 '+data.precision.significantDigits:'')+(data.precision.angularArcsec!==undefined?' · 声明角精度 '+data.precision.angularArcsec+' arcsec':''));
  if(data.coordinates)add('坐标',coordinatesText(data.coordinates));
  if(data.observationTime)add('观测时刻',timeText(data.observationTime));
  const sources=node('details',undefined,root,'science-sources');node('summary',`数据来源 / ${data.sources.length} 项`,sources);
  const sourceList=node('dl',undefined,sources,'science-source-list');
  for(const s of data.sources){node('dt','来源 '+s.id,sourceList);node('dd',s.citation+(s.license?' · '+s.license:'')+(s.uri?'\n'+s.uri:''),sourceList);}
}
function table(root,headers,rows){
  const details=node('details',undefined,root),summary=node('summary',`原始数据 / ${rows.length} 行`,details);
  details.addEventListener('toggle',()=>{if(!details.open||details.dataset.loaded)return;details.dataset.loaded='true';
    const scroll=node('div',undefined,details,'science-table-scroll'),t=node('table',undefined,scroll,'science-table'),head=node('tr',undefined,node('thead',undefined,t));
    headers.forEach(h=>node('th',h,head));const body=node('tbody',undefined,t);
    for(const row of rows){const tr=node('tr',undefined,body);for(const value of row){const cell=node('td',undefined,tr);if(typeof value==='function')value(cell);else cell.textContent=value==null?'缺失':String(value);}}
  });return summary;
}
function uncertaintyText(e){return e?`−${e.minus} / +${e.plus} (${e.kind==='standard'?'1σ':e.confidence*100+'% 区间'})`:'';}
function axisLabel(a){return `${a.label} [${a.unit}]${a.band?' · '+a.band:''}${a.time?' · '+timeText(a.time):''}${a.reverse?' · 数值反向':''}`;}
async function chart(root,data,info){
  if(!global.echarts)throw new Error('离线图表引擎未加载');
  node('p',`X: ${axisLabel(data.xAxis)}\nY: ${axisLabel(data.yAxis)}`,info,'science-axes');
  const plotScroll=node('div',undefined,root,'science-plot-scroll science-scene'),surface=node('div',undefined,plotScroll,'science-chart');surface.setAttribute('role','img');surface.setAttribute('aria-label',data.title+'；完整数值见图表信息');
  const css=getComputedStyle(root),fg=css.getPropertyValue('--fg').trim(),bg=css.getPropertyValue('--bg').trim(),line=css.getPropertyValue('--line').trim();
  const dark=(parseInt(bg.slice(1,3),16)+parseInt(bg.slice(3,5),16)+parseInt(bg.slice(5,7),16))<384;
  const palette=dark?['#70b7ff','#ffb75c','#69d4c5','#f1a4df','#d2c57f','#9ec6a0','#b8b2ff','#ffadb0']:['#0064a8','#925000','#006d60','#95377e','#6b6000','#35643b','#6051ae','#a4343d'];
  const size=Math.min(22,14*(parseFloat(css.getPropertyValue('--text-scale'))||1)),series=[],rows=[];
  for(const [index,s]of data.series.entries()){
    const color=palette[index],label=s.label+' · '+originText(s.origin);
    series.push({name:label,type:s.mode,animation:false,connectNulls:false,showSymbol:true,symbolSize:7,itemStyle:{color},lineStyle:{color},
      data:s.points.map(p=>[p.x,p.limit==='none'?p.y:null]),clip:true});
    const errors=[];for(const p of s.points){
      rows.push([s.label,p.label||'',p.x,p.y,uncertaintyText(p.xError),uncertaintyText(p.yError),p.limit,originText(s.origin)]);
      if(p.y===null)continue;
      if(p.xError)errors.push([p.x-p.xError.minus,p.y,p.x+p.xError.plus,p.y,0]);
      if(p.yError)errors.push([p.x,p.y-p.yError.minus,p.x,p.y+p.yError.plus,1]);
    }
    if(errors.length)series.push({name:s.label+' 误差',type:'custom',animation:false,silent:true,clip:true,
      dimensions:['xLow','yLow','xHigh','yHigh','direction'],encode:{x:[0,2],y:[1,3]},data:errors,
      renderItem:(params,api)=>{const a=api.coord([api.value(0),api.value(1)]),b=api.coord([api.value(2),api.value(3)]);if(![...a,...b].every(Number.isFinite))return null;
        const cap=api.value(4)===1?[4,0]:[0,4];
        return {type:'group',children:[[a[0],a[1],b[0],b[1]],[a[0]-cap[0],a[1]-cap[1],a[0]+cap[0],a[1]+cap[1]],[b[0]-cap[0],b[1]-cap[1],b[0]+cap[0],b[1]+cap[1]]].map(v=>({type:'line',shape:{x1:v[0],y1:v[1],x2:v[2],y2:v[3]},style:{stroke:color,lineWidth:1.5}}))};}
    });
    for(const limit of ['upper','lower']){const points=s.points.filter(p=>p.y!==null&&p.limit===limit);if(points.length)series.push({name:s.label+' '+limit,type:'scatter',symbol:'triangle',symbolSize:12,
      symbolRotate:(limit==='upper')!==data.yAxis.reverse?180:0,itemStyle:{color},data:points.map(p=>[p.x,p.y])});}
  }
  const axis=a=>({type:a.scale==='log'?'log':'value',inverse:a.reverse,scale:true,boundaryGap:['10%','10%'],splitNumber:3,
    axisLabel:{color:fg,fontSize:size,hideOverlap:true,formatter:value=>String(value)},axisLine:{lineStyle:{color:line}},splitLine:{lineStyle:{color:line,opacity:.35}}});
  const instance=echarts.init(surface,null,{renderer:'svg'});
  const caption=a=>a.label+' ['+a.unit+']'+(a.band?' · '+a.band:'');
  const option={backgroundColor:bg,animation:false,textStyle:{color:fg,fontSize:size},title:{text:caption(data.yAxis),left:10,top:2,textStyle:{color:fg,fontSize:Math.min(size,14),width:250,overflow:'truncate'}},
    grid:{left:12,right:Math.ceil(size*4),top:32,bottom:36,containLabel:true},
    tooltip:{trigger:'item',renderMode:'richText',confine:true},xAxis:axis(data.xAxis),yAxis:axis(data.yAxis),series};
  option.xAxis.name=caption(data.xAxis);option.xAxis.nameLocation='middle';option.xAxis.nameGap=28;option.xAxis.nameTextStyle={color:fg,fontSize:Math.min(size,14),width:240,overflow:'truncate'};
  instance.setOption(option);root.dataset.pointCount=data.pointCount;root.dataset.engine='echarts';
  node('p',data.series.map((s,i)=>`${i+1}. ${s.label} · ${originText(s.origin)}`).join('\n'),info,'science-footnote');
  table(info,['序列','标签',axisLabel(data.xAxis),axisLabel(data.yAxis),'X 误差','Y 误差','数值界限','数据性质'],rows);
  let dead=false;const observer=new ResizeObserver(()=>{if(!dead)instance.resize();});observer.observe(surface);
  root.__disposeChart=()=>{if(dead)return;dead=true;observer.disconnect();instance.dispose();};
  root.__prepareExport=()=>{instance.resize({animation:{duration:0}});instance.getZr().flush();};
  root.__scienceChart=instance;
}
function sky(root,data,catalog={stars:[],lines:[],milkyWay:[]},warning='',info){
  node('p',(data.coordinates.system==='equatorial'?'北向上、东向左':'方位角北 0°、向东增加；高度角向上')+' · '+data.projection,info,'science-axes');
  if(warning)node('p',warning,info,'science-state');
  const scroll=node('div',undefined,root,'sky-view');
  const width=Math.max(300,Math.floor(root.clientWidth)),height=data.projection==='orthographic'?Math.max(300,width*.85):Math.max(240,width*.6);
  const svg=svgNode('svg',{class:'sky-svg science-scene',viewBox:`0 0 ${width} ${height}`,width,height,role:'img','aria-label':data.title},scroll);
  svgNode('title',{},svg,data.title);svgNode('desc',{},svg,'强调色为输入目标；底图为随包参考星表。投影外输入目标仍保留在数据表。');
  const grid=svgNode('g',{class:'grid'},svg),connections=svgNode('g',{class:'connections'},svg);
  const projection=global.OfflineSky?.projector(data,width,height),at=projection?projection.point:(lon,lat)=>project(lon,lat,data,width,height);
  root.dataset.engine=projection?'celestial':'svg';root.__skyProject=at;
  if(data.engine==='celestial'&&!projection)node('p','已使用轻量恒星与星座连线底图，银河轮廓不可用。',info,'science-state');
  global.OfflineSky?.decorateSvg(svg,data,catalog,at,projection,width,height);
  function pathSamples(samples,parent,cls){let d='',previous=null;for(const [lon,lat]of samples){const p=at(lon,lat);if(!p.visible){previous=null;continue;}
    const continuous=previous&&Math.abs(p.x-previous.x)<width/2;
    d+=(continuous?' L':' M')+p.x.toFixed(3)+' '+p.y.toFixed(3);previous=p;}
    return svgNode('path',{d,class:cls||''},parent);
  }
  if(data.layers?.graticule!==false){
    for(let lon=0;lon<360;lon+=30)pathSamples(Array.from({length:91},(_,i)=>[lon,-90+2*i]),grid);
    for(let lat=-60;lat<=60;lat+=30)pathSamples(Array.from({length:181},(_,i)=>[i*2,lat]),grid);
  }
  if(data.projection==='orthographic')svgNode('circle',{cx:width/2,cy:height/2,r:Math.min(width,height)/2-18},grid);
  const stars=new Map(data.stars.map(s=>[s.id,s]));
  function vector(s){const a=s.longitudeDeg*rad,d=s.latitude*rad;return [Math.cos(d)*Math.cos(a),Math.cos(d)*Math.sin(a),Math.sin(d)];}
  for(const l of data.lines){const a=vector(stars.get(l.from)),b=vector(stars.get(l.to)),angle=Math.acos(Math.max(-1,Math.min(1,a.reduce((v,x,i)=>v+x*b[i],0))));
    // Antipodal endpoints do not determine a unique great circle.
    if(Math.PI-angle<1e-6)continue;
    const count=Math.max(2,Math.ceil(angle/rad/2)),samples=[];
    for(let i=0;i<=count;i++){const t=i/count,sa=angle<1e-8?1-t:Math.sin((1-t)*angle)/Math.sin(angle),sb=angle<1e-8?t:Math.sin(t*angle)/Math.sin(angle),v=a.map((x,j)=>sa*x+sb*b[j]);
      samples.push([Math.atan2(v[1],v[0])/rad,Math.atan2(v[2],Math.hypot(v[0],v[1]))/rad]);}
    pathSamples(samples,connections,'sky-connection');
  }
  const selection=node('div','',info,'science-selection');selection.hidden=true;selection.setAttribute('aria-live','polite');
  const labelBoxes=[];let visible=0;
  function detail(s){return `${s.label} (${s.id})\n经度 ${s.longitude} ${data.coordinates.longitudeUnit} / 纬度 ${s.latitude} deg${s.magnitude===undefined?'':'\n星等 '+s.magnitude+' · '+data.magnitudeBand}${s.uncertaintyArcsec===undefined?'':'\n输入位置误差 '+s.uncertaintyArcsec+' arcsec'}\n${at(s.longitudeDeg,s.latitude).visible?'位于当前投影内':'位于当前投影外'}${data.coordinates.system==='horizontal'&&s.latitude<0?' · 地平线下':''}`;}
  const points=new Map();const select=s=>{selection.textContent=detail(s);selection.hidden=false;for(const [id,p]of points)p.classList.toggle('selected',id===s.id);const dialog=info.closest('dialog');if(document.body.hasAttribute('data-scientific-fullscreen')&&!dialog.open)dialog.showModal();};
  for(const s of data.stars){const p=at(s.longitudeDeg,s.latitude);if(!p.visible)continue;visible++;
    const r=s.magnitude===undefined?3:Math.max(1.5,Math.min(6,4.5-.4*s.magnitude));
    const circle=svgNode('circle',{class:'star',cx:p.x,cy:p.y,r,tabindex:0,role:'button','data-star-id':s.id,'aria-label':s.label},svg);
    svgNode('title',{},circle,detail(s));circle.addEventListener('click',()=>select(s));circle.addEventListener('keydown',e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();select(s);}});points.set(s.id,circle);
    const font=14*(parseFloat(getComputedStyle(root).getPropertyValue('--text-scale'))||1);
    const t=svgNode('text',{x:p.x+r+4,y:p.y-4,'font-size':font},svg,s.label),box=t.getBBox();
    if(box.x<0||box.y<0||box.x+box.width>width||box.y+box.height>height||labelBoxes.some(b=>box.x<b.x+b.width+4&&box.x+box.width+4>b.x&&box.y<b.y+b.height+2&&box.y+box.height+2>b.y))t.remove();else labelBoxes.push(box);
  }
  root.dataset.visibleStars=visible;root.dataset.starCount=data.stars.length;
  node('p',`当前投影 ${visible} / ${data.stars.length} 点`,info,'science-footnote');
  table(info,['目标','经度 / '+data.coordinates.longitudeUnit,'纬度 / deg','星等'+(data.magnitudeBand?' / '+data.magnitudeBand:''),'位置误差 / arcsec','投影内'],data.stars.map(s=>[
    cell=>{node('span',s.label,cell);const b=node('button',undefined,cell);RikkaRenderControls.icon(b,'info','查看 '+s.label);b.addEventListener('click',()=>select(s));},s.longitude,s.latitude,s.magnitude??'未提供',s.uncertaintyArcsec??'未提供',at(s.longitudeDeg,s.latitude).visible?'是':'否'
  ]));
}
async function renderSky(root,data,info){
 const catalog=global.OfflineSky?await OfflineSky.load(data):{stars:[],lines:[],milkyWay:[],warning:'离线底图组件不可用，已保留输入点与网格。'};
 const host=node('section',undefined,root,'sky-engine-content');
 const engineInfo=node('section',undefined,info);let disposed=false;
 const sync=()=>{
  for(const target of [root,root.__scienceRoot].filter(Boolean)){
   for(const key of ['engine','visibleStars','starCount'])target.dataset[key]=host.dataset[key];
   target.__skyMap=host.__skyMap;target.__skyProject=host.__skyProject;
  }
  root.__skyInitial=host.__skyInitial;root.__prepareExport=host.__prepareExport;
 };
 root.__disposeSky=()=>{disposed=true;root.__disposeGestures?.();host.__disposeSky?.();host.__skyMap=null;sync();};
 const fallback=warning=>{if(disposed)return;host.__disposeSky?.();host.__skyMap=null;host.__skyInitial=null;host.__prepareExport=null;
  host.replaceChildren();engineInfo.replaceChildren();sky(host,{...data,engine:'svg'},catalog,warning,engineInfo);sync();global.RikkaScienceGestures?.install(root);window.__rikkaRenderStatus='ready';};
 if(data.engine==='maplibre'&&global.OfflineSky){try{await OfflineSky.maplibre(host,data,catalog,{node,table,info:engineInfo},fallback);}catch(error){host.dataset.fallbackReason=String(error.message||error).slice(0,240);fallback('已切回轻量恒星与星座连线底图。');}}
 else sky(host,data,catalog,catalog.warning,engineInfo);
 sync();root.dataset.catalogStarCount=catalog.stars.length;
 if(data.basemap!=='none')node('p',`d3-celestial 0.7.35 / XHIP（Anderson & Francis 2012） · ${catalog.stars.length} 颗星，V ≤ ${data.basemapMagnitudeLimit} · J2000 参考底图\n星座连线：上游 IAU 图样；银河轮廓：Vieira。强调色为输入目标。`,info,'science-footnote');
 if(catalog.warning&&data.engine==='maplibre')node('p',catalog.warning,info,'science-state');
}
async function render(root,data){
 root.__disposeScience?.();root.replaceChildren();root.classList.remove('science-export');
 for(const key of Object.keys(root.dataset))delete root.dataset[key];root.dataset.renderer=data.kind;
 const viewport=node('div',undefined,root,'science-viewport'),info=node('dialog',undefined,root,'science-info');info.setAttribute('aria-label','图表信息');metadata(info,data);
 viewport.__scienceRoot=root;
 const dispose=()=>{viewport.__disposeGestures?.();viewport.__disposeSky?.();viewport.__disposeChart?.();global.removeEventListener('pagehide',dispose);};
 root.__disposeScience=dispose;global.addEventListener('pagehide',dispose,{once:true});
 if(data.kind==='scientific_chart')await chart(viewport,data,info);else if(data.kind==='sky_map')await renderSky(viewport,data,info);else throw new Error('未知科学图形');
 for(const key of ['engine','visibleStars','starCount','catalogStarCount','pointCount'])if(viewport.dataset[key]!==undefined)root.dataset[key]=viewport.dataset[key];
 root.__scienceChart=viewport.__scienceChart;root.__skyProject=viewport.__skyProject;root.__skyMap=viewport.__skyMap;root.__disposeSky=viewport.__disposeSky;
 global.rikkaPrepareExport=mode=>{if(mode==='message'){info.close();global.rikkaResetScienceView?.();root.classList.add('science-export');}viewport.__prepareExport?.(mode);};
 global.RikkaScienceGestures?.install(viewport);
}
const api=Object.freeze({render,project,wrap});global.RikkaScience=api;
if(typeof module!=='undefined'&&module.exports)module.exports=api;
})(typeof window!=='undefined'?window:globalThis);
