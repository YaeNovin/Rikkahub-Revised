/* App-owned image gestures. Inline cards stay passive; fullscreen owns one coordinate transform. */
(function(global){'use strict';
function install(viewport){
 viewport.__disposeGestures?.();const full=document.body.hasAttribute('data-scientific-fullscreen'),root=viewport.__scienceRoot||viewport.closest('#renderer'),info=root?.querySelector('.science-info');
 const scene=viewport.querySelector('.science-scene'),map=viewport.__skyMap,abort=new AbortController(),signal=abort.signal,pointers=new Map();
 let state={x:0,y:0,scale:1,fit:1},previous=null,travel=0,dead=false,pinched=false;
 const controls=document.createElement('div');controls.className='science-controls';root.append(controls);
 function button(label,symbol,run){const b=document.createElement('button');RikkaRenderControls.icon(b,symbol,label);b.addEventListener('click',run,{signal});controls.append(b);return b;}
 const metrics=()=>{const p=[...pointers.values()],a=p[0],b=p[1]||a;return a?{x:(a.x+b.x)/2,y:(a.y+b.y)/2,distance:Math.hypot(a.x-b.x,a.y-b.y)}:null;};
 function paint(){if(scene)scene.style.transform=`translate(${state.x}px,${state.y}px) scale(${state.scale})`;viewport.__scienceTransform={...state};}
 function reset(){
  for(const [id,p]of pointers){if(p.target?.hasPointerCapture?.(id))p.target.releasePointerCapture(id);}pointers.clear();previous=null;travel=0;pinched=false;
  if(map){map.resize();map.jumpTo(viewport.__skyInitial());return;}
  if(!scene||!viewport.clientWidth||!viewport.clientHeight)return;const w=scene.clientWidth||scene.width?.baseVal?.value||300,h=scene.clientHeight||scene.height?.baseVal?.value||240;
  state.fit=Math.min(viewport.clientWidth/w,viewport.clientHeight/h);state.scale=state.fit;
  state.x=(viewport.clientWidth-w*state.scale)/2;state.y=(viewport.clientHeight-h*state.scale)/2;paint();
 }
 function zoom(factor,x=viewport.clientWidth/2,y=viewport.clientHeight/2){
  if(map){map.zoomTo(Math.max(map.getMinZoom(),Math.min(map.getMaxZoom(),map.getZoom()+Math.log2(factor))),{duration:0});return;}
  const scale=Math.max(state.fit*.2,Math.min(state.fit*12,state.scale*factor)),ratio=scale/state.scale;
  state.x=x-(x-state.x)*ratio;state.y=y-(y-state.y)*ratio;state.scale=scale;paint();
 }
 button('放大','zoomIn',()=>zoom(1.5));button('缩小','zoomOut',()=>zoom(1/1.5));button('复位','reset',reset);
 button('图表信息','info',()=>{if(info&&!info.open)info.showModal();});
 if(info){info.addEventListener('click',e=>{const b=info.getBoundingClientRect();if(e.clientX<b.left||e.clientX>b.right||e.clientY<b.top||e.clientY>b.bottom)info.close();},{signal});}
 if(full&&!map&&scene){
  viewport.style.touchAction='none';
  viewport.tabIndex=0;viewport.setAttribute('aria-label','图形预览；方向键平移，加减号缩放，0 或 Home 复位');
  viewport.addEventListener('pointerdown',e=>{if(e.button!==0||info?.open)return;
   if(pointers.size>=2)return;if(!pointers.size){travel=0;pinched=false;viewport.focus({preventScroll:true});}pointers.set(e.pointerId,{x:e.clientX,y:e.clientY,target:e.target});if(pointers.size>1)pinched=true;previous=metrics();e.target.setPointerCapture(e.pointerId);},{signal});
  viewport.addEventListener('pointermove',e=>{if(!pointers.has(e.pointerId))return;Object.assign(pointers.get(e.pointerId),{x:e.clientX,y:e.clientY});const next=metrics(),bounds=viewport.getBoundingClientRect();
   if(pinched&&pointers.size===1){previous=next;e.preventDefault();return;}
   const dx=next.x-previous.x,dy=next.y-previous.y;travel+=Math.hypot(dx,dy);state.x+=dx;state.y+=dy;
   if(next.distance&&previous.distance){travel+=Math.abs(next.distance-previous.distance);zoom(next.distance/previous.distance,next.x-bounds.left,next.y-bounds.top);}else paint();
   previous=next;e.preventDefault();},{passive:false,signal});
  const end=e=>{pointers.delete(e.pointerId);previous=metrics();if(pinched)travel=Math.max(7,travel);};
  for(const event of ['pointerup','pointercancel','lostpointercapture'])viewport.addEventListener(event,end,{signal});
  viewport.addEventListener('click',e=>{if(travel>6){e.preventDefault();e.stopImmediatePropagation();}},{capture:true,signal});
  viewport.addEventListener('wheel',e=>{const b=viewport.getBoundingClientRect(),units=e.deltaMode===1?16:e.deltaMode===2?viewport.clientHeight:1;zoom(Math.exp(-Math.max(-240,Math.min(240,e.deltaY*units))*.002),e.clientX-b.left,e.clientY-b.top);e.preventDefault();},{passive:false,signal});
  viewport.addEventListener('keydown',e=>{
   if(e.target!==viewport||e.ctrlKey||e.metaKey||e.altKey||info?.open)return;
   const pan={ArrowLeft:[40,0],ArrowRight:[-40,0],ArrowUp:[0,40],ArrowDown:[0,-40]}[e.key];
   if(pan){state.x+=pan[0];state.y+=pan[1];paint();}
   else if(e.key==='+'||e.key==='=')zoom(1.25);else if(e.key==='-')zoom(.8);else if(e.key==='0'||e.key==='Home')reset();else return;e.preventDefault();
  },{signal});
 }
 if(full)viewport.addEventListener('dblclick',e=>{reset();e.preventDefault();},{signal});
 const observer=new ResizeObserver(()=>{if(!dead)reset();});observer.observe(viewport);
 viewport.__disposeGestures=()=>{dead=true;abort.abort();observer.disconnect();pointers.clear();controls.remove();};
 global.rikkaResetScienceView=reset;global.rikkaScienceZoom=zoom;reset();
}
global.RikkaScienceGestures=Object.freeze({install});
})(window);
