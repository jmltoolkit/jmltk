/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

import com.google.googlejavaformat.CommentsHelper
import com.google.googlejavaformat.Input
import com.google.googlejavaformat.java.JavaCommentsHelper
import com.google.googlejavaformat.java.JavaFormatterOptions
import com.google.googlejavaformat.java.JmltkFormatterBridge

/**
 * Formats Java source with google-java-format while leaving JML comments intact. JML comments keep
 * their content and are re-indented when their enclosing code moves.
 *
 * ```kotlin
 * JmlFmt().pp("class A { //@ invariant x > 0;\n int x; }", width = 100)
 * ```
 */
class JmlFmt {
    fun pp(x: String, width: Int = 100): String =
        JmltkFormatterBridge.format(
            x,
            JmlCommentsHelper("\n", JavaFormatterOptions.defaultOptions()),
            width,
        )
}

/**
 * Matches the opening marker of classic and key-tagged line or block JML comments.
 * Mirrors the grammar's `("//"|"\*\/") ...` marker shape: a line or block comment
 * opener, zero or more signed identifier key groups, then `@`, including repeated/mixed
 * signs and Java (including `$` and non-ASCII) identifier characters.
 */
internal val JML_COMMENT_PREFIX =
    Regex("""^(?://|/\*)(?:[+-][\p{javaJavaIdentifierStart}\p{javaJavaIdentifierPart}]*)*@""")

/** Returns whether [text] starts with a JML comment marker, including key-tagged forms. */
internal fun isJmlComment(text: String): Boolean = JML_COMMENT_PREFIX.containsMatchIn(text)

/** Returns the matched JML comment opening marker of [text], or `null` for ordinary comments. */
internal fun jmlCommentPrefix(text: String): String? = JML_COMMENT_PREFIX.find(text)?.value

/**
 * A google-java-format [CommentsHelper] that preserves JML comments verbatim while re-indenting
 * multiline JML blocks to the column chosen by the formatter.
 *
 * ```kotlin
 * JmlCommentsHelper("\n", JavaFormatterOptions.defaultOptions())
 * ```
 */
class JmlCommentsHelper(
    private val lineSeparator: String,
    private val options: JavaFormatterOptions,
) : CommentsHelper {
    private val javaCommentsHelper = JavaCommentsHelper(lineSeparator, options)

    override fun rewrite(tok: Input.Tok, maxWidth: Int, column0: Int): String {
        val text = tok.originalText
        if (!tok.isComment || !isJmlComment(text)) {
            return javaCommentsHelper.rewrite(tok, maxWidth, column0)
        }
        if (!text.contains('\n') && !text.contains('\r')) return text
        val delta = column0 - tok.column
        if (delta == 0) return text
        val separator = if (text.contains("\r\n")) "\r\n" else lineSeparator
        return text.split(NEWLINE)
            .mapIndexed { index, line ->
                if (index == 0) line else shiftIndent(line, delta)
            }
            .joinToString(separator)
    }

    private fun shiftIndent(line: String, delta: Int): String {
        if (line.isEmpty()) return line
        if (delta >= 0) return " ".repeat(delta) + line
        var remove = 0
        while (remove < -delta && remove < line.length && (line[remove] == ' ' || line[remove] == '\t')) {
            remove++
        }
        return line.substring(remove)
    }

    private companion object {
        val NEWLINE = Regex("\\r?\\n")
    }
}
