// Executes pinned, unmodified vendor distributions. Findings are preserved, not patched.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const {createHash}=require('node:crypto'),{spawnSync}=require('node:child_process');
const root=path.resolve(__dirname,'..'),out=path.join(root,'build/entertainment-eval-20261203');
const f=require('./entertainment-probe/fixtures.cjs');
const {Origin,Horoscope}=require(path.join(out,'node_modules/circular-natal-horoscope-js/dist/index.js'));
const {Solar}=require(path.join(out,'node_modules/lunar-javascript'));
const tracery=require(path.join(root,'app/src/main/assets/html/renderers/tracery-v1/tracery-grammar-2.8.4.js'));
const Survey=require(path.join(out,'node_modules/survey-core/survey.core.min.js'));

function horoscope(input=f.birth,houseSystem='whole-sign',zodiac='tropical'){
 const origin=new Origin(input);
 const chart=new Horoscope({origin,houseSystem,zodiac,aspectPoints:['bodies','points','angles'],aspectWithPoints:['bodies','points','angles'],aspectTypes:['major','minor']});
 return {origin,chart};
}
if(process.argv[2]==='--polar'){
 try{const {chart}=horoscope({...f.birth,latitude:78.22,longitude:15.65},process.argv[3]);
  const values=chart.Houses.map(x=>x.ChartPosition.StartPosition.Ecliptic.DecimalDegrees);
  console.log(JSON.stringify({houseSystem:process.argv[3],cusps:values,finite:values.every(Number.isFinite)}));
 }catch(e){console.log(JSON.stringify({houseSystem:process.argv[3],error:e.message}));}
 process.exit(0);
}
const tests=[],findings=[],samples={};
function test(name,body){body();tests.push(name);}
function finding(id,detail,evidence){findings.push({id,detail,evidence});}
function rawSnapshot(chart){return JSON.parse(JSON.stringify({Angles:chart.Angles,Aspects:chart.Aspects,CelestialBodies:chart.CelestialBodies,CelestialPoints:chart.CelestialPoints,Houses:chart.Houses,SunSign:chart.SunSign}));}
function compact(chart){return {sun:chart.CelestialBodies.sun.ChartPosition.Ecliptic.DecimalDegrees,moon:chart.CelestialBodies.moon.ChartPosition.Ecliptic.DecimalDegrees,ascendant:chart.Ascendant.ChartPosition.Ecliptic.DecimalDegrees,cusps:chart.Houses.map(x=>x.ChartPosition.StartPosition.Ecliptic.DecimalDegrees),sign:chart.SunSign.label,aspects:chart.Aspects.all.length};}
test('all original vendor file digests match the staged archive manifest',()=>{
 for(const p of JSON.parse(fs.readFileSync(path.join(out,'vendor-manifest.json'))))for(const item of p.files)
  assert.equal(createHash('sha256').update(fs.readFileSync(path.join(out,item.path))).digest('hex'),item.sha256,item.path);
});

const born=horoscope();samples.natal={input:f.birth,timezone:born.origin.timezone.name,utc:born.origin.utcTimeFormatted,summary:compact(born.chart),raw:rawSnapshot(born.chart)};
test('CNH official example returns ten planets twelve houses and finite longitudes',()=>{
 assert(born.chart.CelestialBodies.all.length>=10);assert.equal(born.chart.Houses.length,12);
 for(const key of ['sun','moon','mercury','venus','mars','jupiter','saturn','uranus','neptune','pluto'])assert(born.chart.CelestialBodies[key]);
 for(const body of born.chart.CelestialBodies.all){const n=body.ChartPosition.Ecliptic.DecimalDegrees;assert(Number.isFinite(n)&&n>=0&&n<360);}
 assert.equal(samples.natal.utc,'2020-12-01T21:30:00Z');
});
for(const system of f.houseSystems)for(const zodiac of ['tropical','sidereal']){
 test(`CNH ${system}/${zodiac} produces valid ordinary-latitude output`,()=>{
  const {chart}=horoscope(f.birth,system,zodiac);assert.equal(chart.Houses.length,12);
  assert(chart.Houses.every(x=>Number.isFinite(x.ChartPosition.StartPosition.Ecliptic.DecimalDegrees)));
 });
}
test('CNH repeated construction is reproducible',()=>assert.deepEqual(compact(horoscope().chart),samples.natal.summary));
samples.polar=[];
for(const system of f.houseSystems){
 const run=spawnSync(process.execPath,[__filename,'--polar',system],{timeout:4000,encoding:'utf-8'});
 const result=run.error?{houseSystem:system,error:run.error.code}:JSON.parse(run.stdout.trim());samples.polar.push(result);
 if(result.error||!result.finite)finding('polar-'+system,'原版高纬度结果需要检查和回退',result);
}
samples.timezones=[];
for(const [name,latitude,longitude] of [['Mexico City',19.43,-99.13],['Shanghai',31.23,121.47],['Kathmandu',27.72,85.32]]){
 const input={year:2026,month:6,date:1,hour:12,minute:0,latitude,longitude};const {origin}=horoscope(input);
 const parts=Object.fromEntries(new Intl.DateTimeFormat('en-GB',{timeZone:origin.timezone.name,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',hourCycle:'h23'}).formatToParts(origin.utcTime.toDate()).filter(p=>p.type!=='literal').map(p=>[p.type,p.value]));
 const matches=+parts.hour===input.hour&&+parts.minute===input.minute&&+parts.day===input.date&&+parts.month===input.month+1;
 const row={name,input,timezone:origin.timezone.name,libraryUtc:origin.utcTimeFormatted,intlLocal:parts,matches};samples.timezones.push(row);
 if(!matches)finding('timezone-'+name,'随包时区规则与本机 ICU 时区结果不一致',row);
}
const pkg=JSON.parse(fs.readFileSync(path.join(out,'node_modules/circular-natal-horoscope-js/package.json')));
if(!fs.existsSync(path.join(out,'node_modules/circular-natal-horoscope-js',pkg.module)))finding('cnh-module-path','发布包 module 字段指向未发布的源码；实际测试使用原版 CommonJS dist',{module:pkg.module});
samples.invalidNatal=[];
for(const [name,patch] of [['invalid-day',{year:2023,month:1,date:29}],['dst-gap',{year:2026,month:2,date:8,hour:2,minute:30,latitude:40.71,longitude:-74}],['invalid-latitude',{latitude:95}]]){
 try{const {origin,chart}=horoscope({...f.birth,...patch});samples.invalidNatal.push({name,accepted:true,utc:origin.utcTimeFormatted,...compact(chart)});}catch(e){samples.invalidNatal.push({name,accepted:false,error:e.message});}
}
for(const row of samples.invalidNatal)if(row.accepted)finding('input-'+row.name,'原版接受或自动归一化输入；应用层需要明确校验或消歧',row);
try{horoscope(f.birth,'whole-sign','invalid-zodiac');throw Error('invalid zodiac unexpectedly accepted');}catch(e){test('CNH rejects unsupported zodiac convention',()=>assert(!e.message.includes('unexpectedly accepted')));}

const tyme=JSON.parse(fs.readFileSync(path.join(out,'tyme-results.json')));samples.tyme=tyme;
samples.lunar=[];
for(const [id,...v] of f.calendar)for(const sect of [1,2]){
 let row={id,sect};
 try{
  const solar=Solar.fromYmdHms(...v),lunar=solar.getLunar(),p=lunar.getEightChar();p.setSect(sect);
  row={...row,raw:p.toString(),solarRaw:solar.toFullString(),lunarRaw:lunar.toFullString(),pillars:[p.getYear(),p.getMonth(),p.getDay(),p.getTime()],
   wuxing:[p.getYearWuXing(),p.getMonthWuXing(),p.getDayWuXing(),p.getTimeWuXing()],
   nayin:[p.getYearNaYin(),p.getMonthNaYin(),p.getDayNaYin(),p.getTimeNaYin()],hidden:p.getDayHideGan(),tenGods:[p.getYearShiShenGan(),p.getMonthShiShenGan(),p.getDayShiShenGan(),p.getTimeShiShenGan()],
   lunarDate:[lunar.getYear(),lunar.getMonth(),lunar.getDay()]};
 }catch(e){row.error=e.message;}
 samples.lunar.push(row);
 const other=tyme.rows.find(x=>x.id===id&&x.sect===sect);
 if(id==='invalid-date'){
  test('Tyme rejects invalid calendar day sect '+sect,()=>assert(other.error));
  if(!row.error)finding('lunar-invalid-day-'+sect,'lunar-javascript 接受 2023-02-29，Tyme 拒绝；接入层需要验证日期有效性',row);
 }
 else test(`Tyme/Lunar agreement ${id} sect ${sect}`,()=>{assert(!row.error);assert(!other.error);assert.deepEqual(row.pillars,other.pillars);});
}
test('official lunar calendar conversion and leap-month fixture',()=>{
 assert.deepEqual(samples.lunar.find(x=>x.id==='official-1986').lunarDate,[1986,4,21]);
 assert.deepEqual(samples.lunar.find(x=>x.id==='leap-month').lunarDate,[2023,-2,1]);
});
test('Tyme reproduces global provider state affecting previously created values',()=>assert.notEqual(tyme.globalProvider.before,tyme.globalProvider.after));
finding('tyme-global-provider','八字 Provider 为全局可变状态，已有 LunarHour 的计算结果随之改变',tyme.globalProvider);
finding('calendar-zone-contract','两个历法 API 的数字年月日时输入均未包含时区；本轮为北京时间墙上时间样本，不构成海外时区验证',null);

function seedRandom(seed){let s=2166136261;for(const c of seed)s=Math.imul(s^c.charCodeAt(0),16777619)>>>0;return()=>{s+=0x6D2B79F5;let t=Math.imul(s^(s>>>15),1|s);t^=t+Math.imul(t^(t>>>7),61|t);return((t^(t>>>14))>>>0)/4294967296;};}
function daily(sign,date='2026-12-03',seed='0'){
 tracery.setRng(seedRandom(date+'|'+sign+'|'+seed));
 try{return tracery.createGrammar({...f.grammar,sign:[sign]}).flatten('#origin#');}finally{tracery.setRng(Math.random);}
}
samples.daily=f.signs.map(sign=>({sign,text:daily(sign)}));
test('Tracery original RNG API supports reproducible twelve-sign text',()=>{
 assert.deepEqual(f.signs.map(sign=>({sign,text:daily(sign)})),samples.daily);
 assert(samples.daily.every(row=>row.text.includes(row.sign)&&/#[0-9A-F]{6}/.test(row.text)&&!row.text.includes('undefined')));
 assert.notDeepEqual(f.signs.map(sign=>daily(sign,'2026-12-04')),samples.daily.map(x=>x.text));
});
finding('daily-authoring','Tracery 原版只展开文字规则；日期种子映射、中文文案和卡片展示是本次合成样例，并非库自带运势或评测',null);

test('SurveyJS original model evaluates conditional questions and score expressions',()=>{
 const survey=new Survey.Model(f.survey);assert.equal(survey.getQuestionByName('place').isVisible,false);
 survey.setValue('path','trail');assert.equal(survey.getQuestionByName('place').isVisible,true);
 survey.data={path:'trail',gift:'map',place:'云港',energy:4};assert.equal(survey.getCalculatedValueByName('exploration').value,8);
 samples.survey={data:survey.data,score:survey.getCalculatedValueByName('exploration').value};survey.dispose();
});
const performanceRows=[];
for(const [name,count,run] of [['CNH',40,()=>horoscope()],['Lunar',500,()=>Solar.fromYmdHms(1990,12,23,8,37,0).getLunar().getEightChar().toString()],['Tracery',500,()=>daily('双子座')]]){
 const values=[];for(let i=0;i<count;i++){const start=performance.now();run();values.push(performance.now()-start);}values.sort((a,b)=>a-b);
 performanceRows.push({name,count,p50Ms:values[Math.floor(count*.5)],p95Ms:values[Math.floor(count*.95)]});
}
const report={runtime:{node:process.version,icu:process.versions.icu,tz:process.versions.tz},passed:tests.length,tests,findings,performance:performanceRows,samples};
fs.writeFileSync(path.join(out,'node-results.json'),JSON.stringify(report,null,2)+'\n');
console.log(JSON.stringify({passed:tests.length,findings:findings.map(x=>({id:x.id,detail:x.detail})),performance:performanceRows}));
