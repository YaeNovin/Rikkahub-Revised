// Evaluation adapter only. Nothing here is registered as an Android/model tool.
export const versions = Object.freeze({langgen: '0.7.1', language: '0.3.0', fantasy: '0.4.0', tracery: '2.8.4'});
export const demoGrammar = {
  origin: ['#[主角:#名字#]故事#'],
  名字: ['小满', '星禾', '青岚', '月白'],
  故事: ['#主角#在#地方#拾到一封信，信封上也写着“#主角#”。'],
  地方: ['雨后的旧书店', '开满桂花的庭院', '山间车站'],
};

export async function loadLibraries(base) {
  const [langgen, core, language, fantasy, grammar] = await Promise.all([
    import(new URL('node_modules/@dropecho/langgen/dist/js/esm/index.js', base)),
    import(new URL('node_modules/@lexiconlang/core/dist/index.js', base)),
    import(new URL('node_modules/@lexiconlang/language/dist/index.js', base)),
    import(new URL('node_modules/@lexiconlang/fantasy/dist/index.js', base)),
    import(new URL('node_modules/@lexiconlang/grammar/dist/index.js', base)),
  ]);
  return {langgen, core, language, fantasy, grammar};
}

// langgen truncates raw seeds at a dot. A versioned, injective UTF-8 encoding
// preserves user strings, including dots and non-ASCII names, in the adapter.
export function langgenSeed(seed) {
  return 'rk1-' + Array.from(new TextEncoder().encode(seed), x => x.toString(16).padStart(2, '0')).join('');
}

export function tracerySeed(seed) {
  let value = 2166136261;
  for (const byte of new TextEncoder().encode(seed)) value = Math.imul(value ^ byte, 16777619);
  return value | 0;
}

function fail(code, message) { throw Object.assign(new Error(message), {code}); }
export function validate(request) {
  if (!request || typeof request !== 'object' || Array.isArray(request)) fail('invalid_request', 'Expected a JSON object');
  if (!['langgen', 'lexicon', 'tracery'].includes(request.engine)) fail('unknown_engine', 'Unknown text generator');
  if (typeof request.seed !== 'string' || request.seed.length < 1 || request.seed.length > 128) fail('invalid_seed', 'seed must contain 1..128 characters');
  if (!Number.isInteger(request.count) || request.count < 1 || request.count > 8) fail('invalid_count', 'count must be 1..8');
  const extra = Object.keys(request).filter(k => !['engine', 'seed', 'count', 'culture', 'kind', 'grammar'].includes(k));
  if (extra.length) fail('unknown_parameter', 'Unsupported parameter: ' + extra.join(','));
  if (request.engine !== 'lexicon' && (request.culture !== undefined || request.kind !== undefined)) fail('unsupported_parameter', 'culture/kind require lexicon');
  if (request.engine !== 'tracery' && request.grammar !== undefined) fail('unsupported_parameter', 'grammar requires tracery');
  if (request.engine === 'lexicon') {
    if (!['dwarvish', 'elvish', 'orcish', 'halfling', 'draconic'].includes(request.culture ?? 'dwarvish')) fail('invalid_culture', 'Unknown culture');
    if (!['given', 'surname'].includes(request.kind ?? 'given')) fail('invalid_kind', 'Unsupported name kind');
  }
  if (request.grammar !== undefined) {
    const g = request.grammar;
    if (!g || typeof g !== 'object' || Array.isArray(g) || !Object.hasOwn(g, 'origin') || JSON.stringify(g).length > 32768) fail('invalid_grammar', 'Expected a bounded grammar with origin');
    for (const [key, value] of Object.entries(g)) {
      if (['__proto__', 'constructor', 'prototype'].includes(key)) fail('invalid_grammar', 'Reserved symbol');
      const rules = typeof value === 'string' ? [value] : value;
      if (!Array.isArray(rules) || !rules.length || rules.some(x => typeof x !== 'string')) fail('invalid_grammar', 'Only text rules are supported');
    }
  }
  return request;
}

export async function generate(libs, input, expandTracery) {
  const request = validate(input), started = performance.now();
  const {engine, seed, count} = request;
  let items;
  if (engine === 'langgen') {
    const lang = new libs.langgen.Language(null, langgenSeed(seed));
    items = Array.from({length: count}, (_, index) => {
      const key = 'name:' + index, text = lang.createWord(key);
      return {text, key, phonemes: lang.words_ipa.inst.get(text)};
    });
  } else if (engine === 'lexicon') {
    const culture = libs.fantasy[request.culture ?? 'dwarvish'];
    const ctx = libs.core.createContext({seed});
    items = Array.from({length: count}, (_, index) => {
      const result = libs.language.generateName(culture, request.kind ?? 'given', ctx.child('name:' + index));
      return {text: result.form, meaning: result.translation, language: result.language, parts: result.parts};
    });
  } else {
    const grammar = Object.fromEntries(Object.entries(request.grammar ?? demoGrammar).map(([k, v]) => [k, typeof v === 'string' ? [v] : v]));
    const result = await expandTracery({grammar, start: 'origin', seed: tracerySeed(seed), count});
    if (!result.ok) fail('grammar_error', result.error);
    items = result.outputs.map(text => ({text}));
  }
  if (items.some(x => !x.text || x.text.length > 8192) || items.reduce((n, x) => n + x.text.length, 0) > 32768) fail('output_budget', 'Output exceeds text budget');
  return {status: 'ok', engine, versions, seed, seedAdapter: engine === 'langgen' ? 'utf8-hex-v1' : engine === 'tracery' ? 'fnv1a32-v1' : 'upstream',
    items, text: items.map(x => x.text).join('\n'), elapsedMs: performance.now() - started};
}

// Evaluate persistence by replaying the same bounded operation history, rather
// than JSON-serializing Haxe runtime classes or pretending a seed is a snapshot.
export function langgenSession(libs, seed, previous = []) {
  if (previous.length > 512) fail('history_budget', 'History exceeds 512 operations');
  const language = new libs.langgen.Language(null, langgenSeed(seed)), history = [];
  function word(key) {
    if (typeof key !== 'string' || !key.length || key.length > 64 || history.length >= 512) fail('history_budget', 'Invalid key or full history');
    const result = language.createWord(key); history.push(key); return result;
  }
  previous.forEach(word);
  return {word, snapshot: () => ({version: 1, engine: versions.langgen, seed, operations: [...history]})};
}
