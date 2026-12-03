package me.rerere.rikkahub.ui.components.richtext

private val MARKDOWN_FENCED_CODE_REGEX = Regex(
    pattern = "(?ms)^[ \\t]{0,3}(`{3,}|~{3,})[^\\r\\n]*(?:\\r?\\n|$).*?(?:^[ \\t]{0,3}\\1[ \\t]*(?:\\r?$)|\\z)",
)
private val MARKDOWN_INLINE_CODE_REGEX = Regex("(?s)(`+).+?\\1")
private val MARKDOWN_INDENTED_CODE_REGEX = Regex("(?m)^(?: {4}|\\t).*$")
private val INLINE_LATEX_DELIMITER_REGEX = Regex("(?<!\\\\)\\\\\\(([\\s\\S]+?)(?<!\\\\)\\\\\\)")
private val BLOCK_LATEX_DELIMITER_REGEX = Regex("(?<!\\\\)\\\\\\[([\\s\\S]+?)(?<!\\\\)\\\\\\]")
private val LATEX_DISPLAY_ENVIRONMENT_REGEX = Regex(
    pattern = "\\\\begin\\{(equation\\*?|align\\*?|gather\\*?|multline\\*?|displaymath)\\}([\\s\\S]*?)\\\\end\\{\\1\\}",
    option = RegexOption.IGNORE_CASE,
)
private val BARE_LATEX_LINE_REGEX = Regex(
    pattern = "(?m)^[ \\t]*(\\\\(?:displaystyle\\s+)?(?:d?frac|tfrac|sqrt|sum|prod|int|lim|begin\\{cases\\}|mathbf|mathbb|mathcal|operatorname)\\b[^\\r\\n]*)$",
)
private val INLINE_LATEX_LINE_BREAK_REGEX = Regex("[ \\t]*\\r?\\n[ \\t]*")
private val INLINE_PARAGRAPH_BREAK_REGEX = Regex("""\r?\n[ \t]*\r?\n""")
// Android uses ICU regex, which rejects quantifying a zero-width boundary (\b?).
// TeX word commands end at a non-letter; punctuation commands need no boundary.
private val LATEX_LAYOUT_COMMAND_REGEX = Regex("\\\\(?:(?:left|right|quad|qquad)(?![A-Za-z])|[,;!])")

internal fun normalizeMarkdownLatex(content: String, normalizeDelimiters: Boolean = true): String {
    if ('\\' !in content) return content
    val protectedRanges = buildList {
        addAll(proseLiteralRanges(content, protectMath = false))
        Regex("""(?s)(?<!\\)\$\$.*?(?<!\\)\$\$|(?<![\\$])\$(?!\$)[^\r\n$]+(?<!\\)\$""")
            .findAll(content).forEach { add(it.range) }
        MARKDOWN_FENCED_CODE_REGEX.findAll(content).forEach { add(it.range) }
        MARKDOWN_INLINE_CODE_REGEX.findAll(content).forEach { add(it.range) }
        MARKDOWN_INDENTED_CODE_REGEX.findAll(content).forEach { add(it.range) }
    }.sortedBy(IntRange::first).fold(mutableListOf<IntRange>()) { merged, range ->
        val previous = merged.lastOrNull()
        if (previous == null || range.first > previous.last + 1) {
            merged += range
        } else if (range.last > previous.last) {
            merged[merged.lastIndex] = previous.first..range.last
        }
        merged
    }

    val result = StringBuilder(content.length)
    var cursor = 0
    protectedRanges.forEach { range ->
        if (cursor < range.first) {
            result.append(normalizeLatexInMarkdownText(content.substring(cursor, range.first), normalizeDelimiters))
        }
        result.append(content, range.first, range.last + 1)
        cursor = range.last + 1
    }
    if (cursor < content.length) {
        result.append(normalizeLatexInMarkdownText(content.substring(cursor), normalizeDelimiters))
    }
    return result.toString()
}

/** Preserve formulas before Markdown consumes TeX backslashes or tight delimiters. */
internal fun protectMarkdownMath(content: String, protectRejectedDollars: Boolean = true): String {
    if ('$' !in content && listOf("\\(", "\\[", "\\ce{", "\\pu{").none(content::contains)) return content
    val containers = mutableListOf<IntRange>()
    val references = mutableListOf<IntRange>()
    val literalRanges = proseLiteralRanges(content, protectMath = false, inlineContainers = containers, referenceSyntax = references)
    val chemistry = chemicalArgumentRanges(content)
    // mhchem's [above][below] arrow labels resemble Markdown reference links.
    // Only references wholly inside a complete chemical argument yield to math;
    // links surrounding formulas, destinations, code and HTML stay protected.
    val ranges = literalRanges.filterNot { range -> range in references &&
        chemistry.any { range.first > it.first && range.last < it.last } }
    val edits = mutableListOf<Triple<Int, Int, String>>()
    fun inlineEnd(at: Int): Int = containers.asSequence().filter { at in it }.minOfOrNull { it.last + 1 } ?: content.length
    var index = 0
    var rangeIndex = 0
    while (index < content.length) {
        while (rangeIndex < ranges.size && ranges[rangeIndex].last < index) rangeIndex++
        val opaque = ranges.getOrNull(rangeIndex)
        if (opaque != null && index in opaque) { index = opaque.last + 1; continue }
        if ((content.startsWith("\\(", index) || content.startsWith("\\[", index)) && !isMathEscaped(content, index)) {
            val block = content[index + 1] == '['
            val closing = if (block) "\\]" else "\\)"
            val start = index + 2
            var end = content.indexOf(closing, start)
            while (end > start && isMathEscaped(content, end)) end = content.indexOf(closing, end + 2)
            if (end - start in 1..8000 &&
                (block || end + 2 <= inlineEnd(index)) &&
                (block || !INLINE_PARAGRAPH_BREAK_REGEX.containsMatchIn(content.substring(start, end))) &&
                ranges.none { it.first < end && it.last >= start }) {
                edits += Triple(index, end + 2, mathSourceSpan(content.substring(start, end).trim(), !block, content.substring(index, end + 2)))
                index = end + 2; continue
            }
        } else if (content[index] == '$' && !isMathEscaped(content, index)) {
            val run = dollarRunLength(content, index)
            val block = run == 2
            val start = index + run
            val limit = if (block) content.length else inlineEnd(index)
            var end = start
            while (run <= 2 && end < limit && end - start <= 8000 && (block || content[end] !in "\r\n")) {
                if (content[end] == '$' && !isMathEscaped(content, end)) break
                end++
            }
            val closingRun = dollarRunLength(content, end)
            if (run <= 2 && end < limit && end - start in 1..8000 && closingRun == run &&
                (block || !content[start].isWhitespace() && !content[end - 1].isWhitespace() &&
                    content.getOrNull(end + 1)?.isDigit() != true && !currencyDollarContent(content.substring(start, end)))) {
                val formula = content.substring(start, end)
                if (ranges.none { it.first < end && it.last >= start }) {
                    edits += Triple(index, end + run, mathSourceSpan(formula, !block, content.substring(index, end + run)))
                    index = end + run; continue
                }
            }
            // Prevent a second, more permissive GFM/markdown-it pass from
            // interpreting a rejected delimiter differently. Display stays literal.
            if (protectRejectedDollars) edits += Triple(index, start, "\\$".repeat(run))
            index = start; continue
        } else if ((content.startsWith("\\ce{", index) || content.startsWith("\\pu{", index)) &&
            !isMathEscaped(content, index)) {
            var depth = 1
            var end = index + 4
            while (end < content.length && depth > 0 && end - index <= 8000) {
                if (!isMathEscaped(content, end)) {
                    if (content[end] == '{') depth++ else if (content[end] == '}') depth--
                }
                end++
            }
            if (depth == 0 && end <= inlineEnd(index) && ranges.none { it.first < end && it.last >= index }) {
                edits += Triple(index, end, mathSourceSpan(content.substring(index, end), true, content.substring(index, end)))
                index = end; continue
            }
        }
        index++
    }
    return StringBuilder(content).apply { edits.asReversed().forEach { (start, end, value) -> replace(start, end, value) } }.toString()
}

private fun chemicalArgumentRanges(content: String): List<IntRange> = buildList {
    Regex("""\\(?:ce|pu)\{""").findAll(content).forEach { command ->
        if (isMathEscaped(content, command.range.first)) return@forEach
        var depth = 1
        var end = command.range.last + 1
        while (end < content.length && depth > 0 && end - command.range.first <= 8000) {
            if (!isMathEscaped(content, end)) {
                if (content[end] == '{') depth++ else if (content[end] == '}') depth--
            }
            end++
        }
        if (depth == 0 && !INLINE_PARAGRAPH_BREAK_REGEX.containsMatchIn(content.substring(command.range.first, end)))
            add(command.range.first until end)
    }
}

private fun dollarRunLength(source: String, index: Int): Int {
    var end = index
    while (source.getOrNull(end) == '$') end++
    return end - index
}

private fun isMathEscaped(source: String, index: Int): Boolean {
    var cursor = index - 1
    while (cursor >= 0 && source[cursor] == '\\') cursor--
    return (index - cursor - 1) % 2 == 1
}

private fun currencyDollarContent(formula: String): Boolean {
    if (formula.all { it.isDigit() || it in " ,." }) return true
    // Monetary prose is not an equation just because another dollar appears
    // later. Numeric algebra (5x, 5+2, 5\\text{m}) remains supported.
    return formula.firstOrNull()?.isDigit() == true &&
        Regex("""^\d[\d.,]*[，。；：!?]|^\d[\d.,]*\s+\p{L}{2,}(?:\s|$)""").containsMatchIn(formula)
}

/** Protect explicit source before delimiter normalization so disabled rendering is lossless. */
internal fun prepareProseMath(content: String, protectRejectedDollars: Boolean = true): String {
    val explicit = protectMarkdownMath(content, protectRejectedDollars)
    return protectMarkdownMath(normalizeMarkdownLatex(explicit, normalizeDelimiters = false), protectRejectedDollars)
}

private fun mathSourceSpan(formula: String, inline: Boolean, source: String): String {
    val encoded = java.util.Base64.getEncoder().encodeToString(source.toByteArray(Charsets.UTF_8))
    return academicSourceMarker("<span class=\"math\" inline=\"$inline\" data-math-source=\"$encoded\">${formula.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")}</span>", false)
}

/** A bounded macro with explicit arguments may render; its suffix always stays prose. */
private fun bareLatexMacroEnd(source: String): Int? {
    val command = Regex("""\\(?:dfrac|tfrac|frac|sqrt|mathbf|mathbb|mathcal|operatorname)\b""").find(source) ?: return null
    if (command.range.first != 0) return null
    var cursor = command.range.last + 1
    val arguments = if (command.value in setOf("\\frac", "\\dfrac", "\\tfrac")) 2 else 1
    repeat(arguments) {
        while (source.getOrNull(cursor)?.isWhitespace() == true) cursor++
        if (source.getOrNull(cursor) != '{') return null
        var depth = 0
        do {
            if (source[cursor] == '{') depth++ else if (source[cursor] == '}') depth--
            cursor++
        } while (depth > 0 && cursor < source.length)
        if (depth != 0) return null
    }
    return cursor
}

private fun normalizeLatexInMarkdownText(text: String, normalizeDelimiters: Boolean): String {
    var normalized = if (!normalizeDelimiters) text else BLOCK_LATEX_DELIMITER_REGEX.replace(text) { match ->
        "$$${match.groupValues[1].trim()}$$"
    }
    if (normalizeDelimiters) normalized = INLINE_LATEX_DELIMITER_REGEX.replace(normalized) { match ->
        if (INLINE_PARAGRAPH_BREAK_REGEX.containsMatchIn(match.groupValues[1])) match.value
        else "$${match.groupValues[1].trim().replace(INLINE_LATEX_LINE_BREAK_REGEX, " ")}$"
    }
    val delimited = Regex("""(?s)\$\$.*?\$\$|\$[^\r\n$]+\$""").findAll(normalized).map { it.range }.toList()
    normalized = LATEX_DISPLAY_ENVIRONMENT_REGEX.replace(normalized) { match ->
        if (delimited.any { match.range.first in it }) match.value else "$$${match.value}$$"
    }
    return BARE_LATEX_LINE_REGEX.replace(normalized) { match ->
        val source = match.groupValues[1].trim()
        val end = bareLatexMacroEnd(source)
        when (end) {
            null -> match.value
            source.length -> "$$$source$$"
            else -> "$${source.substring(0, end)}$" + source.substring(end)
        }
    }
}

internal fun latexRenderCandidates(latex: String): List<String> {
    val normalized = latex
        .trim()
        .stripLatexDelimiters()
        .replace("\uFEFF", "")
        .replace("\u200B", "")
        .replace("−", "-")
        .replace("×", "\\times ")
        .replace("÷", "\\div ")
        .replace("≤", "\\le ")
        .replace("≥", "\\ge ")
        .replace("≠", "\\ne ")
        .replace("±", "\\pm ")
        .replace("∓", "\\mp ")
        .replace("∞", "\\infty ")
        .replace("⋅", "\\cdot ")

    val compatibilityFallback = normalized
        .replace("\\operatorname*", "\\mathrm")
        .replace("\\dfrac", "\\frac")
        .replace("\\tfrac", "\\frac")
        .replace("\\dbinom", "\\binom")
        .replace("\\tbinom", "\\binom")
        .replace("\\operatorname", "\\mathrm")
        .replace("\\textnormal", "\\mathrm")
        .replace("\\textrm", "\\mathrm")
        .replace("\\texttt", "\\mathtt")
        .replace("\\text", "\\mathrm")
        .replace("\\boldsymbol", "\\mathbf")
        .replace("\\bm", "\\mathbf")
        .replace("\\mathbbm", "\\mathbb")
        .replace("\\pmb", "\\mathbf")

    val environmentFallback = compatibilityFallback
        .replace(
            Regex("\\\\begin\\{(?:equation\\*?|align\\*?|gather\\*?|multline\\*?|displaymath)\\}", RegexOption.IGNORE_CASE),
            "",
        )
        .replace(
            Regex("\\\\end\\{(?:equation\\*?|align\\*?|gather\\*?|multline\\*?|displaymath)\\}", RegexOption.IGNORE_CASE),
            "",
        )
        .replace(Regex("\\\\(?:label|tag)\\{[^{}]*\\}"), "")
        .replace(Regex("\\\\(?:notag|nonumber|displaystyle|textstyle)\\b"), "")
        .replace("&", "")
        .replace("\\\\", " \\quad ")

    return listOf(normalized, compatibilityFallback, environmentFallback.trim())
        .filter(String::isNotBlank)
        .distinct()
}

internal fun latexReadableFallback(latex: String): String {
    var readable = latexRenderCandidates(latex).lastOrNull().orEmpty()
    repeat(4) {
        readable = readable
            .replace(Regex("\\\\(?:dfrac|tfrac|frac)\\{([^{}]*)\\}\\{([^{}]*)\\}"), "($1)/($2)")
            .replace(Regex("\\\\sqrt\\{([^{}]*)\\}"), "√($1)")
            .replace(Regex("\\\\(?:mathrm|mathbf|mathbb|mathcal|mathtt)\\{([^{}]*)\\}"), "$1")
    }
    val symbols = linkedMapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "theta" to "θ", "lambda" to "λ", "mu" to "μ",
        "pi" to "π", "rho" to "ρ", "sigma" to "σ", "phi" to "φ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Sigma" to "Σ", "Phi" to "Φ", "Omega" to "Ω",
        "times" to "×", "div" to "÷", "cdot" to "·", "pm" to "±", "mp" to "∓",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠",
        "infty" to "∞", "to" to "→", "rightarrow" to "→", "leftarrow" to "←",
        "sum" to "Σ", "prod" to "Π", "int" to "∫",
    )
    symbols.forEach { (macro, symbol) ->
        readable = readable.replace(Regex("\\\\$macro\\b"), symbol)
    }
    return readable
        .replace(LATEX_LAYOUT_COMMAND_REGEX, " ")
        .replace(Regex("\\\\([A-Za-z]+)\\*?"), "$1")
        .replace("\\{", "{")
        .replace("\\}", "}")
        .replace("{", "")
        .replace("}", "")
        .replace("\\", "")
        .replace(Regex("[ \\t]{2,}"), " ")
        .trim()
        .ifBlank { latex.trim().trim('$') }
}

private fun String.stripLatexDelimiters(): String = when {
    startsWith("$$") && endsWith("$$") && length >= 4 -> substring(2, length - 2).trim()
    startsWith("$") && endsWith("$") && length >= 2 -> substring(1, length - 1).trim()
    startsWith("\\[") && endsWith("\\]") && length >= 4 -> substring(2, length - 2).trim()
    startsWith("\\(") && endsWith("\\)") && length >= 4 -> substring(2, length - 2).trim()
    else -> this
}
