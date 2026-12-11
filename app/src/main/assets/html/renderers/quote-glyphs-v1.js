/* Offline DOM companion to native glyph-area quote coloring. No network,
 * innerHTML, or timers. Selection and copy retain original text. */
(() => {
  'use strict';
  let glyphs = [], dirty = true, boxes = [];
  function init() {
    if (window.__rikkaQuoteGlyphsReady || !Intl.Segmenter) return;
    const segmenter = new Intl.Segmenter(undefined, { granularity: 'grapheme' });
    for (const quote of document.querySelectorAll('.quote-accent')) {
      const walker = document.createTreeWalker(quote, NodeFilter.SHOW_TEXT);
      const nodes = []; while (walker.nextNode()) nodes.push(walker.currentNode);
      for (const node of nodes) {
        if (node.parentElement.closest('code,pre,rt,script,style,math,.katex,.rikka-quote-glyph')) continue;
        const fragment = document.createDocumentFragment();
        for (const { segment } of segmenter.segment(node.data)) {
          if (!segment.trim() || glyphs.length >= 16383) { fragment.append(document.createTextNode(segment)); continue; }
          const span = document.createElement('span'); span.className = 'rikka-quote-glyph'; span.textContent = segment;
          span.dataset.quoteGlyph = String(glyphs.length); glyphs.push(span); fragment.append(span);
        }
        node.replaceWith(fragment);
      }
    }
    const mark = () => { dirty = true; };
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
  function reset() { for (const g of glyphs) g.style.removeProperty('color'); }
  window.RikkaQuoteGlyphs = { measure, paint, reset };
})();
