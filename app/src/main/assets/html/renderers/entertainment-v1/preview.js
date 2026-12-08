/* DOM-only presentation; source is validated JSON, never HTML/JavaScript. */
(function(g){'use strict';
function render(d){
 if(d.error)throw Error(d.error);const root=document.getElementById('renderer');root.replaceChildren();
 const r=RikkaEntertainment.calculate(d);g.__rikkaRenderResult=r;
 function node(tag,text,parent=root,cls){const n=document.createElement(tag);if(text!==undefined)n.textContent=String(text);if(cls)n.className=cls;parent.append(n);return n;}
 function detail(label,parent=root,open=false){const n=node('details',undefined,parent);n.open=open;node('summary',label,n);return n;}
 function table(headers,rows,parent=root,cls){const wrap=node('div',undefined,parent,'table-scroll'),t=node('table',undefined,wrap,cls);wrap.tabIndex=0;wrap.setAttribute('aria-label',headers.join('、')+'，可横向滚动');if(cls!=='pillars')t.style.minWidth='32em';const h=node('tr',undefined,node('thead',undefined,t));headers.forEach(x=>node('th',x,h).scope='col');const body=node('tbody',undefined,t);rows.forEach(row=>{const tr=node('tr',undefined,body);row.forEach(x=>node('td',x,tr));});return t;}
 node('h2',d.title);node('span','娱乐 · 离线',root,'tag');
 if(d.kind==='bazi'){
  node('p','日主 '+r.dayMaster+' · '+r.lunar);
  const overview=table(r.pillars.map(p=>p.label),[r.pillars.map(p=>p.value),r.pillars.map((p,i)=>i===2?'日主':p.tenGod),r.pillars.map(p=>p.stemElement+' / '+p.branchElement)],root,'pillars');
  root.querySelectorAll('.pillars tbody tr:first-child td').forEach(x=>x.className='pillar');
  const hiddenNames={MAIN:'本气',MIDDLE:'中气',RESIDUAL:'余气'};
  const hidden=detail('藏干、十神与四柱详情');
  const cards=node('div',undefined,hidden,'bazi-pillar-details');
  for(const p of r.pillars){const card=node('section',undefined,cards);node('h3',p.label+' '+p.value,card);node('p',p.hidden.map(h=>(hiddenNames[h.type]||h.type)+' '+h.stem+'（'+h.tenGod+' / '+h.element+'）').join('；'),card);node('p','纳音 '+p.nayin+' · '+p.xun+'旬 · 空亡 '+p.void,card);node('p','日主十二运 '+p.dayMasterTerrain+' · 自坐 '+p.selfTerrain,card);}
  if(r.relations){const relations=detail('干支关系');relations.dataset.baziSection='relations';node('p','仅展示五合、六合、六冲、六害配对，不表示合化或吉凶结论。',relations,'meta');
   if(!r.relations.length)node('p','当前四柱没有上述配对。',relations);
   const host=node('div',undefined,relations,'bazi-relations');
   for(const relation of r.relations){const button=node('button',r.pillars[relation.from].label+' ↔ '+r.pillars[relation.to].label+' · '+relation.label+' '+relation.a+' / '+relation.b,host);button.type='button';button.setAttribute('aria-pressed','false');button.addEventListener('click',()=>{
    const selected=button.getAttribute('aria-pressed')!=='true';host.querySelectorAll('button').forEach(b=>b.setAttribute('aria-pressed','false'));button.setAttribute('aria-pressed',String(selected));
    overview.querySelectorAll('tr').forEach(row=>Array.from(row.children).forEach((cell,i)=>cell.classList.toggle('is-related',selected&&(i===relation.from||i===relation.to))));
   });}
  }
  const elements=detail('五行项数与辅助信息');
  for(const [label,counts]of Object.entries(r.elements))node('p',label+'：'+Object.entries(counts).map(([k,v])=>k+' '+v).join(' · '),elements);
  node('p','项数分组统计，不代表旺衰、能量占比或吉凶。',elements);node('p',Object.entries(r.auxiliary).map(([k,v])=>k+' '+v).join(' · '),elements);
  if(r.onset){const timeline=detail('起运与大运');timeline.dataset.baziSection='onset';node('p',(r.onset.forward?'顺行':'逆行')+' · 起运 '+r.onset.timeUtc08+' (UTC+08)',timeline);node('p',r.onset.year+'年 '+r.onset.month+'月 '+r.onset.day+'日 '+r.onset.hour+'时 '+r.onset.minute+'分 · '+r.onset.method,timeline,'meta');node('p','岁数采用传统虚岁范围，不是周岁；不同起运约定不代表精度排名。',timeline,'meta');if(r.decades)table(['大运','传统岁数','干支年范围'],r.decades.map(x=>[x.value,x.startAge+'–'+x.endAge,x.startYear+'–'+x.endYear]),timeline);}
  if(r.onsetComparison){const comparison=detail('起运算法对照');comparison.dataset.baziSection='comparison';table(['约定','交运时刻 (UTC+08)'],r.onsetComparison.map(x=>[x.method,x.timeUtc08]),comparison);}
  if(r.minor){const minor=detail('所选小运（起运年起）');minor.dataset.baziSection='minor';node('p','从所选起运约定的起运年开始，按年列示；小运不等同于流年。',minor,'meta');table(['干支年标签','小运','传统岁数'],r.minor.map(x=>[x.year,x.value,x.age]),minor);}
  if(r.annual)table(['流年（立春至次年立春）','干支'],r.annual.map(x=>[x.year,x.value]),detail('所选流年；非小运'));
  if(r.monthly){const monthly=detail(r.monthlyYear+' 年节令月');monthly.dataset.baziSection='monthly';node('p','立春起十二个月；以节换月，不是农历月。区间左闭右开，时刻为 UTC+08。',monthly,'meta');table(['节令月','起节','至下一节'],r.monthly.map(x=>[x.value,x.start.name+' '+x.start.timeUtc08,x.end.name+' '+x.end.timeUtc08]),monthly);}
  if(r.termBounds){const terms=detail('出生时刻与交节依据');terms.dataset.baziSection='terms';for(const [key,label] of [['previousJie','前一节（含本刻）'],['nextJie','下一节']]){const term=r.termBounds[key];node('p',label+'：'+term.name+' '+term.timeUtc08+' (UTC+08)\n'+term.utc,terms,'meta');}const span=seconds=>{const days=Math.floor(seconds/86400),hours=Math.floor(seconds%86400/3600),minutes=Math.floor(seconds%3600/60);return days+'日 '+hours+'时 '+minutes+'分 '+seconds%60+'秒';};node('p','距前一节 '+span(r.termBounds.sincePreviousSeconds)+'；距下一节 '+span(r.termBounds.untilNextSeconds),terms);}
 }else if(d.kind==='zodiac_daily'){
  node('p',r.sign+' · '+r.date);node('p',r.text,root,'daily');
 }else{
  const viewport=node('div',undefined,root,'science-viewport'),scene=node('div',undefined,viewport,'science-scene');scene.id='astro-paper';
  const css=getComputedStyle(document.documentElement),fg=css.getPropertyValue('--fg').trim(),bg=css.getPropertyValue('--bg').trim(),accent=css.getPropertyValue('--accent').trim();
  if(r.cusps.length){
   const chart=new astrochart.Chart(scene.id,600,600,{COLOR_BACKGROUND:bg,POINTS_COLOR:fg,SIGNS_COLOR:fg,CIRCLE_COLOR:fg,LINE_COLOR:fg,CUSPS_FONT_COLOR:fg,SYMBOL_AXIS_FONT_COLOR:accent,SHOW_DIGNITIES_TEXT:false,POINTS_TEXT_SIZE:18,CUSPS_STROKE:1});
   chart.radix({planets:Object.fromEntries(r.planets.map(p=>[p.id,[p.longitude]])),cusps:r.cusps});
   // The vendor derives AS/MC from quadrant cusps. Equal/whole-sign cusps do not
   // define a true MC; suppress ALL vendor angle labels instead of mislabelling it.
   scene.querySelector('[id$="-radix-axis"]')?.remove();
  }else{
   // No fake house cusps/angles for unknown location or high latitudes.
   const ns='http://www.w3.org/2000/svg',svg=document.createElementNS(ns,'svg');svg.setAttribute('viewBox','0 0 600 600');svg.setAttribute('width','600');svg.setAttribute('height','600');scene.append(svg);
   const element=(tag,attrs,text)=>{const el=document.createElementNS(ns,tag);for(const[k,v]of Object.entries(attrs))el.setAttribute(k,String(v));if(text)el.textContent=text;svg.append(el);return el;};
   const point=(angle,radius)=>[300+radius*Math.cos((180-angle)*Math.PI/180),300-radius*Math.sin((180-angle)*Math.PI/180)];
   element('circle',{cx:300,cy:300,r:275,fill:bg,stroke:fg});element('circle',{cx:300,cy:300,r:215,fill:'none',stroke:fg});
   RikkaEntertainment.signs.forEach((sign,i)=>{const a=point(i*30,215),b=point(i*30,275),t=point(i*30+15,245);element('line',{x1:a[0],y1:a[1],x2:b[0],y2:b[1],stroke:fg});element('text',{x:t[0],y:t[1],fill:fg,'font-size':17,'text-anchor':'middle'},sign);});
   for(const p of r.planets){const t=point(p.longitude,155+(r.planets.indexOf(p)%3)*20);element('text',{x:t[0],y:t[1],fill:accent,'font-size':18,'text-anchor':'middle'},p.label);}
  }
  const svg=scene.querySelector('svg');if(!svg||/NaN|Infinity/.test(svg.outerHTML))throw Error('轮盘几何无效');svg.setAttribute('role','img');svg.setAttribute('aria-label',d.title+'；完整位置见下表');
  node('p',r.houseNote);if(r.ascendant!==null)node('p','上升点 '+r.ascendant.toFixed(2)+'°');
  table(['天体','星座 / 宫内度数','黄经 / 黄纬 (°)'],r.planets.map(p=>[p.label,p.sign+' '+p.degree.toFixed(2)+'°',p.longitude.toFixed(2)+' / '+p.latitude.toFixed(2)]),detail('天体位置',root,true));
  table(['天体','相位 (°)','偏差 / 容许度 (°)'],r.aspects.map(a=>[a.a+' · '+a.b,a.angle,a.orb.toFixed(2)+' / '+a.maxOrb]),detail('主要相位'));
  const info=node('dialog',undefined,root,'science-info');node('h2','坐标与计算规则',info);node('p',r.basis,info);node('p',r.precision,info);info.addEventListener('click',()=>info.close());
  RikkaScienceGestures.install(viewport);
 }
 const meta=detail('计算约定与来源');node('p',r.engine,meta);node('p',r.basis,meta);if(r.precision)node('p',r.precision,meta);
 if(d.time)node('p','本地 '+d.time.localTime+' · '+d.time.timeZone+' '+d.time.offset+'\nUTC '+d.time.utc+'\n时区数据 '+d.time.tzdb,meta,'meta');
 if(d.kind==='bazi'){node('p',r.rules?.day||(r.dayBoundary==='zi23'?'晚子时日柱按次日（23:00 起）':'晚子时日柱按当天（00:00 换日）'),meta);if(r.rules){node('p',r.rules.hour,meta);node('p',r.rules.precision,meta);node('p','输入精度：'+(r.rules.inputPrecision==='minute'?'分钟':'秒')+' · 规则 '+r.rulesetId+' · 结果格式 '+r.resultVersion,meta,'meta');}node('p','所有排盘边界使用固定 UTC+08。Tyme https://6tail.cn/tyme.html',meta);}
 if(d.kind==='astrology')node('p','Astronomy Engine / cosinekitty；AstroChart / AstroDraw；固定版本与 MIT 授权随应用离线提供。宫位制 '+r.houseSystem,meta);
 if(d.kind==='zodiac_daily')node('p',r.basis+' · seed '+r.seed,meta);
 g.__rikkaRenderStatus='ready';
 // One event-driven height bridge: details expansion must not be clipped by the
 // initial inline-card measurement. No timer or polling during chat scrolling.
 let scheduled=false;const report=()=>{if(scheduled)return;scheduled=true;requestAnimationFrame(()=>{scheduled=false;g.RikkaEntertainmentHeight?.changed(root.scrollHeight,innerWidth);});};
 new ResizeObserver(report).observe(root);root.addEventListener('toggle',report,true);report();
}
g.RikkaEntertainmentPreview=render;
})(window);
