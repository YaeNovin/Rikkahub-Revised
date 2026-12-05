// Offline symbol typography. Only text nodes change; authored text/copy stays identical.
(()=>{'use strict';
 // Flat sorted trie avoids thousands of Map allocations in every academic WebView.
 const trie=window.rikkaEmojiTrie||new Int32Array([0,0]);
 const child=(node,cp)=>{let low=0,high=trie[node+1]-1;while(low<=high){const mid=(low+high)>>>1,key=trie[node+2+mid*2];if(key===cp)return trie[node+3+mid*2];if(key<cp)low=mid+1;else high=mid-1;}return -1;};
 const role=cp=>cp>=0x1d400&&cp<=0x1d7ff||cp>=0x2100&&cp<=0x23ff||cp>=0x27c0&&cp<=0x27ff||cp>=0x2900&&cp<=0x2aff?'symbol-math':
  cp>=0x2400&&cp<=0x259f||cp>=0x2700&&cp<=0x27bf||cp>=0x2800&&cp<=0x28ff||cp>=0x2b00&&cp<=0x2bff||cp>=0x1f100&&cp<=0x1f1ad||cp>=0x1f780&&cp<=0x1f8ff||cp>=0x1fb00&&cp<=0x1fbff?'symbol-extra':null;
 const mark=cp=>/\p{M}/u.test(String.fromCodePoint(cp))||cp>=0xfe00&&cp<=0xfe0f||cp>=0xe0100&&cp<=0xe01ef||cp>=0x1f3fb&&cp<=0x1f3ff||cp>=0xe0020&&cp<=0xe007f;
 window.rikkaTypesetSymbols=(root,bundled=true)=>{
  const complete=window.rikkaFontBoundaries?.(root);
  const walker=document.createTreeWalker(root,NodeFilter.SHOW_TEXT,{acceptNode:n=>n.parentElement?.closest('script,style,pre,code,kbd,samp,rt,.katex,.math,.prose-math,.mermaid,.ipa,svg,.symbol-emoji,.symbol-math,.symbol-extra')?NodeFilter.FILTER_REJECT:NodeFilter.FILTER_ACCEPT});
  const nodes=[];while(walker.nextNode())nodes.push(walker.currentNode);
  for(const node of nodes){const text=node.data,fragment=document.createDocumentFragment();let index=0,start=0,changed=false;
   while(index<text.length){let end=index,kind=null;
    if(bundled){let branch=0,cursor=index;while(cursor<text.length){const cp=text.codePointAt(cursor);branch=child(branch,cp);if(branch<0)break;cursor+=cp>0xffff?2:1;if(trie[branch])end=cursor;}
     if(end>index&&text.codePointAt(end)!==0xfe0e)kind='symbol-emoji';else end=index;
    }
    if(!kind){const cp=text.codePointAt(index);end=index+(cp>0xffff?2:1);kind=child(0,cp)<0?role(cp):null;
     if(kind){let simple=true,last=cp;while(end<text.length){const next=text.codePointAt(end);if(!mark(next)&&next!==0x200d&&last!==0x200d)break;
       if(next===0x200d||last===0x200d||next>=0xfe00&&next<=0xfe0f||next>=0xe0100&&next<=0xe01ef)simple=false;
       end+=next>0xffff?2:1;last=next;}if(!simple)kind=null;}
    }
    if(kind&&complete&&!complete(node,index,end))kind=null;
    if(kind){if(start<index)fragment.append(document.createTextNode(text.slice(start,index)));const span=document.createElement('span');span.className=kind;span.textContent=text.slice(index,end);fragment.append(span);start=end;changed=true;}
    index=end;
   }
   if(changed){if(start<text.length)fragment.append(document.createTextNode(text.slice(start)));node.replaceWith(fragment);}
  }
 };
})();
