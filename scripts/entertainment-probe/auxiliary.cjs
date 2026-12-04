(function(root,factory){if(typeof module==='object')module.exports=factory();else root.EntertainmentAuxiliary=factory();})(typeof globalThis==='object'?globalThis:this,function(){
function score(items,answers){
 const totals=[0,0,0,0,0];
 for(const item of items){const value=answers['ipip_'+item.id];if(typeof value!=='number'||!Number.isInteger(value)||value<1||value>5)throw Error('Missing or invalid response: '+item.id);totals[item.domain-1]+=item.direction==='+'?value:6-value;}
 return totals;
}
function random(seed){let n=2166136261;for(const c of String(seed))n=Math.imul(n^c.charCodeAt(0),16777619)>>>0;return()=>{n+=0x6D2B79F5;let x=Math.imul(n^(n>>>15),1|n);x^=x+Math.imul(x^(x>>>7),61|x);return((x^(x>>>14))>>>0)/4294967296;};}
function draw(cards,seed,count=3){
 if(!Number.isInteger(count)||count<1||count>cards.length)throw Error('Invalid draw count');
 const indices=Array.from(cards,(_,i)=>i),rng=random(seed);
 for(let n=indices.length-1;n>0;n--){const i=Math.floor(rng()*(n+1));[indices[n],indices[i]]=[indices[i],indices[n]];}
 return indices.slice(0,count).map(i=>cards[i]);
}
function surveyDefinition(ipip){return{title:'IPIP · 50-item reference',description:'Original English items and official keyed sums. Synthetic responses for local software QA.',showProgressBar:'top',showQuestionNumbers:'on',completeText:'Show raw sums',pageNextText:'Next',pagePrevText:'Previous',
calculatedValues:Array.from({length:5},(_,n)=>({name:'domain_'+(n+1),includeIntoResult:true,expression:ipip.items.filter(item=>item.domain===n+1).map(item=>item.direction==='+'?'{ipip_'+item.id+'}':'(6 - {ipip_'+item.id+'})').join(' + ')})),
pages:Array.from({length:5},(_,page)=>({name:'page'+page,elements:ipip.items.slice(page*10,page*10+10).map(item=>({type:'radiogroup',name:'ipip_'+item.id,title:item.text,isRequired:true,choices:[{value:1,text:'1 · Very Inaccurate'},{value:2,text:'2 · Moderately Inaccurate'},{value:3,text:'3 · Neither Accurate Nor Inaccurate'},{value:4,text:'4 · Moderately Accurate'},{value:5,text:'5 · Very Accurate'}]}))})),completedHtml:'<h3>Reference responses complete</h3><p>Raw keyed sums appear below. No population percentiles are calculated.</p>'};}
function neutral(items){return Object.fromEntries(items.map(item=>['ipip_'+item.id,3]));}
function literal(text){return String(text).replace(/[\\#\[\]]/g,c=>'\\'+c);}
return{score,random,draw,surveyDefinition,neutral,literal};
});
