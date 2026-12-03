// Real pinned upstream libraries + the production Tracery adapter, on local Node.
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import assert from 'node:assert/strict';
import {fileURLToPath, pathToFileURL} from 'node:url';
import {createHash} from 'node:crypto';
import {loadLibraries, generate, validate, langgenSession, demoGrammar, langgenSeed, versions} from './text-generator-probe/adapter.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const out = path.join(root, 'build/text-generators-20261203');
const assetDir = path.join(root, 'app/src/main/assets/html/renderers');
const started = performance.now(), libs = await loadLibraries(pathToFileURL(out + '/'));
const importMs = performance.now() - started;
const adapter = fs.readFileSync(path.join(assetDir, 'tracery-worker-v1.js'), 'utf8');
const vendor = fs.readFileSync(path.join(assetDir, 'tracery-v1/tracery-grammar-2.8.4.js'), 'utf8');
function tracery(payload) {
  let result, closed = false;
  const context = vm.createContext({console:{log(){},warn(){}}, postMessage:data=>result=structuredClone(data), close:()=>closed=true});
  context.self=context;
  context.importScripts = url => {assert.equal(url,'tracery-v1/tracery-grammar-2.8.4.js');vm.runInContext(vendor, context, {timeout:1000});};
  vm.runInContext(adapter,context,{timeout:1000});context.payload=JSON.stringify(payload);
  vm.runInContext('onmessage({data:JSON.parse(payload)})',context,{timeout:1000});
  assert(closed);assert(result);return result;
}
const tests=[], findings=[];
async function test(name,body){await body();tests.push(name);}
function finding(id,severity,summary,evidence){findings.push({id,severity,summary,evidence});}
const manifest=JSON.parse(fs.readFileSync(path.join(out,'manifest.json'),'utf8'));
await test('pinned vendor hashes and runtime identities',()=>{
  for(const item of manifest.packages)for(const file of item.files){
    const bytes=fs.readFileSync(path.join(out,'node_modules',item.package,file.path));
    assert.equal(createHash('sha256').update(bytes).digest('hex'),file.sha256);
  }
});
const samples={};
for(const engine of ['langgen','lexicon','tracery']){
  const req={engine,seed:'世界观.一号',count:6};
  await test(engine+' plain-text output and serializable result',async()=>{
    const result=await generate(libs,req,tracery);assert.equal(result.items.length,6);
    assert(result.items.every(x=>typeof x.text==='string'&&x.text.length));
    const saved=JSON.parse(JSON.stringify(result));assert.equal(saved.text,result.text);assert(!saved.text.includes('```'));
    samples[engine]=saved;
  });
  await test(engine+' repeated request determinism',async()=>{
    assert.deepEqual((await generate(libs,req,tracery)).items,samples[engine].items);
  });
  await test(engine+' seed diversity and isolation',async()=>{
    const other=await generate(libs,{...req,seed:'世界观.二号'},tracery);
    assert.notDeepEqual(other.items,samples[engine].items);
    assert.deepEqual((await generate(libs,req,tracery)).items,samples[engine].items);
  });
  await test(engine+' requested prefix stable when batch grows',async()=>{
    assert.deepEqual((await generate(libs,{...req,count:3},tracery)).items,samples[engine].items.slice(0,3));
  });
  await test(engine+' request validator rejects malformed input',()=>{
    for(const bad of [{...req,count:0},{...req,count:9},{...req,count:1.2},{...req,seed:''},{...req,seed:'x'.repeat(129)},{...req,script:'fetch(1)'}])assert.throws(()=>validate(bad));
  });
}
await test('langgen ESM and CommonJS agree',async()=>{
  const imported=await import(pathToFileURL(path.join(out,'node_modules/@dropecho/langgen/dist/js/cjs/index.cjs')));
  const cjs=imported.default;assert(cjs.Language);
  const a=new libs.langgen.Language(null,'qa42'),b=new cjs.Language(null,'qa42');
  assert.deepEqual(Array.from({length:8},(_,i)=>a.createWord('key'+i)),Array.from({length:8},(_,i)=>b.createWord('key'+i)));
});
await test('langgen persistent operation replay resumes identically',()=>{
  const s=langgenSession(libs,'world.1');s.word('river');s.word('mountain');const saved=JSON.parse(JSON.stringify(s.snapshot()));
  const restored=langgenSession(libs,saved.seed,saved.operations);
  for(const key of ['city','forest','river','city'])assert.equal(s.word(key),restored.word(key));
});
await test('langgen raw dotted seed collision reproduced and adapter separates it',()=>{
  const raw=seed=>{const l=new libs.langgen.Language(null,seed);return Array.from({length:8},(_,i)=>l.createWord('x'+i));};
  assert.deepEqual(raw('world.1'),raw('world.2'));
  assert.notDeepEqual(raw(langgenSeed('world.1')),raw(langgenSeed('world.2')));
  finding('LANGGEN-SEED-DOT','blocking_without_adapter','Raw langgen seeds are truncated at the first dot; the probe encodes seed bytes before calling the unchanged library.',{rawSeeds:['world.1','world.2'],adapter:'utf8-hex-v1'});
});
await test('langgen vocabulary allocation depends on operation order',()=>{
  const a=langgenSession(libs,'world'),b=langgenSession(libs,'world');const riverA=a.word('river');b.word('mountain');const riverB=b.word('river');
  assert.notEqual(riverA,riverB);
  finding('LANGGEN-STATE','integration_requirement','A seed alone is insufficient for an evolving named vocabulary; persist state or an ordered operation history.',{riverA,riverB});
});
await test('langgen phrases reuse cached semantic words',()=>{
  const language=new libs.langgen.Language(null,'phrase-example');
  const river=language.createWord('river');language.createWord('stone');
  assert(language.createPhrase('river').includes(river));
  assert.equal(language.createWord('river'),river);
});
await test('five published Lexiconlang cultures support both name forms',async()=>{
  for(const culture of ['dwarvish','elvish','orcish','halfling','draconic'])for(const kind of ['given','surname']){
    const result=await generate(libs,{engine:'lexicon',seed:'culture-check',count:8,culture,kind},tracery);
    assert(result.items.every(x=>x.language==='fantasy.'+culture&&x.parts.length&&x.meaning.length));
  }
});
await test('custom Chinese gloss labels are distinct from automatic localization',()=>{
  const culture=structuredClone(libs.fantasy.elvish);
  culture.id='test.custom.zh';
  culture.meaningPacks=[{id:'test.zh',version:'1',meanings:[
    {id:'moon',class:'noun',tags:['nature'],label:'月'},
    {id:'river',class:'noun',tags:['nature'],label:'河'},
    {id:'silver',class:'adjective',tags:['nature'],label:'银'},
    {id:'quiet',class:'adjective',tags:['nature'],label:'静'},
  ]}];
  const name=libs.language.generateName(culture,'given',libs.core.createContext({seed:'custom-zh'}));
  assert(/[银静]/.test(name.translation)&&/[月河]/.test(name.translation));
  samples.customChinese={items:[{text:name.form,meaning:name.translation}],text:name.form};
});
await test('Lexiconlang meaning lookups are order independent in one lexicon',()=>{
  const a=libs.language.buildLexicon(libs.fantasy.dwarvish,libs.core.createContext({seed:'same-world'}));
  const b=libs.language.buildLexicon(libs.fantasy.dwarvish,libs.core.createContext({seed:'same-world'}));
  const water=a.formOf('water'),river=a.formOf('river');assert.equal(b.formOf('river'),river);assert.equal(b.formOf('water'),water);
});
await test('Lexiconlang entity labels are independent of evaluation order',()=>{
  const name=label=>libs.language.generateName(libs.fantasy.elvish,'given',libs.core.createContext({seed:'world'}).child(label)).form;
  const before=name('A');name('B');assert.equal(name('A'),before);assert.notEqual(name('B'),before);
});
await test('Lexiconlang last candidate exclusion reproduced',()=>{
  const culture={id:'test',glyphs:{classes:{C:['k'],V:['a']},syllables:[['C V',1]],wordShapes:[['1',1]]},meaningPacks:[{id:'m',version:'1',meanings:[{id:'first',class:'noun',tags:[],label:'FIRST'},{id:'last',class:'noun',tags:[],label:'LAST'}]}],templates:{given:[[{kind:'compose',parts:[{pick:'noun'}]},1]]}};
  const counts={FIRST:0,LAST:0};for(let i=0;i<256;i++)counts[libs.language.generateName(culture,'given',libs.core.createContext({seed:String(i)})).translation]++;
  assert.equal(counts.LAST,0);assert.equal(counts.FIRST,256);
  finding('LEXICON-CANDIDATE-RANGE','blocking','language 0.3.0 selects nextInt(0, candidates.length - 1), but core nextInt has an exclusive upper bound; the final candidate is unreachable.',counts);
});
await test('Lexiconlang impossible phonotactic constraint still returns output',()=>{
  const glyphs={classes:{C:['k'],V:['a']},syllables:[['C V',1]],wordShapes:[['1',1]],constraints:[{pattern:['C','V'],rule:'forbid'}]};
  const result=libs.language.generateWord(glyphs,libs.core.createContext({seed:'constraints'}));assert.equal(result,'Ka');
  finding('LEXICON-CONSTRAINT','blocking_for_custom_rules','After eight retries, an impossible forbidden cluster is returned instead of being rejected.',{result,forbidden:'C V'});
});
await test('Lexiconlang vocabulary scope follows the whole entity context',()=>{
  const root=libs.core.createContext({seed:'world'}),word=entity=>libs.language.buildLexicon(libs.fantasy.dwarvish,root.child(entity).child('lexicon')).formOf('river');
  const a=word('hero:A'),b=word('hero:B');assert.notEqual(a,b);
  finding('LEXICON-WORLD-VOCABULARY','integration_requirement','The default name call derives a lexicon under each entity context. A shared world vocabulary needs a separately fixed culture seed/context.',{sameMeaning:'river',a,b});
});
await test('Lexiconlang built-in full names may mix cultures',()=>{
  const mismatches=[];for(let i=0;i<32;i++){const n=libs.fantasy.fantasy.withSeed('qa-'+i).npc.name;if(n.given.language!==n.surname.language)mismatches.push({seed:'qa-'+i,race:n.race,given:n.given.language,surname:n.surname.language});}
  assert(mismatches.length>0);
  finding('LEXICON-NPC-CULTURE','blocking_for_npc_preset','fantasy 0.4.0 can independently select cultures for given name and surname, yielding inconsistent NPC metadata.',{samples:32,mismatches:mismatches.length,example:mismatches[0]});
});
await test('published Lexiconlang does not expose current main-branch additions',()=>{
  assert.equal(libs.language.generateName.length,3);assert.equal(libs.language.deriveDialectFromCulture,undefined);
  const en=libs.language.generateName(libs.fantasy.elvish,'given',libs.core.createContext({seed:'locale',locale:'en'}));
  const zh=libs.language.generateName(libs.fantasy.elvish,'given',libs.core.createContext({seed:'locale',locale:'zh'}));assert.equal(en.translation,zh.translation);
  finding('LEXICON-RELEASE-SCOPE','capability_limit','The pinned release has no dialect helper or automatic Chinese gloss localization. Current main-branch documentation must not define the release contract.',{translation:zh.translation});
});
await test('Tracery consumes generated names with consistent scoped variables',async()=>{
  for(const engine of ['langgen','lexicon']){
    const names=samples[engine].items.map(x=>x.text);
    const result=await generate(libs,{engine:'tracery',seed:'story',count:4,grammar:{origin:'#[hero:#names#]story#',names,story:'#hero#写道：欢迎来到这里。——#hero#'}},tracery);
    for(const item of result.items){const [first,last]=item.text.split('——');assert.equal(first.split('写道')[0],last);}
    samples[engine+'Story']=result;
  }
});
await test('Tracery literal output, escaped punctuation and recursive failures',async()=>{
  const literal='<img src="https://external.invalid/x"> [link](https://external.invalid/) #字#';
  const rule=literal.replace(/([\\#\[\]])/g,'\\$1');
  const result=await generate(libs,{engine:'tracery',seed:'literal',count:1,grammar:{origin:rule}},tracery);
  assert.equal(result.text,literal);samples.literal=result;
  await assert.rejects(generate(libs,{engine:'tracery',seed:'r',count:1,grammar:{origin:'#origin#'}},tracery),/递归|限制/);
});
await test('Tracery preserved source adapter and vendor hashes',()=>{
  const m=JSON.parse(fs.readFileSync(path.join(assetDir,'tracery-v1/manifest.json'),'utf8'));
  for(const f of m.files)assert.equal(createHash('sha256').update(fs.readFileSync(path.join(assetDir,'tracery-v1',f.path))).digest('hex'),f.sha256);
});
// Timings measure generation only, with modules imported. Tracery includes VM +
// production-adapter startup per request. They are not Android performance data.
const benchmarks=[];
for(const engine of ['langgen','lexicon','tracery']){
  for(let i=0;i<5;i++)await generate(libs,{engine,seed:'warmup-'+i,count:8},tracery);
  const durations=[],outputs=[];const before=process.memoryUsage().heapUsed;
  for(let i=0;i<125;i++){const begin=performance.now();const r=await generate(libs,{engine,seed:'bench-'+i,count:8},tracery);durations.push(performance.now()-begin);outputs.push(...r.items.map(x=>x.text));}
  durations.sort((a,b)=>a-b);
  benchmarks.push({engine,requests:125,outputs:outputs.length,uniqueOutputs:new Set(outputs).size,totalMs:durations.reduce((a,b)=>a+b,0),p50Ms:durations[62],p95Ms:durations[118],maxMs:durations.at(-1),heapDeltaBytes:process.memoryUsage().heapUsed-before});
}
const report={versions,scope:'local evaluation, not Android integration',node:process.version,importMs,passed:tests.length,tests,findings,benchmarks,samples,
  packageBytes:manifest.packages.map(p=>({name:p.package,version:p.version,archive:p.archiveBytes,unpacked:p.unpackedBytes})),
  qualification:{langgen:'usable behind seed/state adapter; no claim of unique names',lexicon:'defer direct production use until reproduced range and constraint defects are addressed',tracery:'plain text generation and naming-library composition validated with the existing production worker'},
  limitations:['No Android APK/device test','No fixed-seed compatibility claim across future upstream versions','Heap delta is a transient single-process observation, not retained-memory or leak evidence']};
fs.writeFileSync(path.join(out,'node-results.json'),JSON.stringify(report,null,2)+'\n');
console.log(JSON.stringify({passed:tests.length,findings:findings.map(x=>x.id),importMs,benchmarks},null,2));
