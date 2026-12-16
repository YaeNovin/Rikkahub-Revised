/* Offline DOM companion to native glyph-area quote coloring. No network,
 * innerHTML, or timers. Selection and copy retain original text. */
(() => {
  'use strict';
  let glyphs = [], dirty = true, boxes = [], field = null, transform = null, generation = 0;
  function emoji(segment) {
    if (/[\uFE0F\u200D\u20E3]/u.test(segment)) return true;
    if (segment.includes('\uFE0E')) return false;
    const cp=segment.codePointAt(0),trie=window.rikkaEmojiTrie;
    if (trie && cp>0x39) {
      let low=0,high=trie[1]-1;
      while(low<=high){const mid=(low+high)>>>1,key=trie[2+mid*2];if(key===cp)return true;if(key<cp)low=mid+1;else high=mid-1;}
    }
    return /[\p{Extended_Pictographic}\p{Regional_Indicator}]/u.test(segment);
  }
  function init() {
    if (window.__rikkaQuoteGlyphsReady || !Intl.Segmenter) return;
    const segmenter = new Intl.Segmenter(undefined, { granularity: 'grapheme' });
    for (const quote of document.querySelectorAll('.quote-accent')) {
      const walker = document.createTreeWalker(quote, NodeFilter.SHOW_TEXT);
      const nodes = []; while (walker.nextNode()) nodes.push(walker.currentNode);
      for (const node of nodes) {
        if (node.parentElement.closest('code,pre,rt,script,style,math,.katex,.symbol-emoji,.rikka-quote-glyph')) continue;
        const fragment = document.createDocumentFragment();
        for (const { segment } of segmenter.segment(node.data)) {
          if (!segment.trim() || emoji(segment) || glyphs.length >= 16383) {
            fragment.append(document.createTextNode(segment)); continue;
          }
          const span = document.createElement('span'); span.className = 'rikka-quote-glyph'; span.textContent = segment;
          span.dataset.quoteGlyph = String(glyphs.length); glyphs.push(span); fragment.append(span);
        }
        node.replaceWith(fragment);
      }
    }
    const mark = () => { dirty = true; if (transform) requestAnimationFrame(() => gradient(transform)); };
    new ResizeObserver(mark).observe(document.getElementById('academic') || document.body);
    document.fonts?.ready.then(mark);
    window.addEventListener('scroll', mark, { passive: true, capture: true });
    window.addEventListener('resize', mark, { passive: true });
    window.__rikkaQuoteGlyphsReady = true;
  }
  function measure() {
    init();
    if (dirty) {
      boxes = glyphs.map(span => { const r = span.getBoundingClientRect(); return [r.left, r.top, r.right, r.bottom]; });
      dirty = false;
    }
    return boxes;
  }
  function paint(colors) {
    for (let i = 0; i < Math.min(colors.length, glyphs.length); i++) glyphs[i].style.color = colors[i];
  }
  function setField(url) {
    init();
    // Only an internally encoded offline PNG is accepted, never a remote URL.
    if (!/^data:image\/png;base64,[A-Za-z0-9+/=]+$/.test(url)) return;
    const version=++generation, image=new Image(); image.src=url;
    image.decode().then(() => {
      if (version !== generation) return;
      // CSS no-repeat exposes the solid fallback outside the wallpaper bounds,
      // unlike native BitmapShader.CLAMP. Encode its edge rows/columns once and
      // stretch only those edges; never repeat/wrap the wallpaper or read a URL.
      const canvas=document.createElement('canvas'),ctx=canvas.getContext('2d');
      const xs=[0,0,image.width-1],ys=[0,0,image.height-1];
      const widths=[1,image.width,1],heights=[1,image.height,1];
      field=heights.map((height,row)=>widths.map((width,column)=>{
        if(row===1&&column===1)return `url("${url}")`;
        canvas.width=width;canvas.height=height;
        ctx.drawImage(image,xs[column],ys[row],width,height,0,0,width,height);
        return `url("${canvas.toDataURL('image/png')}")`;
      }));
      if (transform) gradient(transform);
    }).catch(() => { /* Keep readable solid text on decoding failure. */ });
  }
  function gradient(t) {
    if (![t.left,t.top,t.width,t.height].every(Number.isFinite) || t.width <= 0 || t.height <= 0) return;
    transform = t;
    if (!field) return;
    const positions = measure();
    for (let i=0;i<glyphs.length;i++) {
      const g=glyphs[i], box=positions[i];
      if (!g.dataset.quoteFallback) g.dataset.quoteFallback=getComputedStyle(g).color;
      const margin=Math.max(2,box[3]-box[1]); // Include glyph ink overhangs.
      const widths=[Math.max(0,t.left-box[0]+margin),t.width,Math.max(0,box[2]+margin-t.left-t.width)];
      const heights=[Math.max(0,t.top-box[1]+margin),t.height,Math.max(0,box[3]+margin-t.top-t.height)];
      const xs=[t.left-widths[0],t.left,t.left+t.width],ys=[t.top-heights[0],t.top,t.top+t.height];
      const images=[],sizes=[],offsets=[];
      for(const row of [1,0,2])for(const column of [1,0,2]){
        if(widths[column]<=0||heights[row]<=0)continue;
        images.push(field[row][column]);sizes.push(`${widths[column]}px ${heights[row]}px`);
        offsets.push(`${xs[column]-box[0]}px ${ys[row]-box[1]}px`);
      }
      g.style.backgroundColor=g.dataset.quoteFallback;
      g.style.backgroundImage=images.join(',');
      g.style.backgroundSize=sizes.join(',');
      g.style.backgroundPosition=offsets.join(',');
      g.style.backgroundRepeat='no-repeat';
      g.style.backgroundClip='text'; g.style.webkitBackgroundClip='text';
      g.style.color='transparent'; g.style.webkitTextFillColor='transparent';
    }
  }
  function reset() {
    transform=null; field=null; generation++;
    for (const g of glyphs) for (const key of ['color','background-color','background-image','background-size','background-position',
      'background-repeat','background-clip','-webkit-background-clip','-webkit-text-fill-color']) g.style.removeProperty(key);
    for(const g of glyphs)delete g.dataset.quoteFallback;
  }
  window.RikkaQuoteGlyphs = { measure, paint, reset, setField, gradient };
})();
