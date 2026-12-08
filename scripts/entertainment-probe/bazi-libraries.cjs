// Characterization, not an assertion that every library follows the same school.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),{performance}=require('node:perf_hooks');
const root=path.resolve(__dirname,'../..'),out=path.join(root,'build/bazi-libraries-20261208'),results=path.join(out,'results');
const lunisolar=require(path.join(out,'node_modules/lunisolar'));
const plugin=require(path.join(out,'node_modules/@lunisolar/plugin-char8ex'));
lunisolar.extend(plugin.char8ex);
const lunar=require(path.join(out,'node_modules/lunar-javascript'));
const engine=require(path.join(out,'vendor/bazi-engine/engine/engine.dist.js'));
const tyme=JSON.parse(fs.readFileSync(path.join(results,'tyme.json'),'utf8'));
const sx=JSON.parse(fs.readFileSync(path.join(results,'sxtwl.json'),'utf8'));
let checks=0;function check(value,label){assert(value,label);checks++;}
const gan=Array.from('甲乙丙丁戊己庚辛壬癸'),zhi=Array.from('子丑寅卯辰巳午未申酉戌亥');
const pad=x=>String(x).padStart(2,'0');
const clock=a=>`${a[0]}-${pad(a[1])}-${pad(a[2])} ${pad(a[3])}:${pad(a[4])}:${pad(a[5])}`;
function lsr(a){return lunisolar(clock(a),{isUTC:true});}
function describe(a,isUTC=true){
 const d=lunisolar(clock(a),{isUTC}),c=d.char8ex(1);
 // Lunisolar represents leap month 2 as 102; normalize the encoding before comparison.
 return {pillars:c.list.map(p=>p.toString()),lunar:[d.lunar.year,(d.lunar.isLeapMonth?-1:1)*(d.lunar.month%100),d.lunar.day],
  details:c.list.map(p=>({value:p.toString(),tenGod:p.stemTenGod.name,hidden:p.branch.hiddenStems.map(s=>s.toString()),
   hiddenTenGod:p.branchTenGod.map(g=>g.name),gods:p.gods.map(g=>({key:g.key,name:g.name,level:g.luckLevel})),nayin:p.takeSound,void:p.missing.map(b=>b.toString())})),
  auxiliary:{embryo:c.embryo().toString(),own:c.ownSign().toString(),body:c.bodySign().toString()}};
}
function attempt(fn){try{return {accepted:true,result:fn()};}catch(e){return {accepted:false,error:String(e.message),code:e.code};}}
const rows=[],candidateErrors=[];let started=performance.now();
for(let i=0;i<tyme.rows.length;i++){
 const row=tyme.rows[i],a=row.ymdhms;
 const lResult=attempt(()=>describe(a)),l=lResult.accepted?lResult.result:null;
 const localResult=attempt(()=>describe(a,false));
 if(!l)candidateErrors.push({engine:'lunisolar',id:row.id,clock:row.clock,error:lResult.error});
 const raw=lunar.Solar.fromYmdHms(...a).getLunar().getEightChar();raw.setSect(1);
 const old=[raw.getYear(),raw.getMonth(),raw.getDay(),raw.getTime()];
 const b=engine.paipanStrict('synthetic','男',...a.slice(0,5),'','no');
 if(l){check(l.pillars.length===4,'Lunisolar 4 pillars');check(l.details.every(p=>p.hidden.length===p.hiddenTenGod.length),'hidden ten-god cardinality');}
 check(b.pillars.length===4,'GitHub engine 4 pillars');
 const s=sx.rows[i];check(s.id==='row'+i,'native case identity');
 rows.push({id:row.id,clock:row.clock,tyme:row.zi23,tymeMidnight:row.midnight,lunisolar:l?.pillars??null,
  lunisolarLocal:localResult.result?.pillars??null,lunar:old,baziEngine:b.pillars,
  sxtwl:s.pillars.map(([g,z])=>gan[g]+zhi[z]),lunarDate:{tyme:row.lunar,lunisolar:l?.lunar??null,
   lunisolarLocal:localResult.result?.lunar??null,sxtwl:s.lunar}});
}
const elapsedMs=performance.now()-started;
const ordinary=rows.filter(r=>r.id.startsWith('ordinary'));
const mismatches={};
for(const name of ['lunisolar','lunisolarLocal','lunar','baziEngine','sxtwl'])mismatches[name]=rows.filter(r=>r[name]&&r[name].join(' ')!==r.tyme.join(' '));
const ordinaryMismatches=Object.fromEntries(Object.entries(mismatches).map(([k,rs])=>[k,rs.filter(r=>r.id.startsWith('ordinary'))]));
const lunarMismatches=rows.filter(r=>r.lunarDate.tyme.join(',')!==r.lunarDate.sxtwl.join(',')||(r.lunarDate.lunisolar&&r.lunarDate.tyme.join(',')!==r.lunarDate.lunisolar.join(',')));

const exact=describe([2023,1,15,12,26,0]);
check(exact.details[0].gods.some(x=>x.name==='文昌貴人'),'documented char8ex god');
check(exact.details[2].tenGod==='日主','day master label');
const female=lsr([2023,1,15,12,26,0]).char8ex(0);
check(female.list.map(p=>p.toString()).join(' ')===exact.pillars.join(' '),'gender does not alter pillars');
const embedded=require(path.join(out,'node_modules/lunisolar/plugins/char8ex'));
const corePath=require.resolve(path.join(out,'node_modules/lunisolar'));
delete require.cache[corePath];const embeddedCore=require(corePath);embeddedCore.extend(embedded.default||embedded);
const embeddedChart=embeddedCore('2023-01-15 12:26',{isUTC:true}).char8ex(1);
const embeddedGods=embeddedChart.list.map(p=>p.gods.map(g=>g.name));

const invalid={
 lunisolar:attempt(()=>describe([2023,2,29,12,0,0]).pillars),
 lunar:attempt(()=>lunar.Solar.fromYmdHms(2023,2,29,12,0,0).toYmd()),
 baziEngine:attempt(()=>engine.paipanStrict('synthetic','男',2023,2,29,12,0,'','no')),
 sxtwl:{accepted:true,result:sx.invalidDateResult},
};
const gaps={
 localGap:attempt(()=>lunisolar('2024-03-10 02:30').toDate().toISOString()),
 localOverlap:attempt(()=>lunisolar('2024-11-03 01:30').toDate().toISOString()),
 invalidSex:attempt(()=>lsr([2023,1,15,12,26,0]).char8ex(9).toString()),
};
const instant='2024-01-01T00:00:00Z';
const timezone={zone:process.env.TZ,normalized:describe([2024,1,1,8,0,0]).pillars,
 naiveInstant:lunisolar(new Date(instant)).char8.list.map(p=>p.toString())};
const solar={known:engine.solarCorrection('广州市',new Date(2024,5,1,12,0)),missing:engine.solarCorrection('not-a-city',new Date(2024,5,1,12,0))};
check(solar.known.found===true && solar.missing.found===false,'solar location lookup');
engine.paipanStrict('synthetic','男',2000,2,29,12,0,'not-a-city','yes');
const missingPlaceWarning=engine.getLastWarning();
const dst=engine.applyDst(1990,5,15,10,0);check(dst.dst===1 && dst.hh===9,'China historical DST helper');
check(sx.leap.join('-')==='2023-3-22','native leap month input');
const lunarInput=attempt(()=>lunisolar.fromLunar({year:2023,month:102,day:1},{isUTC:true}).format('YYYY-MM-DD'));

// Compare identical term names and Gregorian years; both cores inherit Shouxing algorithms.
const termNames=['冬至','小寒','大寒','立春','雨水','惊蛰','春分','清明','谷雨','立夏','小满','芒种','夏至','小暑','大暑','立秋','处暑','白露','秋分','寒露','霜降','立冬','小雪','大雪'];
const termDeltas=[];
for(const t of tyme.terms){
 const match=t.clock.match(/^(\d+)年(\d+)月(\d+)日/);assert(match);
 const s=sx.terms.find(x=>termNames[x.index]===t.name&&x.clock[0]===Number(match[1]));
 if(s)termDeltas.push({name:t.name,clock:t.clock,deltaSeconds:(s.jd-t.jd)*86400});
}
check(termDeltas.length>=100,'term correspondence sample size');
const sample=engine.paipanStrict('synthetic','男',2000,2,29,12,0,'','no');
const before=performance.now();for(let i=0;i<500;i++)describe([2000+i%25,1+i%12,1+i%27,12,0,0]);
const batchMs=performance.now()-before;
const report={zone:process.env.TZ,checks,cases:rows.length,ordinaryCases:ordinary.length,elapsedMs,batch:{count:500,ms:batchMs},
 engines:{tyme:'1.5.2',lunar:'1.7.8',lunisolar:'2.6.0',char8ex:'0.2.5',sxtwl:'2.0.7',baziEngine:'1.3.20 / f0d976c6'},
 rows,candidateErrors,ordinaryEligibleCounts:Object.fromEntries(Object.keys(mismatches).map(k=>[k,ordinary.filter(r=>r[k]).length])),
 ordinaryMismatchCounts:Object.fromEntries(Object.entries(ordinaryMismatches).map(([k,v])=>[k,v.length])),
 mismatches,ordinaryMismatches,lunarMismatches,invalid,gaps,timezone,termDeltas,
 extensions:{lunisolar:exact,embeddedGods,standaloneGods:exact.details.map(p=>p.gods.map(g=>g.name)),
 baziEngine:{keys:Object.keys(sample),gods:sample.shenSha,daYun:sample.dy,validation:engine.validateCtx(sample),missingPlaceWarning,dst,solar,lunarInput}},
 packageSizes:JSON.parse(fs.readFileSync(path.join(out,'vendor-manifest.json'),'utf8')).map(x=>({name:x.name,bytes:x.archiveBytes||x.bytes,license:x.license||x.licenseMetadata}))};
fs.writeFileSync(path.join(results,`node-${process.env.TZ.replaceAll('/','_')}.json`),JSON.stringify(report,null,2));
console.log(JSON.stringify({zone:process.env.TZ,checks,cases:rows.length,ordinaryMismatchCounts:report.ordinaryMismatchCounts,lunarMismatches:lunarMismatches.length,
 termComparisons:termDeltas.length,maxTermDeltaSeconds:Math.max(...termDeltas.map(x=>Math.abs(x.deltaSeconds))),invalid,batchMs,missingPlaceWarning}));
