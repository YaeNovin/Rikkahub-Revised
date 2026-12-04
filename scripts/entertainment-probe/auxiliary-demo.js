(async()=>{
const $=id=>document.getElementById(id),a=EntertainmentAuxiliary;
const [ref,result,jvm,refs]=await Promise.all(['reference-data.json','results.json','jvm-results.json','auxiliary-references.json'].map(name=>fetch(name).then(r=>r.json())));
function output(id,value){$(id).textContent=typeof value==='string'?value:JSON.stringify(value,null,2);}
function calendar(){const source=ref.calendar.find(x=>x.date===$('date').value);if(!source){output('calendar-output','该日期不在本轮参考范围内');return;}
 const [y,m,d]=source.date.split('-').map(Number),l=Solar.fromYmd(y,m,d).getLunar();const tyme=jvm.calendar.find(x=>x.date===source.date);
 window.auxProbe.calendar={reference:source.lunar,lunar:[l.getYear(),l.getMonth(),l.getDay()],tyme:tyme.lunar};
 output('calendar-output',`${source.date}\nHKO：${JSON.stringify(source.lunar)}\nTyme：${JSON.stringify(tyme.lunar)}\nLunar：${JSON.stringify(window.auxProbe.calendar.lunar)}\n原始年表：${source.value}\n负月份代表闰月。`);
}
window.auxProbe={ref,result,jvm};$('date').addEventListener('change',calendar);calendar();
for(const name of jvm.sixtyCycle){const span=document.createElement('span');span.textContent=name;$('cycle').append(span);}
for(const quote of refs.classical.quotes){const b=document.createElement('blockquote');b.textContent=quote;$('classical').append(b);}
const credit=document.createElement('a');credit.href=refs.classical.url;credit.textContent=refs.classical.title;$('classical').append(credit);
for(const sample of ref.timezones)$('time-case').add(new Option(sample.id+' · '+sample.zone,sample.id));
function time(){const row=ref.timezones.find(x=>x.id===$('time-case').value),parts=temporal.Temporal.PlainDateTime.from(row.local);let actual;
 try{actual={instant:temporal.Temporal.ZonedDateTime.from({year:parts.year,month:parts.month,day:parts.day,hour:parts.hour,minute:parts.minute,second:parts.second,timeZone:row.zone},{disambiguation:$('policy').value,overflow:'reject'}).toInstant().toString()};}
 catch(e){actual={error:e.name};}
 output('time-reference',{local:row.local,zone:row.zone,status:row.status,version:row.referenceVersion,validInstants:row.validInstants});output('time-browser',actual);output('time-jvm',jvm.timezones.find(x=>x.id===row.id));window.auxProbe.time={id:row.id,actual,reference:row};
}
for(const id of ['time-case','policy'])$(id).addEventListener('change',time);time();
for(const entry of ref.unicode.symbols){const card=document.createElement('div');card.className='panel';const glyph=document.createElement('div');glyph.className='symbol';glyph.textContent=entry.textSymbol;card.append(glyph);const label=document.createElement('div');label.textContent=entry.label+' → '+entry.codepoint;card.append(label);const detail=document.createElement('div');detail.className='source';detail.textContent=entry.unicodeName;card.append(detail);$('symbol-grid').append(card);}
function draw(){const chosen=a.draw(ref.corpora.cards,$('seed').value,3);$('cards').replaceChildren();for(const card of chosen){const box=document.createElement('article');box.className='panel';const title=document.createElement('h3');title.textContent=card.name;box.append(title);const keys=document.createElement('p');keys.textContent=card.keywords.join(' · ');box.append(keys);const text=document.createElement('p');text.textContent=card.meanings.light[0];box.append(text);const details=document.createElement('details');const summary=document.createElement('summary');summary.textContent='原始记录';details.append(summary);const raw=document.createElement('pre');raw.className='raw';raw.textContent=JSON.stringify(card,null,2);details.append(raw);box.append(details);$('cards').append(box);}window.auxProbe.cards=chosen.map(x=>x.suit+'-'+x.rank);return chosen;}
$('draw').addEventListener('click',draw);draw();
const survey=new Survey.Model(a.surveyDefinition(ref.ipip));if(matchMedia('(prefers-color-scheme:dark)').matches&&window.SurveyTheme?.DefaultDark)survey.applyTheme(SurveyTheme.DefaultDark);
survey.onComplete.add(sender=>{const sums=a.score(ref.ipip.items,sender.data),native=Array.from({length:5},(_,n)=>sender.getCalculatedValueByName('domain_'+(n+1)).value);output('ipip-result',{domains:ref.ipip.domains,rawSums:sums,nativeExpressionSums:native,range:[10,50],normsProvided:false});window.auxProbe.scores=sums;});
$('synthetic').addEventListener('click',()=>{survey.data=a.neutral(ref.ipip.items);});window.auxProbe.survey=survey;let rendered=false;
document.querySelectorAll('[data-tab]').forEach(button=>button.addEventListener('click',()=>{document.querySelectorAll('[data-tab]').forEach(b=>b.setAttribute('aria-selected',String(b===button)));document.querySelectorAll('.tab-content').forEach(section=>section.classList.toggle('hidden',section.id!==button.dataset.tab));if(button.dataset.tab==='ipip'&&!rendered){survey.render($('survey-host'));rendered=true;}}));
window.auxProbe.ready=true;$('status').textContent='已加载本地资料 · 来源链接仅在点击后访问';
})().catch(error=>{document.getElementById('status').textContent='加载失败：'+error.message;window.auxProbeError=error.stack;console.error(error);});
