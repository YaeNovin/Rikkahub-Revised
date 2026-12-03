import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {pathToFileURL} from 'node:url';

const root = path.resolve(import.meta.dirname, '..');
const assets = path.join(root, 'app/src/main/assets/text-generators');
const load = name => import(pathToFileURL(path.join(assets, 'lexicon-v1', name)));
const [core, language, fantasy, presets, runner] = await Promise.all([
    load('core/dist/index.js'), load('language/dist/index.js'), load('fantasy/dist/index.js'),
    load('fantasy/dist/language/cultures.js'), import(pathToFileURL(path.join(assets,'lexicon-runner-v1.js'))),
]);
let checks = 0;
const check = (name, body) => { body(); checks++; console.log('PASS', name); };
const ctx = seed => core.createContext({seed});
const tiny = {
    id:'test', glyphs:{classes:{C:['k'],V:['a']},syllables:[['C V',1]],wordShapes:[['1',1]]},
    meaningPacks:[{id:'test',version:'1',meanings:[{id:'first',class:'noun',tags:[],label:'FIRST'},{id:'last',class:'noun',tags:[],label:'LAST'}]}],
    templates:{given:[[{kind:'compose',parts:[{pick:'noun'}]},1]]},
};
const request = (overrides={}) => ({seed:'世界.1',culture:'elvish',kind:'given',entity_ids:['hero:1','hero:2'],meanings:[],glosses:{},...overrides});
const generate = input => JSON.parse(JSON.stringify(runner.generateLexicon(input)));

check('both semantic candidates are reachable across 256 seeds',()=>{
    const counts={FIRST:0,LAST:0};
    for(let i=0;i<256;i++) counts[language.generateName(tiny,'given',ctx(String(i))).translation]++;
    assert.ok(counts.FIRST>70 && counts.LAST>70,JSON.stringify(counts));
});
check('both equal-weight templates remain reachable',()=>{
    const culture={...tiny,templates:{given:[[{kind:'literal',form:'A',translation:'a'},1],[{kind:'literal',form:'B',translation:'b'},1]]}};
    const seen=new Set();for(let i=0;i<256;i++)seen.add(language.generateName(culture,'given',ctx(String(i))).form);
    assert.deepEqual([...seen].sort(),['A','B']);
});
check('fractional template weights are sampled without rounding away an alternative',()=>{
    const culture={...tiny,templates:{given:[[{kind:'literal',form:'A',translation:'a'},.25],[{kind:'literal',form:'B',translation:'b'},.75]]}};
    const seen=new Set();for(let i=0;i<256;i++)seen.add(language.generateName(culture,'given',ctx(String(i))).form);
    assert.equal(seen.size,2);
});
check('impossible forbidden pattern fails instead of emitting Ka',()=>{
    assert.throws(()=>language.generateWord({...tiny.glyphs,constraints:[{pattern:['C','V'],rule:'forbid'}]},ctx('bad')),{code:'LEXICON_CONSTRAINT_EXHAUSTED'});
});
check('single-slot forbidden constraint is enforced',()=>{
    assert.throws(()=>language.generateWord({...tiny.glyphs,constraints:[{pattern:['C'],rule:'forbid'}]},ctx('single')),{code:'LEXICON_CONSTRAINT_EXHAUSTED'});
});
check('constraints also apply across syllable boundaries',()=>{
    const glyphs={...tiny.glyphs,syllables:[['C',1]],wordShapes:[['2',1]],constraints:[{pattern:['C','C'],rule:'forbid'}]};
    assert.throws(()=>language.generateWord(glyphs,ctx('cross')),{code:'LEXICON_CONSTRAINT_EXHAUSTED'});
});
check('maxOccurrences checks all repeated tokens',()=>{
    const glyphs={classes:{A:['a'],B:['b']},syllables:[['A B B',1]],wordShapes:[['1',1]],constraints:[{pattern:['*','*','*'],rule:{maxOccurrences:1}}]};
    assert.throws(()=>language.generateWord(glyphs,ctx('all-repeats')),{code:'LEXICON_CONSTRAINT_EXHAUSTED'});
});
check('legal alternatives can be redrawn to satisfy constraints',()=>{
    const glyphs={...tiny.glyphs,syllables:[['C V',1],['V',1]],constraints:[{pattern:['C','V'],rule:'forbid'}]};
    for(let i=0;i<128;i++)assert.equal(language.generateWord(glyphs,ctx(String(i))),'A');
});
check('invalid and unbounded glyph systems fail before expansion',()=>{
    for(const change of [{wordShapes:[['10000000',1]]},{syllables:[['missing',1]]},{wordShapes:[['1',NaN]]},{constraints:[{pattern:[],rule:'forbid'}]}])
        assert.throws(()=>language.generateWord({...tiny.glyphs,...change},ctx('invalid')));
});
check('patched NPCs keep their race given and surname in the same culture',()=>{
    const mapping={elf:'elvish',dwarf:'dwarvish',halfling:'halfling',orc:'orcish',dragonborn:'draconic',plantoid:'plantoid',mycanoid:'mycanoids',celestial:'celestial',fey:'fey',tiefling:'tiefling',human:'dwarvish'};
    for(let i=0;i<512;i++){
        const n=fantasy.fantasy.withSeed('qa-'+i).npc.name;
        assert.equal(n.given.language,n.surname.language);
        assert.equal(n.given.language,presets[mapping[n.race]].id);
    }
});
check('same world seed and entity repeat byte for byte',()=>assert.deepEqual(generate(request()),generate(request())));
check('dotted world seeds are distinct',()=>assert.notDeepEqual(generate(request({seed:'world.1'})),generate(request({seed:'world.2'}))));
check('changing entity evaluation order leaves each entity unchanged',()=>{
    const a=generate(request()).items,b=generate(request({entity_ids:['hero:2','hero:1']})).items;
    assert.deepEqual(a[0],b[1]);assert.deepEqual(a[1],b[0]);
});
check('shared vocabulary stays fixed across entity identities and batches',()=>{
    const meanings=['river','stone'];
    const a=generate(request({kind:'word',meanings})),b=generate(request({kind:'word',meanings,entity_ids:['other:1','other:2']}));
    assert.deepEqual(a.items.map(x=>x.text),b.items.map(x=>x.text));
});
check('all five exposed cultures generate coherent full names',()=>{
    for(const culture of ['dwarvish','elvish','orcish','halfling','draconic']){
        const result=generate(request({culture,kind:'full'}));
        for(const item of result.items){assert.equal(item.given.language,item.surname.language);assert.equal(item.language,'fantasy.'+culture);assert.ok(item.parts.every(x=>x.meaning));}
    }
});
check('shared explicit lexicon is used by every name part',()=>{
    const lexicon=language.buildLexicon(presets.elvish,ctx('world'));
    for(let i=0;i<32;i++)for(const part of language.generateName(presets.elvish,'given',ctx('hero'+i),{lexicon}).parts){
        const form=lexicon.formOf(part.meaningId);assert.equal(part.form.toLowerCase(),form.toLowerCase());
    }
    assert.throws(()=>language.generateName(presets.dwarvish,'given',ctx('hero'),{lexicon}),/mismatch/);
});
check('explicit Chinese glosses do not alter generated word forms',()=>{
    const input=request({kind:'word',meanings:['river','stone']});
    const en=generate(input),zh=generate({...input,glosses:{river:'河',stone:'石'}});
    assert.deepEqual(en.items.map(x=>x.text),zh.items.map(x=>x.text));assert.deepEqual(zh.items.map(x=>x.meaning),['河','石']);
    assert.equal(zh.glosses_source,'explicit_override');
});
check('unknown meanings glosses and name kinds never silently fallback',()=>{
    assert.throws(()=>generate(request({kind:'word',meanings:['unknown_missing','stone']})),/Unknown meaning/);
    assert.throws(()=>generate(request({glosses:{unknown_missing:'不存在'}})),/Unknown gloss/);
    assert.throws(()=>generate(request({culture:'draconic',kind:'river'})),/unavailable/);
});
check('release scope is explicit and not confused with main-branch dialect APIs',()=>{
    assert.equal(language.deriveDialectFromCulture,undefined);assert.equal(generate(request()).adapter,'rikkahub-lexicon-1');
});
const report={checks,passed:true,adapter:'rikkahub-lexicon-1',upstream:{core:'0.2.0',language:'0.3.0',fantasy:'0.4.0'},npcSeeds:512,offline:true};
fs.mkdirSync(path.join(root,'build/lexicon-20261203'),{recursive:true});
fs.writeFileSync(path.join(root,'build/lexicon-20261203/node-results.json'),JSON.stringify(report,null,2)+'\n');
console.log(JSON.stringify(report));
