const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),{createHash}=require('node:crypto');
const root=path.resolve(__dirname,'..'),out=path.join(root,'build/entertainment-aux-20261203'),base=path.join(root,'build/entertainment-eval-20261203');
const ref=JSON.parse(fs.readFileSync(path.join(out,'reference-data.json'))),jvm=JSON.parse(fs.readFileSync(path.join(out,'jvm-results.json')));
const manifest=JSON.parse(fs.readFileSync(path.join(out,'source-manifest.json'))),aux=require('./entertainment-probe/auxiliary.cjs');
const {Solar}=require(path.join(base,'node_modules/lunar-javascript'));
const {Temporal}=require(path.join(out,'node_modules/@js-temporal/polyfill/dist/index.cjs'));
const Survey=require(path.join(base,'node_modules/survey-core/survey.core.min.js'));
const tracery=require(path.join(root,'app/src/main/assets/html/renderers/tracery-v1/tracery-grammar-2.8.4.js'));
const tests=[],findings=[];function test(name,body){body();tests.push(name);}
test('all source and unmodified runtime files retain recorded digests',()=>{for(const row of [...manifest.sources,...manifest.npm.flatMap(p=>p.files)])assert.equal(createHash('sha256').update(fs.readFileSync(path.join(out,row.path))).digest('hex'),row.sha256);});
const calendar={days:ref.calendar.length,lunarMismatches:[],tymeMismatches:[]};
for(const [i,row]of ref.calendar.entries()){
 const [y,m,d]=row.date.split('-').map(Number),l=Solar.fromYmd(y,m,d).getLunar(),actual=[l.getYear(),l.getMonth(),l.getDay()];
 if(JSON.stringify(actual)!==JSON.stringify(row.lunar))calendar.lunarMismatches.push({reference:row,actual});
 assert.equal(jvm.calendar[i].date,row.date);if(JSON.stringify(jvm.calendar[i].lunar)!==JSON.stringify(row.lunar))calendar.tymeMismatches.push({reference:row,actual:jvm.calendar[i].lunar});
}
test('731 independently sourced HKO calendar dates agree with Lunar',()=>assert.deepEqual(calendar.lunarMismatches,[]));
test('731 independently sourced HKO calendar dates agree with Tyme JVM',()=>assert.deepEqual(calendar.tymeMismatches,[]));
test('HKO repeated month marker preserves leap month rather than collapsing it',()=>assert.deepEqual(ref.calendar.find(x=>x.date==='2023-03-22').lunar,[2023,-2,1]));
test('60 native stem-branch names are unique and preserve cycle endpoints',()=>{assert.equal(new Set(jvm.sixtyCycle).size,60);assert.equal(jvm.sixtyCycle[0],'甲子');assert.equal(jvm.sixtyCycle[59],'癸亥');});
const timezone=[];
for(const row of ref.timezones){
 const p=Temporal.PlainDateTime.from(row.local),input={year:p.year,month:p.month,day:p.day,hour:p.hour,minute:p.minute,second:p.second,timeZone:row.zone};
 const seen={id:row.id,referenceVersion:row.referenceVersion,reference:row.validInstants,status:row.status,jvm:jvm.timezones.find(x=>x.id===row.id),temporal:{}};
 for(const policy of ['reject','earlier','later'])try{seen.temporal[policy]=Temporal.ZonedDateTime.from(input,{disambiguation:policy,overflow:'reject'}).toInstant().toString();}catch(e){seen.temporal[policy]={error:e.name};}
 test('Temporal explicit ambiguity policy '+row.id,()=>{if(row.status==='normal')assert.equal(typeof seen.temporal.reject,'string');else assert.equal(seen.temporal.reject.error,'RangeError');});
 if(row.status==='normal'&&seen.temporal.reject!==row.validInstants[0])findings.push({id:'temporal-stale-'+row.id,detail:'Temporal uses runtime Intl data; adding the polyfill does not update tzdb',evidence:seen});
 const canonical=s=>new Date(s).toISOString();
 if(JSON.stringify(seen.jvm.validInstants.map(canonical).sort())!==JSON.stringify(row.validInstants.map(canonical).sort()))findings.push({id:'jvm-stale-'+row.id,detail:'JDK ZoneRules data differs from pinned IANA 2026f reference',evidence:seen.jvm});
 timezone.push(seen);
}
test('invalid calendar date and unknown zone are rejected explicitly',()=>{
 assert.throws(()=>Temporal.ZonedDateTime.from({year:2023,month:2,day:29,timeZone:'UTC'},{overflow:'reject'}),RangeError);
 assert.throws(()=>Temporal.ZonedDateTime.from({year:2026,month:1,day:1,timeZone:'Unknown/Nowhere'},{disambiguation:'reject'}),RangeError);
});
const items=ref.ipip.items;test('official IPIP pool contains 50 uniquely keyed original items',()=>{assert.equal(items.length,50);assert.equal(new Set(items.map(x=>x.id)).size,50);for(let domain=1;domain<=5;domain++)assert.equal(items.filter(x=>x.domain===domain).length,10);});
for(const [label,answers,expected]of [['neutral',aux.neutral(items),30],['keyed-high',Object.fromEntries(items.map(i=>['ipip_'+i.id,i.direction==='+'?5:1])),50],['keyed-low',Object.fromEntries(items.map(i=>['ipip_'+i.id,i.direction==='+'?1:5])),10]])test('official reverse-scored sums '+label,()=>assert.deepEqual(aux.score(items,answers),[expected,expected,expected,expected,expected]));
for(const value of [0,6,'3',null,NaN])test('invalid IPIP response is not coerced '+String(value),()=>assert.throws(()=>aux.score(items,{...aux.neutral(items),ipip_1:value})));
test('missing IPIP responses do not silently become neutral',()=>assert.throws(()=>aux.score(items,{})));
test('original SurveyJS expressions independently reproduce keyed sums for all response patterns',()=>{
 const survey=new Survey.Model(aux.surveyDefinition(ref.ipip));assert.equal(survey.getAllQuestions().length,50);
 for(const responses of [aux.neutral(items),Object.fromEntries(items.map(i=>['ipip_'+i.id,i.direction==='+'?5:1])),Object.fromEntries(items.map(i=>['ipip_'+i.id,i.direction==='+'?1:5]))]){
  survey.data=responses;assert.deepEqual(Array.from({length:5},(_,n)=>survey.getCalculatedValueByName('domain_'+(n+1)).value),aux.score(items,responses));
 }survey.dispose();
});
test('Unicode source defines twelve distinct zodiac symbols with text presentation',()=>{assert.equal(ref.unicode.symbols.length,12);assert.equal(new Set(ref.unicode.symbols.map(x=>x.symbol)).size,12);for(const x of ref.unicode.symbols){assert.equal([...x.symbol].length,1);assert.equal([...x.textSymbol].length,2);assert.equal([...x.textSymbol][1],'\ufe0e');}});
test('corpus contains a full 78-card pool and three-card draws have no replacement',()=>{assert.equal(ref.corpora.cards.length,78);const result=aux.draw(ref.corpora.cards,'aux.2026.12.03',3);assert.equal(new Set(result.map(x=>x.suit+'-'+x.rank)).size,3);});
test('corpus sample is reproducible and can draw every entry once',()=>{assert.deepEqual(aux.draw(ref.corpora.cards,'a',3),aux.draw(ref.corpora.cards,'a',3));assert.equal(new Set(aux.draw(ref.corpora.cards,'a',78).map(x=>x.suit+'-'+x.rank)).size,78);assert.notDeepEqual(aux.draw(ref.corpora.cards,'a',3),aux.draw(ref.corpora.cards,'b',3));assert.throws(()=>aux.draw(ref.corpora.cards,'a',79));});
test('external corpus text stays literal when inserted into Tracery rules',()=>{const literal='The #1 [hero] <img src="https://invalid.test/x">';assert.equal(tracery.createGrammar({origin:['#value#'],value:[aux.literal(literal)]}).flatten('#origin#'),literal);});
const report={runtime:{node:process.version,icu:process.versions.icu,tz:process.versions.tz,jvm:jvm.timezones[0].tzdb,reference:'IANA 2026f'},passed:tests.length,tests,findings,calendar,timezone,ipip:{items:50,neutral:aux.score(items,aux.neutral(items)),normsProvided:false},sample:{cards:aux.draw(ref.corpora.cards,'aux.2026.12.03',3)},sixtyCycle:jvm.sixtyCycle};
fs.writeFileSync(path.join(out,'results.json'),JSON.stringify(report,null,2)+'\n');console.log(JSON.stringify({checks:tests.length,calendarDays:calendar.days,lunarDifferences:calendar.lunarMismatches.length,tymeDifferences:calendar.tymeMismatches.length,runtime:report.runtime,findings:findings.map(x=>({id:x.id,detail:x.detail}))}));
