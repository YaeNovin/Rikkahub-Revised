/* App-owned adapter: immutable vendor engine, no author callbacks or networking. */
'use strict';
self.module={exports:{}};
importScripts('tracery-v1/tracery-grammar-2.8.4.js');
const T=self.module.exports;delete self.module;
const own=(object,key)=>Object.prototype.hasOwnProperty.call(object,key);
const reserved=new Set(['__proto__','prototype','constructor','hasOwnProperty','toString','valueOf','isPrototypeOf','propertyIsEnumerable','toLocaleString','__defineGetter__','__defineSetter__','__lookupGetter__','__lookupSetter__']);
const validKey=key=>typeof key==='string'&&/^[\p{L}_][\p{L}\p{N}_-]{0,47}$/u.test(key)&&!reserved.has(key);
const modifiers=new Set(['capitalize','capitalizeAll','a','s','ed']);
let calls=0,nodes=0;
function checkAction(raw,depth){
 const colon=raw.indexOf(':');
 if(colon<1||raw.indexOf(':',colon+1)!==-1||!validKey(raw.slice(0,colon)))throw new Error('动作只支持 [符号:规则] 或 [符号:POP]');
 const value=raw.slice(colon+1);if(value!=='POP')checkRule(value,depth+1);
}
function checkTag(raw,depth){
 const tag=T.parseTag(raw);
 if(!validKey(tag.symbol))throw new Error('标签符号无效或使用了保留名称');
 if(tag.modifiers.some(name=>!modifiers.has(name)))throw new Error('修饰器只支持 capitalize、capitalizeAll、a、s、ed（无参数）');
 for(const action of tag.preactions)checkAction(action.raw,depth+1);
 if(tag.postactions.length)throw new Error('不支持该后置动作');
}
function checkRule(raw,depth=0){
 if(depth>12)throw new Error('规则动作嵌套超过 12 层');
 const sections=T.parse(raw);if(sections.errors.length)throw new Error('规则语法错误：'+sections.errors[0]);
 for(const section of sections){if(section.type===1)checkTag(section.raw,depth+1);else if(section.type===2)checkAction(section.raw,depth+1);}
}
const expand=T.TraceryNode.prototype.expand;
// Upstream uses a literal DOUBLEBACKSLASH sentinel, which corrupts that ordinary word.
// A single pass preserves escaped pairs without a collision with user text.
T.TraceryNode.prototype.clearEscapeChars=function(){this.finishedText=this.finishedText.replace(/\\([\s\S])/g,'$1');};
T.TraceryNode.prototype.expand=function(...args){
 if(++nodes>4096||++calls>32)throw new Error('展开次数或递归深度超过限制，请减少重复或增加终止规则');
 try{
  if(this.type===1)checkTag(this.raw,0);else if(this.type===2)checkAction(this.raw,0);
  const result=expand.apply(this,args);
  if(this.errors.length)throw new Error('规则无法展开：'+this.errors[0]);
  if(typeof this.finishedText!=='string'||this.finishedText.length>8192||
    this.parent&&typeof this.parent.finishedText==='string'&&this.parent.finishedText.length+this.finishedText.length>8192)
   throw new Error('单段结果超过 8192 字符，请拆分规则');
  return result;
 }finally{calls--;}
};
const select=T.Grammar.prototype.selectRule,push=T.Grammar.prototype.pushRules,pop=T.Grammar.prototype.popRules;
T.Grammar.prototype.selectRule=function(key,...args){
 if(!validKey(key)||!own(this.symbols,key)||!this.symbols[key].stack.length)throw new Error('未定义或已弹出的符号：'+String(key));
 return select.call(this,key,...args);
};
T.Grammar.prototype.pushRules=function(key,...args){
 if(!validKey(key)||(!own(this.symbols,key)&&Object.keys(this.symbols).length>=192)||(this.symbols[key]?.stack.length||0)>=64)throw new Error('变量名称无效或变量栈超过限制');
 return push.call(this,key,...args);
};
T.Grammar.prototype.popRules=function(key){
 if(!validKey(key)||!own(this.symbols,key)||!this.symbols[key].stack.length)throw new Error('不能弹出未定义或空的变量');
 return pop.call(this,key);
};
onmessage=function(event){
 try{
  const data=event.data;
  if(!data||!data.grammar||typeof data.grammar!=='object'||Array.isArray(data.grammar)||!validKey(data.start)||
    !Number.isInteger(data.seed)||data.seed< -2147483648||data.seed>2147483647||!Number.isInteger(data.count)||data.count<1||data.count>8||JSON.stringify(data.grammar).length>32768)
   throw new Error('Tracery 请求格式或长度无效');
  const keys=Object.keys(data.grammar);if(!keys.length||keys.length>128||!own(data.grammar,data.start))throw new Error('起始符号不存在或符号数量超限');
  let ruleCount=0;for(const key of keys){const rules=data.grammar[key];
   if(!validKey(key)||!Array.isArray(rules)||!rules.length||rules.length>64)throw new Error('规则格式无效');
   for(const rule of rules){if(++ruleCount>512||typeof rule!=='string'||rule.length>4096)throw new Error('规则数量或长度超限');checkRule(rule);}
  }
  let state=data.seed>>>0;T.setRng(()=>{state=(Math.imul(state,1664525)+1013904223)>>>0;return state/4294967296;});
  nodes=0;calls=0;const outputs=[];let total=0;
  for(let i=0;i<data.count;i++){
   // Fresh grammar per result: actions cannot leak variables or stack state to another story.
   const grammar=T.createGrammar(data.grammar);grammar.modifiers=Object.create(null);
   for(const name of modifiers)grammar.modifiers[name]=T.baseEngModifiers[name];
   const text=grammar.flatten('#'+data.start+'#');total+=text.length;
   if(total>32768)throw new Error('本组结果超过 32768 字符，请减少段数');outputs.push(text);
  }
  postMessage({ok:true,outputs,seed:data.seed,nodes});
 }catch(error){postMessage({ok:false,error:String(error.message||error).slice(0,240)});}
 finally{self.close();}
};
