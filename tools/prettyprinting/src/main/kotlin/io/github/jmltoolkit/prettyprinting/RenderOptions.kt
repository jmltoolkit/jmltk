/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

/** Output formats supported by [PrettyPrintingFacade], selected by `--format`. */
enum class OutputFormat { TEXT, ANSI, HTML, LATEX }

/**
 * Options for rendering one or more inputs through [PrettyPrintingFacade].
 *
 * ```kotlin
 * RenderOptions(prettyPrint = true, format = OutputFormat.HTML, width = 100)
 * ```
 */
data class RenderOptions(
    val prettyPrint: Boolean = false,
    val format: OutputFormat = OutputFormat.TEXT,
    val language: Language = Language.JAVA,
    val snippet: SnippetKind = SnippetKind.AUTO,
    val width: Int = 100,
    val style: String? = null,
    val latexRaw: Boolean = false,
    val htmlFull: Boolean = false,
    val css: String? = null,
    val color: Boolean = true,
)

/** Thrown when input cannot be parsed or pretty-printed. */
class PrettyPrintingException(message: String) : RuntimeException(message)
