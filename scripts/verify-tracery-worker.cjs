// Execute the real app Worker and immutable vendor in isolated VM contexts; no network or DOM.
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'app/src/main/assets/html/renderers');
const adapter=fs.readFileSync(path.join(dir,'tracery-worker-v1.js'),'utf8'),vendor=fs.readFileSync(path.join(dir,'tracery-v1/tracery-grammar-2.8.4.js'),'utf8');
function run(grammar,extra={}){
 let result,closed=false;const context=vm.createContext({console:{log(){},warn(){}},postMessage:data=>result=JSON.parse(JSON.stringify(data)),close:()=>closed=true});
 context.self=context;context.importScripts=url=>{assert.equal(url,'tracery-v1/tracery-grammar-2.8.4.js');vm.runInContext(vendor,context,{timeout:1000});};
 vm.runInContext(adapter,context,{timeout:1000});context.payload=JSON.stringify({grammar:Object.fromEntries(Object.entries(grammar).map(([k,v])=>[k,Array.isArray(v)?v:[v]])),start:'origin',seed:42,count:3,...extra});
 vm.runInContext('onmessage({data:JSON.parse(payload)})',context,{timeout:1000});assert(closed);assert(result);return result;
}
const results=[];function test(name,body){body();results.push(name);}
test('classic modifiers',()=>assert.deepEqual(run({origin:'#animal.a.capitalize# / #animal.s# / #verb.ed#',animal:'fox',verb:'dance'}).outputs,['A fox / foxes / danced','A fox / foxes / danced','A fox / foxes / danced']));
test('Unicode and scoped actions',()=>{const result=run({origin:'#[主角:#名字#]故事#',名字:['小满','星禾'],故事:'#主角#，#主角#'});assert(result.ok);for(const text of result.outputs){const parts=text.split('，');assert.equal(parts[0],parts[1]);}});
test('seed deterministic',()=>{const grammar={origin:'#a##a##a#',a:['a','b','c']};assert.deepEqual(run(grammar),run(grammar));});
test('escaped grammar punctuation',()=>assert.equal(run({origin:'\\#字\\# \\[文字\\]'}, {count:1}).outputs[0],'#字# [文字]'));
test('ordinary escape sentinel and literal slash',()=>assert.equal(run({origin:'DOUBLEBACKSLASH \\\\ 路径'}, {count:1}).outputs[0],'DOUBLEBACKSLASH \\ 路径'));
test('HTML stays a string',()=>assert.equal(run({origin:'<img src=https://external.invalid/> <script>fetch(1)</script>'},{count:1}).outputs[0],'<img src=https://external.invalid/> <script>fetch(1)</script>'));
test('plain recursion stops',()=>assert.match(run({origin:'#origin#'}).error,/递归|限制/));
test('productive recursion can terminate',()=>assert(run({origin:['结束','#origin#']}).outputs.every(text=>text==='结束')));
test('action recursion stops',()=>assert.match(run({origin:'[x:#origin#]#x#'}).error,/递归|限制/));
test('direct variable push and pop',()=>assert.deepEqual(run({origin:'[hero:Alice]#hero#[hero:POP]'},{count:1}).outputs,['Alice']));
test('node budget independent from output size',()=>assert.match(run({origin:'#leaf#'.repeat(500),leaf:'#empty#'.repeat(10),empty:''}).error,/展开次数/));
test('expansion bombs stop before parent concatenation',()=>assert.match(run({origin:'#x#'.repeat(10),x:'字'.repeat(2000)}).error,/8192/));
test('batch output budget',()=>assert.match(run({origin:'#x##y#',x:'x'.repeat(2048),y:'y'.repeat(2049)},{count:8}).error,/32768/));
test('exact batch output budget remains valid',()=>assert.equal(run({origin:'x'.repeat(4096)},{count:8}).outputs.join('').length,32768));
test('missing symbol is an error',()=>assert.match(run({origin:'#missing#'}).error,/未定义/));
test('unsupported modifier is rejected even when unused',()=>assert.match(run({origin:'ok',unused:'#origin.replace(a,b)#'}).error,/修饰器/));
test('reserved rule name',()=>assert.equal(run({origin:'ok',constructor:'bad'}).ok,false));
test('reserved reference',()=>assert.equal(run({origin:'#constructor#'}).ok,false));
test('reserved action target',()=>assert.equal(run({origin:'[__proto__:bad]#origin#'}).ok,false));
test('pop is checked',()=>assert.equal(run({origin:'[hero:POP]'}).ok,false));
test('fresh grammar prevents state leakage',()=>assert.equal(run({origin:['[hero:Alice]#hero#','#hero#']},{count:2}).ok,false));
test('blank alternatives remain valid',()=>assert.deepEqual(run({origin:''},{count:1}).outputs,['']));
test('signed seed bounds',()=>assert(run({origin:'x'},{seed:-2147483648}).ok));
test('rule and request bounds',()=>{assert.equal(run({origin:'x'},{count:9}).ok,false);assert.equal(run({origin:'x'},{seed:2147483648}).ok,false);});
const report=path.join(root,'app/build/reports/tracery-renderers');fs.mkdirSync(report,{recursive:true});fs.writeFileSync(path.join(report,'worker-results.json'),JSON.stringify({passed:results.length,results},null,2));
console.log(JSON.stringify({workerCases:results.length,passed:true}));
