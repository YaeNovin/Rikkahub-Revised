import {generate, validate} from './adapter.mjs';
let active, last;
const results = document.getElementById('results'), status = document.getElementById('status');
export function display(result) {
  const section = document.createElement('section'); section.dataset.engine = result.engine;
  const title = document.createElement('h2'); title.textContent = {langgen: '命名语言', lexicon: '词素名字', tracery: '中文故事'}[result.engine];
  section.append(title);
  const output = document.createElement('div'); output.className = 'output';
  for (const item of result.items) {
    const text = document.createElement('p'); text.textContent = item.text; output.append(text);
    if (item.meaning) {const meaning = document.createElement('p'); meaning.className = 'meaning'; meaning.textContent = item.meaning; output.append(meaning);}
  }
  section.append(output); results.append(section);
}
export function run(request) {
  active?.cancel();
  return new Promise((resolve, reject) => {
    validate(request);
    const classic = request.engine === 'tracery';
    const worker = classic ? new Worker('/assets/html/renderers/tracery-worker-v1.js') : new Worker('/probe/browser-worker.mjs', {type: 'module'});
    const handle = {cancel:()=>{finish();reject(Object.assign(new Error('已停止'), {code:'cancelled'}));}}; active = handle;
    function finish(){clearTimeout(timer);worker.terminate();if(active===handle)active=null;}
    const timer = setTimeout(() => {finish();reject(new Error('生成超时'));}, 8000);
    worker.onerror = event => {finish();reject(new Error(event.message));};
    if (classic) {
      generate(null, request, payload => new Promise(complete=>{worker.onmessage=({data})=>complete(data);worker.postMessage(payload);}))
        .then(result=>{finish();resolve(result);},error=>{finish();reject(error);});
    } else {
      worker.onmessage = ({data}) => {finish(); data.ok ? resolve(data.result) : reject(Object.assign(new Error(data.error), {code:data.code}));};
      worker.postMessage(request);
    }
  });
}
async function perform(request) {
  status.textContent = '正在生成';
  try {const result = await run(request); last = structuredClone(request); results.replaceChildren(); display(result); status.textContent = '已生成'; return result;}
  catch(error){status.textContent = error.message; throw error;}
}
document.getElementById('generate').onclick = () => perform({engine:document.getElementById('engine').value,seed:document.getElementById('seed').value,count:3}).catch(()=>{});
document.getElementById('replay').onclick = () => last && perform(last).catch(()=>{});
document.getElementById('cancel').onclick = () => {active?.cancel();status.textContent='已停止';};
addEventListener('pagehide',()=>active?.cancel());
window.probe = {run, display, clear:()=>results.replaceChildren()};
