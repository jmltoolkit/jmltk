/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

/** Runs the parse -> optional format -> highlight -> render pipeline. */
class PrettyPrintingFacade(
    private val parser: SnippetParser = SnippetParser(),
    private val highlighter: Highlighter = Highlighter(),
    private val formatter: JmlFmt = JmlFmt(),
    private val warning: (String) -> Unit = {},
) {
    fun render(
        input: String,
        options: RenderOptions = RenderOptions(),
    ): String {
        val parsed = parser.parse(input, options.language, options.snippet)
        if (parsed.kind == ParsedKind.PLAIN && !options.prettyPrint) {
            warning("Warning: input could not be parsed; output is not highlighted")
        }
        val source = if (options.prettyPrint) format(parsed, input, options) else input
        val highlighted =
            if (options.prettyPrint) {
                val reparsed = parser.parse(source, options.language, options.snippet)
                if (reparsed.kind == ParsedKind.PLAIN) {
                    warning("Warning: formatted input could not be parsed; output is not highlighted")
                }
                reparsed
            } else {
                parsed
            }

        return when (options.format) {
            OutputFormat.TEXT -> TextRenderer().render(source)

            OutputFormat.ANSI -> AnsiRenderer(options.color).render(highlighter.highlight(highlighted))

            OutputFormat.HTML -> {
                val separator = lineSeparatorFor(listOf(input), listOf(source))
                val fragment = HtmlRenderer().renderFragment(highlighter.highlight(highlighted), separator)
                if (options.htmlFull) {
                    HtmlRenderer().renderDocument(fragment, options.css, separator)
                } else {
                    fragment
                }
            }

            OutputFormat.LATEX -> {
                val body = LatexRenderer(raw = options.latexRaw).render(highlighter.highlight(highlighted))
                val styleName = latexStyleName(options)
                val prefix =
                    if (styleName != null) {
                        mintedStylePrefix(styleName, lineSeparatorFor(listOf(input), listOf(body)))
                    } else {
                        ""
                    }
                prefix + body
            }
        }
    }

    /**
     * Renders every input and joins the results with a blank line, removing at most one
     * terminating line break from each chunk so trailing blank lines and whitespace survive.
     * The separator matches CRLF when all chunks use CRLF line endings. For a full HTML document
     * the fragments are wrapped once, so several inputs produce one valid document.
     */
    fun renderAll(
        inputs: List<String>,
        options: RenderOptions = RenderOptions(),
    ): String {
        if (options.format == OutputFormat.HTML && options.htmlFull) {
            val fragments = inputs.map { removeTrailingLineBreak(render(it, options.copy(htmlFull = false))) }
            val separator = lineSeparatorFor(inputs, fragments)
            return HtmlRenderer()
                .renderDocument(fragments.joinToString(separator + separator), options.css, separator)
        }
        val styleName = latexStyleName(options)
        val effective = if (styleName != null) options.copy(style = null) else options
        val rendered = inputs.map { render(it, effective) }
        val separator = lineSeparatorFor(inputs, rendered)
        val body = rendered.joinToString(separator + separator) { removeTrailingLineBreak(it) } + separator
        return if (styleName != null) mintedStylePrefix(styleName, separator) + body else body
    }

    private fun latexStyleName(options: RenderOptions): String? {
        if (options.format != OutputFormat.LATEX || options.latexRaw || options.style == null) return null
        val style = options.style
        if (!isValidMintedStyle(style)) {
            throw PrettyPrintingException("Invalid minted style name: $style")
        }
        return style
    }

    private fun removeTrailingLineBreak(text: String): String =
        when {
            text.endsWith("\r\n") -> text.dropLast(2)
            text.endsWith("\n") -> text.dropLast(1)
            else -> text
        }

    private fun lineSeparatorFor(
        inputs: List<String>,
        rendered: List<String>,
    ): String {
        val renderedHasBreak = rendered.any { it.contains('\n') || it.contains('\r') }
        val sample = if (renderedHasBreak) rendered else inputs
        val hasCrlf = sample.any { it.contains("\r\n") }
        val hasBareLf = sample.any { BARE_LF.containsMatchIn(it) }
        return if (hasCrlf && !hasBareLf) "\r\n" else "\n"
    }

    private fun format(
        parsed: ParsedSource,
        input: String,
        options: RenderOptions,
    ): String {
        if (parsed.kind == ParsedKind.PLAIN) {
            throw PrettyPrintingException("Cannot pretty-print: the input does not parse")
        }
        return try {
            when (parsed.kind) {
                ParsedKind.COMPILATION_UNIT -> formatter.pp(input, options.width)
                ParsedKind.MEMBER -> formatMember(input, options.width)
                ParsedKind.STATEMENT -> formatStatement(input, options.width)
                ParsedKind.EXPRESSION -> formatExpression(input, options.width)
                else -> parsed.nodes.joinToString("\n") { it.toString().trimEnd() }
            }
        } catch (e: PrettyPrintingException) {
            throw e
        } catch (e: Exception) {
            throw PrettyPrintingException("Cannot pretty-print: ${e.message}")
        }
    }

    private fun formatMember(input: String, width: Int): String {
        val formatted = formatter.pp("class $SNIPPET_CLASS {\n$input\n}", width)
        val lines = formatted.trimEnd('\n').split('\n')
        val open = lines.indexOfFirst { it == "class $SNIPPET_CLASS {" }
        val close = lines.indexOfLast { it == "}" }
        check(open >= 0 && close > open) { "Cannot locate formatted member snippet" }
        return dedent(lines.subList(open + 1, close)).trimEnd()
    }

    private fun formatStatement(input: String, width: Int): String {
        val formatted = formatter.pp("class $SNIPPET_CLASS { void __m() {\n$input\n} }", width)
        val lines = formatted.trimEnd('\n').split('\n')
        val open = lines.indexOfFirst { it.contains("void __m() {") }
        val classClose = lines.indexOfLast { it == "}" }
        check(open >= 0 && classClose > open) { "Cannot locate formatted statement snippet" }
        var close = classClose - 1
        while (close > open && lines[close].trim() != "}") close--
        check(close > open) { "Cannot locate formatted statement snippet body" }
        return dedent(lines.subList(open + 1, close)).trimEnd()
    }

    private fun formatExpression(input: String, width: Int): String {
        val formatted = formatter.pp("class $SNIPPET_CLASS { Object __f = (\n$input\n); }", width)
        val marker = "Object __f ="
        val markerAt = formatted.indexOf(marker)
        check(markerAt >= 0) { "Cannot locate formatted expression snippet" }
        var open = markerAt + marker.length
        while (open < formatted.length && formatted[open].isWhitespace()) open++
        check(open < formatted.length && formatted[open] == '(') {
            "Cannot locate formatted expression snippet"
        }
        val close = matchingCloseParen(formatted, open)
        return formatted.substring(open + 1, close).trim()
    }

    private fun dedent(lines: List<String>): String {
        val indent =
            lines.filter { it.isNotBlank() }
                .minOfOrNull { line -> line.indexOfFirst { !it.isWhitespace() } }
                ?: 0
        return lines.joinToString("\n") { line ->
            when {
                line.isBlank() -> ""
                line.length >= indent -> line.substring(indent)
                else -> line.trimStart()
            }
        }
    }

    private fun matchingCloseParen(text: String, start: Int): Int {
        var depth = 0
        var i = start
        var lineComment = false
        var blockComment = false
        var quote: Char? = null
        while (i < text.length) {
            val c = text[i]
            if (lineComment) {
                if (c == '\n') lineComment = false
                i++
                continue
            }
            if (blockComment) {
                if (c == '*' && i + 1 < text.length && text[i + 1] == '/') {
                    blockComment = false
                    i += 2
                } else {
                    i++
                }
                continue
            }
            val currentQuote = quote
            if (currentQuote != null) {
                if (c == '\\' && i + 1 < text.length) {
                    i += 2
                } else {
                    if (c == currentQuote) quote = null
                    i++
                }
                continue
            }
            when {
                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    lineComment = true
                    i += 2
                }

                c == '/' && i + 1 < text.length && text[i + 1] == '*' -> {
                    blockComment = true
                    i += 2
                }

                c == '"' || c == '\'' -> {
                    quote = c
                    i++
                }

                c == '(' -> {
                    depth++
                    i++
                }

                c == ')' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }

                else -> i++
            }
        }
        throw IllegalStateException("Cannot locate formatted expression snippet")
    }

    private companion object {
        const val SNIPPET_CLASS = "__JmltkSnippet"
        val BARE_LF = Regex("(?<!\r)\n")
    }
}
