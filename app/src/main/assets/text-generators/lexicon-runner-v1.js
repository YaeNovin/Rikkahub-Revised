// RikkaHub adapter for the explicitly patched MIT Lexiconlang release.
import {createContext} from './lexicon-v1/core/dist/index.js';
import {buildLexicon, generateName} from './lexicon-v1/language/dist/index.js';
import * as presets from './lexicon-v1/fantasy/dist/language/cultures.js';

export function generateLexicon(request) {
    const culture = presets[request.culture];
    if (!culture || !['dwarvish','elvish','orcish','halfling','draconic'].includes(request.culture)) throw new Error('Unknown culture');
    const root = createContext({seed: 'rikkahub-lexicon-1:' + request.seed});
    // World/culture vocabulary stays independent of per-entity random draws.
    const vocabulary = buildLexicon(culture, root.child('vocabulary'));
    const meanings = new Map();
    for (const pack of culture.meaningPacks) for (const meaning of pack.meanings) meanings.set(meaning.id, meaning);
    for (const id of Object.keys(request.glosses)) if (!meanings.has(id)) throw new Error('Unknown gloss meaning: ' + id);
    const label = id => request.glosses[id] ?? meanings.get(id)?.label ?? id;
    const lexicon = {
        cultureId: culture.id,
        formOf: id => { if (!meanings.has(id)) throw new Error('Unknown meaning: ' + id); return vocabulary.formOf(id); },
        byClass: (part, tag) => vocabulary.byClass(part, tag).map(meaning => ({...meaning, label: label(meaning.id)})),
    };
    function name(kind, ctx) {
        if (!culture.templates[kind]?.length) throw new Error('Name kind ' + kind + ' is unavailable for ' + request.culture);
        return generateName(culture, kind, ctx, {lexicon});
    }
    const items = request.entity_ids.map((entityId, index) => {
        const ctx = root.child('entity:' + entityId);
        if (request.kind === 'word') {
            const id = request.meanings[index], text = lexicon.formOf(id);
            return {text, meaning: label(id), language: culture.id, entityId, parts: [{form:text, meaning:label(id), meaningId:id}]};
        }
        if (request.kind === 'full') {
            const given = name('given', ctx.child('given')), surname = name('surname', ctx.child('surname'));
            return {text:given.form+' '+surname.form, meaning:given.translation+' '+surname.translation, language:culture.id,
                entityId, given, surname, parts:[...given.parts,...surname.parts]};
        }
        const result = name(request.kind, ctx.child(request.kind));
        return {text:result.form, meaning:result.translation, language:result.language, entityId, parts:result.parts};
    });
    const used = [...new Set(items.flatMap(item=>item.parts.map(part=>part.meaningId)).filter(Boolean))].sort();
    return {version:'language-0.3.0/fantasy-0.4.0', adapter:'rikkahub-lexicon-1', items,
        culture:request.culture, kind:request.kind, entity_ids:request.entity_ids,
        vocabulary:used.map(id=>({id,form:lexicon.formOf(id),meaning:label(id)})),
        glosses_source:Object.keys(request.glosses).length?'explicit_override':'published_english_labels'};
}
globalThis.rikkaGenerateLexicon = generateLexicon;
