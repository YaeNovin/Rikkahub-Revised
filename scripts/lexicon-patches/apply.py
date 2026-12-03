"""Auditable, fail-closed transformations of the pinned MIT release modules."""
from pathlib import Path

def once(text, before, after):
    if text.count(before) != 1:
        raise ValueError('Pinned source preimage does not match: ' + before[:90])
    return text.replace(before, after, 1)

def patch(package, name, text):
    if package == 'language' and name == 'dist/phonotactics.js':
        return (Path(__file__).parent / 'phonotactics.js').read_text(encoding='utf-8')
    if package == 'language' and name == 'dist/templates.js':
        text = once(text, 'generateName(culture, nameKind, ctx)', 'generateName(culture, nameKind, ctx, options = {})')
        text = once(text, 'const lexicon = buildLexicon(culture, ctx.child("lexicon"));',
                    'const lexicon = options.lexicon ?? buildLexicon(culture, ctx.child("lexicon"));\n    if (lexicon.cultureId !== culture.id) throw new Error("Lexicon culture mismatch");')
        text = once(text, 'nextInt(0, candidates.length - 1)', 'nextInt(0, candidates.length)')
        text = once(text, 'let roll = ctx.rng.nextInt(0, totalWeight - 1);',
                    'if (!items.length || !Number.isFinite(totalWeight) || items.some(([,w]) => !Number.isFinite(w) || w <= 0)) throw new Error("Invalid template weights");\n    let roll = ctx.rng.next() * totalWeight;')
        text = once(text, 'parts.push({ form: morpheme, meaning: meaning.label ?? meaning.id });',
                    'parts.push({ form: morpheme, meaning: meaning.label ?? meaning.id, meaningId: meaning.id });')
        return text.removesuffix('//# sourceMappingURL=templates.js.map\n')
    if package == 'fantasy' and name == 'dist/index.js':
        text = once(text, 'import { generateName }', 'import { generateName, buildLexicon }')
        text = once(text, 'const givenTN = givenName.generate(ctx.child("given"));\n        const surnameTN = surname.generate(ctx.child("surname"));',
                    'const culture = raceToCulture(r);\n        const lexicon = buildLexicon(culture, ctx.child("lexicon"));\n        const givenTN = generateName(culture, "given", ctx.child("given"), {lexicon});\n        const surnameTN = generateName(culture, "surname", ctx.child("surname"), {lexicon});')
        text = once(text, 'nextInt(0, allCultures.length - 1)', 'nextInt(0, allCultures.length)')
        return text.removesuffix('//# sourceMappingURL=index.js.map\n')
    return text
