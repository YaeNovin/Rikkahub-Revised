// Inspect only the synthetic Debug WebViews reached through an explicit ADB forward.
const fs = require('node:fs'), assert = require('node:assert/strict');
const [port, output, mode = 'gradient'] = process.argv.slice(2);
assert(/^\d+$/.test(port));
(async () => {
  const targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
  const results = [];
  for (const target of targets) {
    let description;
    try { description = JSON.parse(target.description); } catch { continue; }
    if (!description.attached || !description.visible) continue;
    const url = new URL(target.webSocketDebuggerUrl); url.hostname = '127.0.0.1'; url.port = port;
    const ws = new WebSocket(url.href), pending = new Map(); let id = 0;
    await new Promise((resolve, reject) => { ws.addEventListener('open', resolve, {once:true}); ws.addEventListener('error', reject, {once:true}); });
    ws.addEventListener('message', event => {
      const m = JSON.parse(event.data), entry = pending.get(m.id);
      if (!entry) return;
      pending.delete(m.id); clearTimeout(entry.timer);
      m.error ? entry.reject(Error(JSON.stringify(m.error))) : entry.resolve(m.result);
    });
    const value = await new Promise((resolve, reject) => {
      const key = ++id, timer = setTimeout(() => reject(Error('CDP evaluation timed out')), 8000);
      pending.set(key, {resolve, reject, timer});
      ws.send(JSON.stringify({id:key, method:'Runtime.evaluate', params:{returnByValue:true, expression:`(()=>{
        const q=document.querySelector('.quote-accent');if(!q)return null;
        const glyphs=[...q.querySelectorAll('.rikka-quote-glyph')];return {ready:window.__rikkaRenderStatus,
          glyphCount:glyphs.length,colored:glyphs.filter(g=>!!g.style.color).length,
          solidReadable:getComputedStyle(q).color!=='rgba(0, 0, 0, 0)',
          gradient:glyphs.filter(g=>g.style.backgroundClip==='text'&&g.style.backgroundImage.startsWith('url("data:image/png;base64,')).length,
          noTexture:getComputedStyle(q).backgroundImage==='none',text:q.textContent,
          colors:glyphs.slice(0,8).map(g=>g.style.color)};})()`}}));
    });
    ws.close();
    if (value.result.value) results.push(value.result.value);
  }
  fs.writeFileSync(output, JSON.stringify(results, null, 2));
  assert(results.length > 0, 'No visible quote WebView');
  assert(results.every(r => r.ready === 'ready' && (mode==='solid' ? r.solidReadable && r.gradient===0 :
    r.glyphCount > 0 && r.colored === r.glyphCount && r.gradient === r.glyphCount) && r.noTexture), JSON.stringify(results));
  console.log(`PASS ${results.length} visible glyph-colored quotes`);
})().catch(error => { console.error(error); process.exitCode = 1; });
