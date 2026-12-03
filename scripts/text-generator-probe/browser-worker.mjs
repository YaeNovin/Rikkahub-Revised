import {loadLibraries, generate} from './adapter.mjs';
const libs = loadLibraries(new URL('/vendor/', location));
onmessage = async event => {
  try { postMessage({ok: true, result: await generate(await libs, event.data, () => {throw new Error('Use the production classic Tracery worker');})}); }
  catch (error) { postMessage({ok: false, code: error.code ?? 'generation_error', error: error.message}); }
};
