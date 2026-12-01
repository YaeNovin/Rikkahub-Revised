/* Text is always literal. Generation lives in a disposable, local Worker. */
(function(){'use strict';
const workerUrl=new URL('tracery-worker-v1.js',document.currentScript.src).href;
window.rikkaRenderTracery=async function(root,data){
 root.__disposeTracery?.();root.replaceChildren();
 const node=(tag,text,parent,cls)=>{const n=document.createElement(tag);if(text!==undefined)n.textContent=text;if(cls)n.className=cls;parent?.append(n);return n;};
 node('h2',data.title,root);node('p','趣味文字 · 规则生成',root,'tracery-caption');
 const controls=node('div',undefined,root,'tracery-controls'),next=node('button','再来一组',controls),reset=node('button','复现初始',controls),stop=node('button','停止',controls),copy=node('button','复制结果',controls);
 for(const [button,key,label]of [[next,'variation','再来一组'],[reset,'reset','复现初始'],[stop,'stop','停止'],[copy,'copy','复制结果']])RikkaRenderControls.icon(button,key,label);
 const metadata=node('p','',root,'tracery-meta'),status=node('p','',root,'tracery-status');status.setAttribute('role','status');
 const output=node('div',undefined,root,'tracery-results');
 let worker=null,timer=null,token=0,seed=data.seed,outputs=[],disposed=false,exporting=false;
 function cancel(){token++;if(worker){worker.terminate();worker=null;}clearTimeout(timer);timer=null;}
 function busy(value){next.disabled=reset.disabled=value;stop.disabled=!value;copy.disabled=value||outputs.length===0;}
 const dispose=()=>{disposed=true;cancel();};root.__disposeTracery=dispose;window.addEventListener('pagehide',dispose,{once:true});
 function generate(selectedSeed){
  cancel();if(disposed)return Promise.resolve();seed=selectedSeed;const run=token;busy(true);status.textContent='生成中…';window.__rikkaRenderStatus='loading';
  return new Promise(resolve=>{
   let settled=false;const finish=(result)=>{if(settled||disposed||run!==token)return;settled=true;cancel();
    if(result.ok){outputs=result.outputs;output.replaceChildren();for(const text of outputs){const article=node('p',text||'（空文本）',output,'tracery-output');article.dir='auto';}
     metadata.textContent=`种子 ${result.seed} · ${outputs.length} 段`;status.textContent='';root.dataset.seed=result.seed;root.dataset.nodes=result.nodes;root.dataset.status='ready';
    }else{status.textContent=result.error;root.dataset.status='error';if(outputs.length)status.textContent+='；保留上次结果。';}
    busy(false);
    // Runtime diagnostics are a rendered card state, not a page-loading failure.
    window.__rikkaRenderStatus='ready';const error=document.getElementById('render-error');if(error){error.hidden=true;error.textContent='';}
    resolve(result);
   };
   try{worker=new Worker(workerUrl);worker.onmessage=e=>finish(e.data);worker.onerror=()=>finish({ok:false,error:'文字生成组件无法启动，请检查本地资源或查看源码。'});
    timer=setTimeout(()=>finish({ok:false,error:'本次生成超时，已停止；请减少递归或规则数量。'}),6000);worker.postMessage({...data,seed:selectedSeed});
   }catch(error){finish({ok:false,error:'文字生成组件不可用；原始规则仍可查看。'});}
   root.__stopTracery=()=>finish({ok:false,error:'已停止本次生成。'});
  });
 }
 next.addEventListener('click',()=>generate((seed+1)|0));reset.addEventListener('click',()=>generate(data.seed));stop.addEventListener('click',()=>root.__stopTracery?.());
 copy.addEventListener('click',async()=>{const text=outputs.join('\n\n');try{
  if(navigator.clipboard?.writeText)await navigator.clipboard.writeText(text);
  else{const textarea=node('textarea',text,document.body);textarea.setAttribute('readonly','');textarea.style.cssText='position:fixed;opacity:0;pointer-events:none';textarea.select();const ok=document.execCommand('copy');textarea.remove();if(!ok)throw new Error('copy');}
  status.textContent='已复制结果';
 }catch(error){status.textContent='复制未完成，可在全屏中长按选取文字。';}});
 window.rikkaPrepareExport=()=>{if(!exporting){exporting=true;root.classList.add('tracery-export');}};
 window.rikkaFinishExport=purpose=>{if(purpose==='snapshot'){exporting=false;root.classList.remove('tracery-export');}};
 await generate(data.seed);
};
})();
