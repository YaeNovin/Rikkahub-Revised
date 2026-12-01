/* Export-only raster substitutes for GPU canvas layers omitted by WebView.draw().
 * Preserve the original elements, listeners and cameras. Never serialize author HTML. */
(function(){'use strict';
 if(window.rikkaCanvasSnapshot)return;
 let generation=0,pairs=[];
 const api={status:'idle',error:''};
 function restore(){
  generation++;
  for(const {canvas,image}of pairs)if(image.parentNode)image.replaceWith(canvas);
  pairs=[];api.status='idle';api.error='';
 }
 async function prepare(){
  restore();const run=generation;api.status='pending';
  try{
   let pixels=0,characters=0;
   const canvases=[...document.querySelectorAll('canvas')].filter(canvas=>{
    const box=canvas.getBoundingClientRect(),style=getComputedStyle(canvas);
    return box.width>0&&box.height>0&&box.bottom>0&&box.right>0&&box.top<innerHeight&&box.left<innerWidth&&style.visibility!=='hidden'&&style.display!=='none';
   });
   const ready=[];
   for(const canvas of canvases){
    if(!canvas.width||!canvas.height)continue;
    pixels+=canvas.width*canvas.height;if(pixels>8000000)throw Error('Canvas snapshot pixel budget exceeded');
    const uri=canvas.toDataURL('image/png');characters+=uri.length;
    if(characters>16000000||!uri.startsWith('data:image/png;base64,'))throw Error('Canvas snapshot size limit exceeded');
    const image=new Image(),style=getComputedStyle(canvas);
    image.className=canvas.className;if(canvas.id)image.id=canvas.id;
    // Copy computed layout so swapping the element does not move overlays, resize
    // a map or change a translated/scaled camera. CSS canvas selectors no longer apply.
    for(const property of style)image.style.setProperty(property,style.getPropertyValue(property),'important');
    image.style.setProperty('pointer-events','none','important');image.setAttribute('aria-hidden','true');image.dataset.rikkaCanvasSnapshot='';
    image.src=uri;await image.decode();
    if(run!==generation)return;
    if(!canvas.isConnected)throw Error('Canvas closed during snapshot');
    ready.push({canvas,image});
   }
   if(run!==generation)return;
   pairs=ready;for(const {canvas,image}of pairs)canvas.replaceWith(image);
   api.status='ready';
  }catch(error){if(run!==generation)return;restore();api.status='error';api.error=String(error.message||error).slice(0,160);}
 }
 Object.assign(api,{prepare,restore});window.rikkaCanvasSnapshot=api;
 window.addEventListener('pagehide',restore,{once:true});
})();
