/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

/** Returns whether [style] is a safe Pygments/minted style name. */
internal fun isValidMintedStyle(style: String): Boolean = MINTED_STYLE_NAME.matches(style)

/** Builds the minted style header for [style] using [lineSeparator], rejecting unsafe names. */
internal fun mintedStylePrefix(
    style: String,
    lineSeparator: String = "\n",
): String {
    require(isValidMintedStyle(style)) { "Invalid minted style name: $style" }
    return "\\usemintedstyle{$style}$lineSeparator"
}

private val MINTED_STYLE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9_.-]*")

/**
 * LaTeX renderer. In minted mode it emits Pygments-compatible `\PYG{class}{...}` body content; in
 * raw mode it emits semantic `\jml<class>{...}` macros whose definitions come from [preamble].
 *
 * ```latex
 * \jmlkd{public} \jmlnc{A}
 * ```
 */
class LatexRenderer(private val raw: Boolean = false) {
    fun render(spans: List<Span>): String =
        buildString {
            for ((style, text) in groups(spans)) {
                if (style == StyleClass.TEXT) {
                    append(
                        when {
                            text.isBlank() -> text
                            raw -> escapeLatex(text)
                            else -> escapePygments(text)
                        }
                    )
                } else {
                    appendStyled(this, style, text)
                }
            }
        }

    private fun appendStyled(
        result: StringBuilder,
        style: StyleClass,
        text: String,
    ) {
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\r' || c == '\n') {
                appendStyledLine(result, style, text.substring(start, i))
                val breakStart = i
                i = if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i + 2 else i + 1
                result.append(text, breakStart, i)
                start = i
            } else {
                i++
            }
        }
        appendStyledLine(result, style, text.substring(start))
    }

    private fun appendStyledLine(
        result: StringBuilder,
        style: StyleClass,
        line: String,
    ) {
        if (line.isEmpty()) return
        if (raw) {
            result.append("\\jml").append(style.latexMacro).append("{")
            result.append(escapeLatex(line)).append("}")
        } else {
            result.append("\\PYG{").append(style.cssClass).append("}{")
            result.append(escapePygments(line)).append("}")
        }
    }

    /**
     * Returns the LaTeX preamble defining the `fontenc`/`textcomp`/`xcolor` setup and semantic
     * `\jml*` macros used in [raw] mode. Only valid for a raw renderer.
     *
     * ```latex
     * \usepackage[T1]{fontenc}
     * ```
     */
    fun preamble(): String {
        require(raw) { "preamble() requires raw mode" }
        return buildString {
            append("\\usepackage[T1]{fontenc}\n")
            append("\\usepackage{textcomp}\n")
            append("\\usepackage{xcolor}\n")
            for (style in StyleClass.values()) {
                if (style == StyleClass.TEXT) continue
                val attributes = pygmentsDefault[style]
                val colorName = "jmltk" + style.latexMacro.replaceFirstChar { it.uppercase() }
                if (attributes?.rgb != null) {
                    append("\\definecolor{")
                    append(colorName)
                    append("}{HTML}{")
                    append(String.format("%06X", attributes.rgb))
                    append("}\n")
                }
                append("\\newcommand{\\jml")
                append(style.latexMacro)
                append("}[1]{")
                if (attributes?.rgb != null) append("\\textcolor{").append(colorName).append("}{")
                if (attributes?.bold == true) append("\\textbf{")
                if (attributes?.italic == true) append("\\textit{")
                append("#1")
                if (attributes?.italic == true) append("}")
                if (attributes?.bold == true) append("}")
                if (attributes?.rgb != null) append("}")
                append("}\n")
            }
        }
    }

    private fun groups(spans: List<Span>): List<Pair<StyleClass, String>> {
        val groups = mutableListOf<Pair<StyleClass, StringBuilder>>()
        for (span in spans) {
            if (groups.isNotEmpty() && groups.last().first == span.style) {
                groups.last().second.append(span.text)
            } else {
                groups.add(span.style to StringBuilder(span.text))
            }
        }
        return groups.map { it.first to it.second.toString() }
    }

    private fun escapePygments(text: String): String =
        buildString {
            for (c in text) {
                when (c) {
                    '\\' -> append("\\PYGZbs{}")
                    '{' -> append("\\PYGZob{}")
                    '}' -> append("\\PYGZcb{}")
                    '^' -> append("\\PYGZca{}")
                    '_' -> append("\\PYGZus{}")
                    '&' -> append("\\PYGZam{}")
                    '<' -> append("\\PYGZlt{}")
                    '>' -> append("\\PYGZgt{}")
                    '#' -> append("\\PYGZsh{}")
                    '%' -> append("\\PYGZpc{}")
                    '$' -> append("\\PYGZdl{}")
                    '-' -> append("\\PYGZhy{}")
                    '\'' -> append("\\PYGZsq{}")
                    '"' -> append("\\PYGZdq{}")
                    '~' -> append("\\PYGZti{}")
                    else -> append(c)
                }
            }
        }

    private fun escapeLatex(text: String): String =
        buildString {
            for (c in text) {
                when (c) {
                    '\\' -> append("\\textbackslash{}")
                    '{' -> append("\\{")
                    '}' -> append("\\}")
                    '#' -> append("\\#")
                    '%' -> append("\\%")
                    '&' -> append("\\&")
                    '_' -> append("\\_")
                    '$' -> append("\\$")
                    '^' -> append("\\textasciicircum{}")
                    '~' -> append("\\textasciitilde{}")
                    '<' -> append("\\textless{}")
                    '>' -> append("\\textgreater{}")
                    '-' -> append("{-}")
                    '\'' -> append("\\textquotesingle{}")
                    '"' -> append("\\textquotedbl{}")
                    else -> append(c)
                }
            }
        }
}
