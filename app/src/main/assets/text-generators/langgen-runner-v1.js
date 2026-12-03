/* App-owned pure-text adapter. No DOM/network bindings, no user-supplied JS. */
'use strict';
globalThis.rikkaGenerateLanggen = function(request) {
    const encodedSeed = 'rk1-' + Array.from(unescape(encodeURIComponent(request.seed)), c => c.charCodeAt(0).toString(16).padStart(2, '0')).join('');
    const language = new globalThis.RKLanguage(null, encodedSeed);
    const operations = [], items = [];
    function apply(operation) {
        const word = language.createWord(operation.key);
        const text = operation.mode === 'phrase' ? language.createPhrase(operation.key) : word;
        operations.push({mode: operation.mode, key: operation.key});
        return {text, key: operation.key, phonemes: language.words_ipa.inst.get(word)};
    }
    for (const operation of request.history) apply(operation);
    for (const key of request.keys) items.push(apply({mode: request.mode, key}));
    return {version: '0.7.1', adapter: 'esm-utf8-hex-v1', items, operations};
};
