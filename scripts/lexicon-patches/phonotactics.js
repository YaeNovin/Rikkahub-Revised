// RikkaHub maintained patch for @lexiconlang/language 0.3.0 (MIT).
// Keep glyph tokens until whole-word constraints pass, including syllable joins.
import { constraintMatches } from './glyphs.js';

export function generateWord(glyphs, ctx) {
    validate(glyphs);
    for (let attempt = 0; attempt < 32; attempt++) {
        const current = attempt === 0 ? ctx : ctx.child(`constraint-attempt:${attempt}`);
        const shapeCtx = current.child('shape');
        const shape = pickWeighted(glyphs.wordShapes, shapeCtx);
        const [lo, hi = lo] = shape.split('-').map(Number);
        const count = lo === hi ? lo : shapeCtx.rng.nextInt(lo, hi + 1);
        const syllables = [], tokens = [], classes = [];
        for (let i = 0; i < count; i++) {
            const syllCtx = current.child(`syl:${i}`);
            const slots = pickWeighted(glyphs.syllables, syllCtx).trim().split(/\s+/);
            const syllable = slots.map((name, slot) => {
                const pool = glyphs.classes[name];
                const token = pool[syllCtx.child(`slot:${slot}`).rng.nextInt(0, pool.length)];
                classes.push(name); tokens.push(token); return token;
            });
            syllables.push(syllable.join(''));
        }
        if (!violatesConstraints(glyphs.constraints ?? [], classes, tokens)) {
            const word = syllables.join(glyphs.joiner ?? '');
            return !glyphs.joiner && word.length ? word[0].toUpperCase() + word.slice(1) : word;
        }
    }
    throw Object.assign(new Error('Phonotactic constraints could not be satisfied within 32 attempts'), {code: 'LEXICON_CONSTRAINT_EXHAUSTED'});
}

function violatesConstraints(constraints, classes, tokens) {
    for (const constraint of constraints) {
        const length = constraint.pattern.length;
        for (let i = 0; i + length <= classes.length; i++) {
            if (!constraintMatches(constraint.pattern, classes.slice(i, i + length))) continue;
            if (constraint.rule === 'forbid') return true;
            const counts = new Map();
            for (const token of tokens.slice(i, i + length)) {
                const count = (counts.get(token) ?? 0) + 1;
                if (count > constraint.rule.maxOccurrences) return true;
                counts.set(token, count);
            }
        }
    }
    return false;
}

function validate(glyphs) {
    const fail = () => { throw new Error('Invalid or oversized glyph system'); };
    if (!glyphs || !glyphs.classes || Object.keys(glyphs.classes).length > 32) fail();
    for (const pool of Object.values(glyphs.classes)) {
        if (!Array.isArray(pool) || !pool.length || pool.length > 64 || pool.some(x => typeof x !== 'string' || !x.length || x.length > 16)) fail();
    }
    for (const list of [glyphs.syllables, glyphs.wordShapes]) {
        if (!Array.isArray(list) || !list.length || list.length > 64 || list.some(x => !Array.isArray(x) || x.length !== 2 || typeof x[0] !== 'string' || !Number.isFinite(x[1]) || x[1] <= 0) || !Number.isFinite(list.reduce((n,x)=>n+x[1],0))) fail();
    }
    for (const [template] of glyphs.syllables) {
        const slots = template.trim().split(/\s+/);
        if (slots.length > 8 || slots.some(name => !Object.prototype.hasOwnProperty.call(glyphs.classes, name))) fail();
    }
    for (const [shape] of glyphs.wordShapes) {
        if (!/^[1-8](?:-[1-8])?$/.test(shape)) fail();
        const [lo, hi = lo] = shape.split('-').map(Number);
        if (lo > hi) fail();
    }
    if (glyphs.joiner !== undefined && (typeof glyphs.joiner !== 'string' || glyphs.joiner.length > 8)) fail();
    if (glyphs.constraints !== undefined && (!Array.isArray(glyphs.constraints) || glyphs.constraints.length > 32)) fail();
    for (const constraint of glyphs.constraints ?? []) {
        if (!Array.isArray(constraint.pattern) || !constraint.pattern.length || constraint.pattern.length > 8 || constraint.pattern.some(name => name !== '*' && !Object.prototype.hasOwnProperty.call(glyphs.classes, name))) fail();
        if (constraint.rule !== 'forbid' && (!constraint.rule || !Number.isInteger(constraint.rule.maxOccurrences) || constraint.rule.maxOccurrences < 1 || constraint.rule.maxOccurrences > 8)) fail();
    }
}

function pickWeighted(items, ctx) {
    const total = items.reduce((sum, [, weight]) => sum + weight, 0);
    let roll = ctx.rng.next() * total;
    for (const [item, weight] of items) {
        if (roll < weight) return item;
        roll -= weight;
    }
    return items[items.length - 1][0];
}
