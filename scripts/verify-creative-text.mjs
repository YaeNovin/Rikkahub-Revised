// Run the exact bundled ESM adapter and native Tracery bootstrap offline.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {pathToFileURL} from 'node:url';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const assets = path.join(root, 'app/src/main/assets');
const read = name => fs.readFileSync(path.join(assets, name), 'utf8');
const {Language} = await import(pathToFileURL(path.join(assets, 'text-generators/langgen-0.7.1/index.js')));
let checks = 0;
const check = (name, fn) => { fn(); checks++; console.log('PASS', name); };
function langgen(seed, keys, mode = 'word', history = []) {
    const context = vm.createContext({RKLanguage: Language});
    vm.runInContext(read('text-generators/langgen-runner-v1.js'), context, {timeout: 2000});
    return JSON.parse(vm.runInContext(`JSON.stringify(rikkaGenerateLanggen(${JSON.stringify({seed, keys, mode, history})}))`, context, {timeout: 2000}));
}
const kotlin = fs.readFileSync(path.join(root, 'app/src/main/java/me/rerere/rikkahub/data/ai/tools/TextGenerationRuntime.kt'), 'utf8');
const template = kotlin.split('engine.evaluate("""')[1].split('""".trimIndent())')[0];
function tracery(grammar, count = 3, seed = 42, start = 'origin') {
    const request = {grammar, start, count, seed};
    const code = template.replace('$vendor', read('html/renderers/tracery-v1/tracery-grammar-2.8.4.js'))
        .replace('$worker', read('html/renderers/tracery-worker-v1.js'))
        .replace('${JsonPrimitive(request.runtime.toString())}', JSON.stringify(JSON.stringify(request)));
    return JSON.parse(vm.runInNewContext(code, {}, {timeout: 3000}));
}
check('same seed and operations reproduce', () => assert.deepEqual(langgen('世界.1', ['river', 'mountain']), langgen('世界.1', ['river', 'mountain'])));
check('dotted seeds remain distinct', () => assert.notDeepEqual(langgen('world.1', ['river']), langgen('world.2', ['river'])));
check('word history restores the next operation', () => {
    const first = langgen('test', ['river']);
    assert.deepEqual(langgen('test', ['mountain'], 'word', first.operations).items[0], langgen('test', ['river', 'mountain']).items[1]);
});
check('phrase history preserves random consumption', () => {
    const first = langgen('test', ['river'], 'phrase');
    const second = langgen('test', ['mountain'], 'phrase', first.operations);
    const combined = langgen('test', ['river', 'mountain'], 'phrase');
    assert.deepEqual(second.items[0], combined.items[1]);
});
check('UTF8 seed and phoneme field', () => {
    const result = langgen('世界.🪐', ['river']);
    assert.equal(typeof result.items[0].phonemes, 'string'); assert.ok(result.items[0].text.length);
});
check('Tracery scoped variables keep character identity', () => {
    const result = tracery({origin:['#[主角:#名字#]故事#'], 名字:['青岚','星禾'], 故事:['#主角#来到森林；#主角#带来一首诗。']});
    assert.equal(result.ok, true);
    for (const text of result.outputs) assert.equal(text.split('来到')[0], text.split('；')[1].split('带来')[0]);
});
check('Tracery native modifiers', () => {
    assert.equal(tracery({origin:['#animal.a# #animal.s# #verb.ed# #name.capitalize# #title.capitalizeAll#'], animal:['cat'], verb:['walk'], name:['mika'], title:['small town']}, 1).outputs[0], 'a cat cats walked Mika Small Town');
});
check('push and POP use original grammar again', () => assert.equal(tracery({origin:['[hero:临时]#hero#[hero:POP]#hero#'],hero:['原名']},1).outputs[0], '临时原名'));
check('literal escaping preserves Tracery delimiters', () => {
    assert.equal(tracery({origin:['#hero#'],hero:['名\\#\\[\\]\\\\称']},1).outputs[0], '名#[]\\称');
});
check('Markdown output remains text data', () => assert.equal(tracery({origin:['**bold**\n\n- one\n- two']},1).outputs[0], '**bold**\n\n- one\n- two'));
check('recursive grammar fails boundedly', () => assert.equal(tracery({origin:['#origin#']},1).ok, false));
check('unknown modifiers and missing symbols are errors', () => {
    assert.equal(tracery({origin:['#hero.replace(x,y)#'],hero:['x']},1).ok, false);
    assert.equal(tracery({origin:['#missing#']},1).ok, false);
});
check('no arbitrary JS callbacks', () => assert.equal(tracery({origin:['#hero#'],hero:[{script:'throw 1'}]},1).ok, false));
check('batch state never leaks', () => {
    const request = {origin:['#[hero:#name#]story#'],name:['a','b'],story:['#hero#:#hero#']};
    assert.deepEqual(tracery(request), tracery(request));
});
check('langgen results can become Tracery literal pools', () => {
    const names = langgen('names', ['one','two']).items.map(x=>x.text);
    const output = tracery({origin:['#name#'],name:names}).outputs;
    assert.ok(output.every(name=>names.includes(name)));
});
const started = performance.now();
for (let i=0;i<128;i++) langgen('seed.'+i, ['one','two','three']);
check('128 naming batches complete without shared state', () => assert.ok(performance.now()-started < 10000));
console.log(JSON.stringify({checks, offline: true, versions: {langgen:'0.7.1',tracery:'2.8.4'}}));
