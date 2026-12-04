(async()=>{
const f=window.EntertainmentFixtures,$=id=>document.getElementById(id);
const records=await fetch('node-results.json').then(r=>r.json());
const format=x=>JSON.stringify(x,null,2);
const bodyKeys={sun:'Sun',moon:'Moon',mercury:'Mercury',venus:'Venus',mars:'Mars',jupiter:'Jupiter',saturn:'Saturn',uranus:'Uranus',neptune:'Neptune',pluto:'Pluto',chiron:'Chiron'};
function compute(input=f.birth){const origin=new CircularNatal.Origin(input);return{origin,chart:new CircularNatal.Horoscope({origin,houseSystem:$('house').value,zodiac:$('zodiac').value,aspectPoints:['bodies','points','angles'],aspectWithPoints:['bodies','points','angles'],aspectTypes:['major','minor']})};}
function dataFor(chart){return{planets:Object.fromEntries(Object.entries(bodyKeys).filter(([key])=>chart.CelestialBodies[key]).map(([key,label])=>[label,[chart.CelestialBodies[key].ChartPosition.Ecliptic.DecimalDegrees]])),cusps:chart.Houses.map(x=>x.ChartPosition.StartPosition.Ecliptic.DecimalDegrees)};}
for(const key of f.houseSystems)$('house').add(new Option(key,key));$('house').value='whole-sign';
function renderChart(){
 const start=performance.now(),{origin,chart}=compute(),data=dataFor(chart),paper=$('astro-paper');paper.replaceChildren();
 const width=$('native-size').checked?800:Math.min(700,Math.max(240,paper.parentElement.clientWidth));
 if($('chart-mode').value==='cluster')Object.values(data.planets).forEach((pos,i)=>pos[0]=250+i*.12);
 if($('chart-mode').value==='aspect-diagnostic')data.planets={Sun:[0],Moon:[90],Mercury:[120],Venus:[180],Mars:[60],Jupiter:[270]};
 const draw=new astrochart.Chart('astro-paper',width,width);const radix=draw.radix(data);
 const calculatedAspects=new astrochart.AspectCalculator(data.planets,draw.settings).radix(data.planets);
 if($('chart-mode').value==='explicit-aspects')radix.aspects(calculatedAspects);else radix.aspects();
 if($('chart-mode').value==='transit'){
  const next=compute({...f.birth,year:2026,month:11,date:3});radix.transit(dataFor(next.chart)).aspects();
 }
 $('astro-summary').textContent=$('chart-mode').value==='aspect-diagnostic'?`合成诊断角度：0 / 60 / 90 / 120 / 180 / 270° · ${width}px`:`${origin.utcTimeFormatted} · ${origin.timezone.name} · ${chart.SunSign.label} · ${width}px`;
 $('astro-raw').textContent=format({RenderedData:data,origin:{timezone:origin.timezone.name,utc:origin.utcTimeFormatted},Sun:chart.CelestialBodies.sun,Ascendant:chart.Ascendant,Houses:chart.Houses});
 const aspectLines=[...paper.querySelectorAll('line[data-name]')];
 window.probe.lastChart={summary:{sun:chart.CelestialBodies.sun.ChartPosition.Ecliptic.DecimalDegrees,moon:chart.CelestialBodies.moon.ChartPosition.Ecliptic.DecimalDegrees,ascendant:chart.Ascendant.ChartPosition.Ecliptic.DecimalDegrees},width,calculatedAspectCount:calculatedAspects.length,drawnAspectLines:aspectLines.length,visibleAspectLines:aspectLines.filter(line=>!['transparent','none'].includes(line.getAttribute('stroke'))).length,renderMs:performance.now()-start};
}
window.probe={records,renderChart,compute};
for(const id of ['house','zodiac','chart-mode','native-size'])$(id).addEventListener('change',renderChart);
for(const [id,...v] of f.calendar)$('calendar-case').add(new Option(`${id} · ${v.slice(0,3).join('-')} ${v[3]}:${String(v[4]).padStart(2,'0')}`,id));
function renderCalendar(){
 const id=$('calendar-case').value,sect=+$('sect').value,v=f.calendar.find(x=>x[0]===id).slice(1),tyme=records.samples.tyme.rows.find(x=>x.id===id&&x.sect===sect);
 let native;
 try{const solar=Solar.fromYmdHms(...v),lunar=solar.getLunar(),p=lunar.getEightChar();p.setSect(sect);native={raw:p.toString(),solarRaw:solar.toFullString(),lunarRaw:lunar.toFullString(),pillars:[p.getYear(),p.getMonth(),p.getDay(),p.getTime()]};}
 catch(e){native={error:e.message};}
 $('tyme-native').textContent=tyme.error||`${tyme.raw}\n${tyme.lunarRaw}`;
 $('lunar-native').textContent=native.error||`${native.raw}\n\n${native.solarRaw}\n\n${native.lunarRaw}`;
 $('tyme-raw').textContent=format(tyme);$('lunar-raw').textContent=format(native);
 $('calendar-status').textContent=tyme.error||native.error?'本例存在日期拒绝或两库处理差异，请展开原始记录。':JSON.stringify(tyme.pillars)===JSON.stringify(native.pillars)?'本例四柱一致（同作者两库对照）。':'本例四柱不同。';
 window.probe.lastCalendar={tyme,native};
}
for(const id of ['calendar-case','sect'])$(id).addEventListener('change',renderCalendar);
for(const sign of f.signs)$('sign').add(new Option(sign,sign));$('sign').value='双子座';
function rng(seed){let s=2166136261;for(const c of seed)s=Math.imul(s^c.charCodeAt(0),16777619)>>>0;return()=>{s+=0x6D2B79F5;let t=Math.imul(s^(s>>>15),1|s);t^=t+Math.imul(t^(t>>>7),61|t);return((t^(t>>>14))>>>0)/4294967296;};}
function renderDaily(){
 const sign=$('sign').value,date=$('daily-date').value,seed=$('daily-seed').value;
 tracery.setRng(rng(date+'|'+sign+'|'+seed));let text;
 try{text=tracery.createGrammar({...f.grammar,sign:[sign]}).flatten('#origin#');}finally{tracery.setRng(Math.random);}
 $('daily-native').textContent=text;$('daily-raw').textContent=format({date,seed,grammar:f.grammar,text});return text;
}
$('generate').addEventListener('click',renderDaily);
const survey=new Survey.Model(f.survey);window.probe.survey=survey;
if(matchMedia('(prefers-color-scheme:dark)').matches&&window.SurveyTheme?.DefaultDark)survey.applyTheme(SurveyTheme.DefaultDark);
survey.onComplete.add(sender=>{$('survey-raw').textContent=format(sender.data);window.probe.surveyResult=sender.data;});
let surveyRendered=false;
document.querySelectorAll('[data-tab]').forEach(button=>button.addEventListener('click',()=>{
 document.querySelectorAll('[data-tab]').forEach(b=>b.setAttribute('aria-selected',String(b===button)));
 document.querySelectorAll('.tab-content').forEach(s=>s.classList.toggle('hidden',s.id!==button.dataset.tab));
 if(button.dataset.tab==='astro')renderChart();
 if(button.dataset.tab==='quiz'&&!surveyRendered){survey.render($('survey-host'));surveyRendered=true;}
}));
renderChart();renderCalendar();renderDaily();
Object.assign(window.probe,{renderCalendar,renderDaily});
$('status').textContent='本地库已加载 · 点击标签切换 · 所有输入均为合成数据';window.probe.ready=true;
})().catch(error=>{document.getElementById('status').textContent='加载失败：'+error.message;window.probeError=error.stack;console.error(error);});
