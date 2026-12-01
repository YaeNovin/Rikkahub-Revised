// Fullscreen image camera. Renderer-owned charts/maps retain their own interaction surface.
(function () {
  'use strict';
  if (window.__rikkaPanInstalled) return;
  window.__rikkaPanInstalled = true;
  const pointers = new Map(), abort = new AbortController(), signal = abort.signal;
  const controls = 'a,button,input,select,textarea,summary,[contenteditable],dialog,[role=button],[role=slider],.leaflet-container,[data-rikka-interaction=native]';
  let scene, state, previous = null, travel = 0, pinched = false, ignoreClickUntil = 0;
  const editable = event => event.target instanceof Element && event.target.closest(controls);
  const native = () => document.querySelector('.leaflet-container,[data-rikka-interaction=native]');
  function clearPointers() {
    const active = [...pointers.entries()];pointers.clear();previous = null;pinched = false;
    for (const [id, p] of active) { if (p.target.hasPointerCapture?.(id)) p.target.releasePointerCapture(id); }
    if (scene) scene.style.cursor = 'grab';
  }
  function prepare() {
    if (native()) return;
    if (!scene) {
      // Plain HTML remains selectable and scrollable; no image camera without a graphic.
      if (!document.querySelector('svg,canvas,img')) return;
      scene = document.getElementById('renderer') || document.getElementById('diagram-container');
      if (!scene) {
        scene = document.createElement('div');scene.id = 'rikkahub-pan-scene';
        Array.from(document.body.children).filter(n => !/^(SCRIPT|STYLE|LINK)$/.test(n.tagName)).forEach(n => scene.appendChild(n));
        document.body.appendChild(scene);
      }
      scene.style.overflow = 'visible';scene.style.minWidth = '100%';scene.style.minHeight = '100%';
      scene.style.transformOrigin = '0 0';scene.style.touchAction = 'none';scene.style.cursor = 'grab';
      if (!scene.hasAttribute('tabindex')) scene.tabIndex = 0;
      if (!scene.hasAttribute('aria-label')) scene.setAttribute('aria-label', '图形预览；方向键平移，加减号缩放，0 或 Home 复位');
      document.body.style.touchAction = 'none';document.documentElement.style.touchAction = 'none';
      document.documentElement.style.setProperty('overflow', 'hidden', 'important');
      document.body.style.setProperty('overflow', 'hidden', 'important');
      scene.querySelectorAll('.mermaid,.vega-embed').forEach(n => n.style.overflow = 'visible');
      state = { x:0, y:0, scale:1, original:scene.style.transform };
      paint();
    }
    scene.querySelectorAll('svg,canvas,img').forEach(n => { n.draggable = false; });
  }
  function paint() {
    if (!scene || !state) return;
    scene.style.transform = state.x === 0 && state.y === 0 && state.scale === 1 ? state.original :
      `translate(${state.x}px,${state.y}px) scale(${state.scale}) ${state.original}`;
  }
  function zoom(factor, x = innerWidth / 2, y = innerHeight / 2) {
    if (!scene || native() || !Number.isFinite(factor) || factor <= 0) return;
    const scale = Math.max(.2, Math.min(8, state.scale * factor)), ratio = scale / state.scale;
    const bounds = scene.getBoundingClientRect();
    state.x += (x - bounds.left) * (1 - ratio);state.y += (y - bounds.top) * (1 - ratio);
    state.scale = scale;paint();
  }
  function metrics() {
    const [a, next] = pointers.values(), b = next || a;
    return a ? { x:(a.x+b.x)/2, y:(a.y+b.y)/2, distance:Math.hypot(a.x-b.x,a.y-b.y) } : null;
  }
  function end(event) {
    if (!pointers.has(event.pointerId)) return;
    if (travel > 6 || pinched) ignoreClickUntil = performance.now() + 350;
    pointers.delete(event.pointerId);previous = metrics();
    if (!pointers.size) clearPointers();
  }
  document.addEventListener('pointerdown', event => {
    if (!scene || native() || event.button !== 0 || editable(event) || pointers.size >= 2) return;
    if (!pointers.size) { travel = 0;ignoreClickUntil = 0;scene.focus({preventScroll:true}); }
    pointers.set(event.pointerId, {x:event.clientX,y:event.clientY,target:event.target});previous = metrics();
    if (pointers.size > 1) pinched = true;
    // Keep the original hit target so a tap still reaches chart/SVG selection handlers.
    event.target.setPointerCapture?.(event.pointerId);
  }, {signal});
  document.addEventListener('pointermove', event => {
    if (!pointers.has(event.pointerId)) return;
    const p = pointers.get(event.pointerId);p.x = event.clientX;p.y = event.clientY;
    const next = metrics(), dx = next.x-previous.x, dy = next.y-previous.y;
    travel += Math.hypot(dx,dy) + Math.abs(next.distance-previous.distance);
    if (!(pinched && pointers.size === 1)) {
      if (next.distance && previous.distance) zoom(next.distance/previous.distance,previous.x,previous.y);
      state.x += dx;state.y += dy;paint();
    }
    previous = next;scene.style.cursor = 'grabbing';
    if (travel > 6 || pinched) event.preventDefault();
  }, {passive:false,signal});
  for (const name of ['pointerup','pointercancel','lostpointercapture']) document.addEventListener(name,end,{signal});
  document.addEventListener('click', event => {
    if (!editable(event) && performance.now() < ignoreClickUntil) {event.preventDefault();event.stopImmediatePropagation();}
  }, {capture:true,signal});
  if (!native()) window.rikkaZoomPan = factor => {prepare();zoom(factor);};
  if (!native()) window.rikkaResetPan = () => {clearPointers();if(state){state.x=state.y=0;state.scale=1;paint();}};
  document.addEventListener('dblclick', event => {if (scene && !native() && !editable(event)) {window.rikkaResetPan();event.preventDefault();}}, {signal});
  document.addEventListener('wheel', event => {
    if (!scene || native() || editable(event)) return;
    const units = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? innerHeight : 1;
    zoom(Math.exp(-Math.max(-240,Math.min(240,event.deltaY*units))*.002),event.clientX,event.clientY);event.preventDefault();
  }, {passive:false,signal});
  document.addEventListener('keydown', event => {
    if (!scene || native() || editable(event) || event.ctrlKey || event.metaKey || event.altKey || !scene.contains(event.target)) return;
    const pan = {ArrowLeft:[40,0],ArrowRight:[-40,0],ArrowUp:[0,40],ArrowDown:[0,-40]}[event.key];
    if (pan) {state.x+=pan[0];state.y+=pan[1];paint();}
    else if (event.key==='+' || event.key==='=') zoom(1.25);
    else if (event.key==='-') zoom(.8);
    else if (event.key==='0' || event.key==='Home') window.rikkaResetPan();
    else return;
    event.preventDefault();
  }, {signal});
  window.addEventListener('blur',clearPointers,{signal});
  window.addEventListener('resize',clearPointers,{signal});
  document.addEventListener('visibilitychange',clearPointers,{signal});
  const observer = new MutationObserver(prepare);observer.observe(document.body,{childList:true,subtree:true});
  window.addEventListener('pagehide', () => {clearPointers();abort.abort();observer.disconnect();}, {once:true});
  prepare();
})();
