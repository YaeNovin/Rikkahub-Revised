/* Measure only selected local prose, never formula/code/ruby object interiors. */
(()=>{'use strict';
 const segmenter=typeof Intl.Segmenter==='function'?new Intl.Segmenter('und',{granularity:'grapheme'}):null;
 const variationSets=new Map();
 const covered=(data,cp)=>{let low=0,high=data.ranges.length/2-1;while(low<=high){const mid=(low+high)>>>1;
  if(cp<data.ranges[mid*2])high=mid-1;else if(cp>data.ranges[mid*2+1])low=mid+1;else return true;}return false;};
 window.rikkaFontLanguageMatches=(id,language)=>{
  const scope=window.rikkaLocalFontLanguages?.[id],tag=(language||'').toLowerCase();
  if(scope==='unrestricted')return true;
  if(scope==='ja')return /^ja(?:-jpan)?(?:-[a-z]{2}|-[0-9]{3})?$/.test(tag);
  const match=/^zh(?:-(hans|hant))?(?:-([a-z]{2}|[0-9]{3}))?$/.exec(tag);if(scope!=='zh'||!match)return false;
  const expected=window.rikkaLocalFontLocales[id]==='zh-Hans'?'hans':'hant',region=match[2]||'';
  const regional=['cn','sg'].includes(region)?'hans':['tw','hk','mo'].includes(region)?'hant':'';
  return (!match[1]||match[1]===expected)&&(!regional||regional===expected);
 };
 window.rikkaFontGlyphsCovered=(id,text)=>{
  if(window.rikkaLocalFontLanguages?.[id]==='unrestricted')return true;
  const data=window.rikkaLocalFontCoverage?.[id];if(!data)return false;
  let variations=variationSets.get(id);if(!variations){variations=new Set(data.variations);variationSets.set(id,variations);}
  for(let at=0;at<text.length;){const cp=text.codePointAt(at);at+=cp>0xffff?2:1;const next=text.codePointAt(at);
   if(next>=0xe0100&&next<=0xe01ef||next>=0xfe00&&next<=0xfe0f){if(!variations.has(cp*2097152+next))return false;at+=next>0xffff?2:1;continue;}
   if(id==='klee-one'&&(next===0x3099||next===0x309a)&&(cp>=0x3041&&cp<=0x3096||cp>=0x30a1&&cp<=0x30fa||cp===0x309d||cp===0x30fd)){
    const nfc=String.fromCodePoint(cp,next).normalize('NFC');if([...nfc].length!==1||!covered(data,nfc.codePointAt(0)))return false;at++;continue;
   }
   if(![9,10,13].includes(cp)&&!covered(data,cp))return false;
  }return true;
 };
 window.rikkaFontContentAllowed=(id,text,language)=>{
  const scope=window.rikkaLocalFontLanguages?.[id];if(!scope||!text.trim()||/[\\$`<>{}^_]|https?:\/\/|\[[^\]]*\]\(/iu.test(text)||/\/[^/\r\n]*[\u0250-\u02ff\u0300-\u036f][^/\r\n]*\//u.test(text))return false;
  if(!window.rikkaFontLanguageMatches(id,language))return false;
  let letter=false,base=false;
  for(const char of text){const cp=char.codePointAt(0);
   if(cp===0x200d||cp===0x20e3||cp>=0xfe00&&cp<=0xfe0f||cp>=0x1f3fb&&cp<=0x1f3ff||cp>=0x1d400&&cp<=0x1d7ff||cp>=0x2100&&cp<=0x214f||cp>=0xe0020&&cp<=0xe007f||/[\p{S}\p{Cs}\p{Co}\p{Cn}\p{Cf}]/u.test(char))return false;
   if(cp>=0xe0100&&cp<=0xe01ef){if(!base)return false;continue;}
   if(/\p{M}/u.test(char)){if(!base)return false;continue;}
   if(/\p{L}/u.test(char)){
    const han=/\p{Script=Han}/u.test(char),kana=/[\p{Script=Hiragana}\p{Script=Katakana}]/u.test(char)||cp>=0x3031&&cp<=0x3035||cp>=0xff66&&cp<=0xff9f||cp>=0x309b&&cp<=0x309e||cp>=0x30fb&&cp<=0x30fe;
    if(scope==='zh'&&!han||scope==='ja'&&!han&&!kana)return false;letter=true;base=true;
   }else if(/[\s\p{Z}\p{Nd}\p{P}]/u.test(char))base=false;else return false;
  }return letter&&window.rikkaFontGlyphsCovered(id,text);
 };
 window.rikkaApplyLocalFontPolicy=root=>{
  const plain=node=>node.nodeType===Node.TEXT_NODE||node instanceof Element&&node.tagName==='SPAN'&&['quote-accent','rikka-quote-glyph'].includes(node.className)&&[...node.childNodes].every(plain);
  const invalid=[...root.querySelectorAll('[data-font]')].filter(n=>n.parentElement?.closest('[data-font]')||![...n.childNodes].every(plain)||!window.rikkaFontContentAllowed(n.dataset.font,n.textContent,n.closest('[lang]')?.getAttribute('lang')));
  const clear=n=>{for(const name of [...n.classList])if(name.startsWith('rikka-local-font-'))n.classList.remove(name);};
  for(const n of invalid){clear(n);n.removeAttribute('data-font');}
  for(const n of root.querySelectorAll('[data-font]')){clear(n);n.classList.add('rikka-local-font-'+n.dataset.font);
   const locale=window.rikkaLocalFontLocales[n.dataset.font];if(locale)n.setAttribute('lang',locale);}
 };
 // A corrupt/unloadable face must not silently render under its local font ID.
 // Wait only for faces requested by this fragment, then remove the whole failed
 // directive. FontFaceSet.check alone is insufficient for a nonexistent family.
 window.rikkaReadyLocalFonts=async root=>{
  if(!document.fonts)return;
  const spans=[...root.querySelectorAll('[data-font]')].filter(n=>window.rikkaLocalFontLanguages[n.dataset.font]!=='unrestricted');
  const families=[...new Set(spans.map(n=>window.rikkaLocalFontFamilies[n.dataset.font]))];
  if(!families.length)return;
  let timer;try{await Promise.race([Promise.allSettled(families.map(f=>document.fonts.load('400 16px '+f))),new Promise(resolve=>timer=setTimeout(resolve,8000))]);}finally{clearTimeout(timer);}
  for(const n of spans){const family=window.rikkaLocalFontFamilies[n.dataset.font];
   if(![...document.fonts].some(f=>f.family.replace(/^["']|["']$/g,'')===family&&f.status==='loaded')){
    for(const name of [...n.classList])if(name.startsWith('rikka-local-font-'))n.classList.remove(name);n.removeAttribute('data-font');
   }
  }
 };
 window.rikkaFontBoundaries=root=>{
  window.rikkaApplyLocalFontPolicy(root);
  let text='';const positions=new WeakMap(),fonts=[];
  const walk=node=>{
   if(node.nodeType===Node.TEXT_NODE){positions.set(node,text.length);text+=node.data;return;}
   if(!(node instanceof Element))return;
   if(node!==root&&node.matches('pre,code,kbd,samp,ruby,rt,svg,.ipa,.prose-math')){text+='\ufffc';return;}
   const block=node!==root&&/^(P|DIV|ARTICLE|SECTION|LI|UL|OL|TABLE|THEAD|TBODY|TR|TD|TH|BLOCKQUOTE|H[1-6])$/.test(node.tagName);
   if(block||node.tagName==='BR')text+='\n';const start=text.length;
   for(const child of node.childNodes)walk(child);
   if(node.hasAttribute('data-font'))fonts.push({node,start,end:text.length});if(block)text+='\n';
  };walk(root);
  const boundaries=new Set([0,text.length]);
  if(segmenter){for(const part of segmenter.segment(text)){boundaries.add(part.index);boundaries.add(part.index+part.segment.length);}}
  else{let index=0,previous=-1;for(const char of text){const cp=char.codePointAt(0);
    if(!/\p{M}/u.test(char)&&cp!==0x200d&&previous!==0x200d&&!(cp>=0xfe00&&cp<=0xfe0f)&&!(cp>=0xe0100&&cp<=0xe01ef)&&!(cp>=0x1f3fb&&cp<=0x1f3ff))boundaries.add(index);
    index+=char.length;previous=cp;}}
  // Keep explicitly joined bind runes/older Indic clusters together even when
  // the system segmenter's Unicode rules would split after the joiner.
  for(const point of [...boundaries])if(point>0&&point<text.length&&(text.codePointAt(point)===0x200d||text.codePointAt(point-1)===0x200d||/[\u094d\u09cd\u0acd\u0bcd\u0ccd\u0d4d]/u.test(text[point-1])))boundaries.delete(point);
  for(const f of fonts)if(!boundaries.has(f.start)||!boundaries.has(f.end)){f.node.classList.remove('rikka-local-font-'+f.node.dataset.font);f.node.removeAttribute('data-font');}
  return (node,start,end)=>{const at=positions.get(node);return at!==undefined&&boundaries.has(at+start)&&boundaries.has(at+end);};
 };
 const canvas=document.createElement('canvas'),paint=canvas.getContext('2d');
 window.rikkaMeasureLocalFonts=root=>{
  if(!paint)return;
  for(const span of root.querySelectorAll('[data-font]')){
   let before=0,after=0,height=0;
   const walker=document.createTreeWalker(span,NodeFilter.SHOW_TEXT,{acceptNode:n=>n.parentElement.closest('pre,code,kbd,samp,rt,ruby,.ipa,.prose-math,svg')?NodeFilter.FILTER_REJECT:NodeFilter.FILTER_ACCEPT});
   let node;while(node=walker.nextNode()){
    const style=getComputedStyle(node.parentElement);paint.font=`${style.fontStyle} ${style.fontWeight} ${style.fontSize} ${style.fontFamily}`;
    for(const word of node.data.match(/\S+/gu)||[]){const metrics=paint.measureText(word);
     before=Math.max(before,metrics.actualBoundingBoxLeft||0);
     after=Math.max(after,(metrics.actualBoundingBoxRight||0)-metrics.width);
     height=Math.max(height,(metrics.actualBoundingBoxAscent||0)+(metrics.actualBoundingBoxDescent||0),
      (metrics.fontBoundingBoxAscent||0)+(metrics.fontBoundingBoxDescent||0));
    }
   }
   // Inline line-height participates in each line box and preserves wrapping.
   // Decoration cloning reserves actual side bearings on wrapped lines too.
   if(height)span.style.lineHeight=Math.ceil(Math.max(height,parseFloat(getComputedStyle(span).lineHeight)||0))+'px';
   span.style.paddingInlineStart=Math.ceil(before)+'px';span.style.paddingInlineEnd=Math.ceil(after)+'px';
   span.style.boxDecorationBreak='clone';span.style.webkitBoxDecorationBreak='clone';
  }
 };
})();
