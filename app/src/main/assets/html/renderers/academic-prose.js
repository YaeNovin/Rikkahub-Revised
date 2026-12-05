/* Fixed offline prose typesetter. Authored content is sanitized in Kotlin; no eval or fetch. */
window.rikkaTypesetAcademic=async function(root){'use strict';
 window.__rikkaRenderStatus='loading';
 function closeBubble(){const bubble=document.getElementById('rikka-reference-bubble');if(bubble){const anchor=bubble.__anchor;bubble.remove();if(anchor?.isConnected)anchor.focus({preventScroll:true});}}
 function showBubble(anchor,title,body){
  closeBubble();
  const bubble=document.createElement('div');bubble.id='rikka-reference-bubble';bubble.className='reference-bubble';
  bubble.setAttribute('role','dialog');bubble.setAttribute('aria-label',title);bubble.tabIndex=-1;
  const heading=document.createElement('strong');heading.textContent=title;bubble.append(heading,body);
  bubble.__anchor=anchor;document.body.append(bubble);
  const rect=anchor.getBoundingClientRect(),box=bubble.getBoundingClientRect(),margin=8;
  bubble.style.left=Math.max(margin,Math.min(innerWidth-box.width-margin,rect.left+(rect.width-box.width)/2))+'px';
  const below=rect.bottom+margin,above=rect.top-box.height-margin;
  bubble.style.top=Math.max(margin,Math.min(innerHeight-box.height-margin,below+box.height<=innerHeight-margin?below:above))+'px';
  bubble.focus({preventScroll:true});
 }
 if(!document.__rikkaAcademicActions){
  document.__rikkaAcademicActions=true;
  document.addEventListener('click',event=>{
   const target=event.target instanceof Element?event.target:null;if(!target)return;
   if(!event.isTrusted){if(target.closest('details.apparatus > summary,a[href^="rikka-citation:"]'))event.preventDefault();return;}
   const summary=target.closest('details.apparatus > summary');
   if(summary){
    event.preventDefault();event.stopPropagation();
    const details=summary.parentElement,rect=summary.getBoundingClientRect(),source=details.dataset.rikkaNoteSource;
    if(window.RikkaProse&&typeof window.RikkaProse.note==='function'&&source){
     closeBubble();
     window.RikkaProse.note(source,rect.left,rect.top,rect.width,rect.height);return;
    }
    const body=document.createElement('div');body.className='reference-bubble-content';
    for(const node of details.childNodes)if(node!==summary)body.append(node.cloneNode(true));
    if(document.getElementById('rikka-reference-bubble')?.__anchor===summary){closeBubble();return;}
    showBubble(summary,summary.textContent,body);return;
   }
   const citation=target.closest('a[href^="rikka-citation:"]');
   if(citation&&!citation.hasAttribute('data-reference-jump')){
    const rect=citation.getBoundingClientRect();
    if(window.RikkaProse&&typeof window.RikkaProse.citation==='function'){
     closeBubble();
     event.preventDefault();event.stopPropagation();
     window.RikkaProse.citation(citation.getAttribute('href').slice('rikka-citation:'.length),rect.left,rect.top,rect.width,rect.height);return;
    }
   }
   if(!target.closest('#rikka-reference-bubble'))closeBubble();
  });
  document.addEventListener('keydown',event=>{if(event.key==='Escape')closeBubble();});
  window.addEventListener('resize',closeBubble);
  document.addEventListener('scroll',event=>{if(!event.target.closest?.('#rikka-reference-bubble'))closeBubble();},true);
 }
 root.querySelectorAll('details.apparatus > summary').forEach(n=>n.setAttribute('aria-haspopup','dialog'));
 function prepareExport(){
  closeBubble();
  if(root.dataset.exported)return;root.dataset.exported='true';
  root.querySelectorAll('details').forEach(n=>n.open=true);
  root.querySelectorAll('.vertical-scroll').forEach(wrap=>{
   const inner=wrap.firstElementChild,width=wrap.clientWidth,total=inner.getBoundingClientRect().width,height=inner.getBoundingClientRect().height;
   if(total<=width+1)return;
   const column=parseFloat(getComputedStyle(inner).lineHeight),page=Math.max(column,Math.floor(width/column)*column);
   if(Math.ceil(total/page)>32){wrap.insertAdjacentText('afterend','〔竖排过长，请分段导出〕');return;}
   const pages=document.createElement('div');
   for(let offset=0;offset<total;offset+=page){const panel=document.createElement('div');panel.className='vertical-export-panel';panel.style.height=height+'px';panel.style.width=Math.min(page,total-offset)+'px';
    const copy=inner.cloneNode(true);copy.style.position='absolute';copy.style.width=total+'px';copy.style.height=height+'px';copy.style.maxHeight='none';
    if(inner.classList.contains('vertical-lr'))copy.style.left=-offset+'px';else copy.style.right=-offset+'px';
    panel.append(copy);pages.append(panel);
   }wrap.replaceWith(pages);
  });
 }
 window.rikkaPrepareExport=prepareExport;
 function finish(){window.__rikkaRenderStatus='ready';}
  try{
   window.rikkaTypesetSymbols?.(root,document.body.dataset.bundledEmoji!=='false');
   root.querySelectorAll('.prose-math').forEach(n=>{
    let formula=n.textContent;
    formula=formula.replace(/\\begin\{(?:equation\*?|displaymath)\}([\s\S]*?)\\end\{(?:equation\*?|displaymath)\}/g,'$1')
      .replace(/\\begin\{align\*?\}/g,'\\begin{aligned}').replace(/\\end\{align\*?\}/g,'\\end{aligned}')
      .replace(/\\(?:label|tag)\{[^{}]*\}/g,'');
    try{window.katex.render(formula,n,{displayMode:n.classList.contains('display-math'),throwOnError:true,trust:false,strict:'ignore',maxExpand:1000,maxSize:30,output:'htmlAndMathml'});}
    catch(error){n.classList.add('math-error');n.textContent='〔公式无法排版〕 '+formula;n.setAttribute('aria-label',n.textContent);}
   });
   for(const n of root.querySelectorAll('.syntax-tree')){const data=JSON.parse(n.dataset.spec);n.removeAttribute('data-spec');await window.rikkaRenderLinguistics(n,data);}
   const localFonts=window.rikkaReadyLocalFonts?.(root);
   if(document.fonts){let timer;try{await Promise.race([Promise.all([localFonts,document.fonts.load('18px RikkaIPA'),document.fonts.ready]),new Promise(resolve=>timer=setTimeout(resolve,8000))]);}finally{clearTimeout(timer);}}
   await localFonts;
   // Use actual font metrics after fonts settle. Keep vertical/inter-character
   // Ruby on its existing writing-mode path; its overhang is horizontal.
   const rubies=[...root.querySelectorAll('ruby')].filter(ruby=>!ruby.closest('.vertical-rl,.vertical-lr')&&!ruby.classList.contains('ruby-inter'));
   rubies.forEach(ruby=>{
    let box=ruby.parentElement;
    if(!box.classList.contains('prose-ruby')){box=document.createElement('span');box.className='prose-ruby';ruby.replaceWith(box);box.append(ruby);}
   });
   window.rikkaMeasureLocalFonts?.(root);
   const rubyMetrics=rubies.map(ruby=>{
    const base=ruby.getBoundingClientRect(),readings=[...ruby.querySelectorAll('rt')].map(n=>n.getBoundingClientRect());
    const gap=parseFloat(getComputedStyle(ruby).fontSize)*.12;
    const before=Math.max(0,base.top-Math.min(base.top,...readings.map(r=>r.top)));
    const after=Math.max(0,Math.max(base.bottom,...readings.map(r=>r.bottom))-base.bottom);
    return {box:ruby.parentElement,before:before+gap,after:after+gap};
   });
   rubyMetrics.forEach(({box,before,after})=>{box.style.setProperty('--ruby-before',before+'px');box.style.setProperty('--ruby-after',after+'px');});
   // KaTeX's struts can be shorter than mhchem labels or font glyph bounds.
   // Measure the rendered content, reserving only its real overhang and a gap.
   const maths=[...root.querySelectorAll('.prose-math:not(.display-math)')].filter(n=>!n.closest('.vertical-rl,.vertical-lr')&&n.querySelector('.katex-html'));
   maths.forEach(box=>{box.style.setProperty('--math-before','0px');box.style.setProperty('--math-after','0px');});
   const mathMetrics=maths.map(box=>{
    const html=box.querySelector('.katex-html'),rect=box.getBoundingClientRect(),bounds=[...html.querySelectorAll('svg')].map(n=>n.getBoundingClientRect());
    const walker=document.createTreeWalker(html,NodeFilter.SHOW_TEXT);let node;
    while(node=walker.nextNode())if(node.textContent.trim()){const range=document.createRange();range.selectNodeContents(node);bounds.push(...range.getClientRects());}
    const gap=Math.max(1,parseFloat(getComputedStyle(box).fontSize)*.12);
    return {box,before:Math.max(0,rect.top-Math.min(rect.top,...bounds.map(r=>r.top)))+gap,
     after:Math.max(0,Math.max(rect.bottom,...bounds.map(r=>r.bottom))-rect.bottom)+gap};
   });
   mathMetrics.forEach(({box,before,after})=>{box.style.setProperty('--math-before',before+'px');box.style.setProperty('--math-after',after+'px');});
   root.querySelectorAll('.vertical-scroll').forEach(n=>{n.scrollLeft=0;});
   finish();
   const report=()=>{if(window.RikkaProse)window.RikkaProse.resized(Math.ceil(root.getBoundingClientRect().height));};
   report();
   if(window.ResizeObserver)new ResizeObserver(report).observe(root);
   // Details change intrinsic height after a user click. Notify the native view through a bounded DOM value.
   document.addEventListener('toggle',()=>{window.__rikkaProseHeight=Math.ceil(root.getBoundingClientRect().height);},true);
  }catch(error){root.append(document.createTextNode('〔排版失败〕 '+String(error.message).slice(0,180)));finish();}
};
if(document.getElementById('academic'))window.rikkaTypesetAcademic(document.getElementById('academic'));
