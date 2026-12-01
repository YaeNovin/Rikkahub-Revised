/* Fixed app-owned SVG icons. Labels remain available to assistive technology. */
(function(global){'use strict';
 const paths={
  zoomIn:'M10 4a6 6 0 1 0 0 12 6 6 0 0 0 0-12m4.5 10.5L21 21M7 10h6m-3-3v6',
  zoomOut:'M10 4a6 6 0 1 0 0 12 6 6 0 0 0 0-12m4.5 10.5L21 21M7 10h6',
  reset:'M4 10a8 8 0 1 1 1 8M4 4v6h6',
  variation:'M3 7h3c5 0 7 10 12 10h3m-4-4 4 4-4 4M3 17h3c2 0 4-2 5-5m2-2c2-2 3-3 5-3h3m-4-4 4 4-4 4',
  play:'m8 4 12 8-12 8Z',pause:'M8 4v16M16 4v16',stop:'M5 5h14v14H5Z',
  copy:'M9 9h12v12H9ZM15 5V3H3v12h2',
  previous:'m15 5-7 7 7 7',next:'m9 5 7 7-7 7',
  info:'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 11v6m0-10v.01'
 };
 const style=document.createElement('style');
 style.textContent='.rikka-icon-button{box-sizing:border-box!important;display:inline-flex!important;align-items:center;justify-content:center;flex:0 0 44px;width:44px!important;height:44px!important;min-width:44px!important;min-height:44px!important;padding:10px!important;vertical-align:middle;touch-action:manipulation}.rikka-icon-button svg{display:block;width:22px!important;height:22px!important;flex:none;pointer-events:none}.rikka-icon-button:disabled{opacity:.45;cursor:default}.rikka-icon-button:focus-visible{outline:2px solid currentColor;outline-offset:2px}';
 document.head.append(style);
 function icon(button,key,label){
  if(!paths[key])throw Error('Unknown renderer control');
  if(button.dataset.rikkaIcon===key&&button.getAttribute('aria-label')===label)return button;
  button.dataset.rikkaIcon=key;
  if(button.tagName==='BUTTON')button.type='button';
  button.classList.add('rikka-icon-button');button.setAttribute('aria-label',label);button.title=label;
  const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
  for(const [k,v]of Object.entries({viewBox:'0 0 24 24',fill:'none',stroke:'currentColor','stroke-width':'1.8','stroke-linecap':'round','stroke-linejoin':'round','aria-hidden':'true',focusable:'false'}))svg.setAttribute(k,v);
  const path=document.createElementNS(svg.namespaceURI,'path');path.setAttribute('d',paths[key]);svg.append(path);button.replaceChildren(svg);return button;
 }
 global.RikkaRenderControls=Object.freeze({icon});
})(window);
