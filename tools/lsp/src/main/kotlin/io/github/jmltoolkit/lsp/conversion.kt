/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.JavaToken
import com.github.javaparser.TokenRange
import com.github.javaparser.ast.Node
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import java.util.*
import kotlin.jvm.optionals.getOrNull

// Conversions between LSP positions/ranges and JavaParser positions/ranges.
// LSP positions are 0-based and their `character` is a UTF-16 code-unit offset into the
// line (the same unit as a Java/Kotlin `String` index). JavaParser positions are 1-based
// and inclusive, and its JavaCC lexer also counts UTF-16 code units, so the line/column
// arithmetic below preserves non-BMP characters correctly. LSP ranges are end-exclusive
// while JavaParser ranges are end-inclusive.

/** The 0-based LSP position of this 1-based JavaParser [com.github.javaparser.Position]. */
val com.github.javaparser.Position.asPosition: Position
    get() = Position(line - 1, column - 1)

/** The LSP insertion point just after the character at this (inclusive)
 *  JavaParser *end* position, e.g. after the `0` of `x > 0`. */
val com.github.javaparser.Position.asAfterPosition: Position
    get() = Position(line - 1, column)

/**
 * The LSP range of this JavaParser [TokenRange], or a valid zero-width range at `(0, 0)`
 * when the token range/its positions are missing.
 */
val Optional<TokenRange>.asRange: Range
    get() {
        if (isPresent) {
            val r = get().toRange().getOrNull() ?: return zeroRange()
            return r.asRange
        }
        return zeroRange()
    }

/**
 * The LSP range of this JavaParser range optional, or a valid zero-width range at `(0, 0)`
 * when absent (never an invalid range with negative or null positions).
 */
fun Optional<com.github.javaparser.Range>.asRange(): Range =
    if (isPresent) {
        this.get().asRange
    } else {
        zeroRange()
    }

private fun zeroRange(): Range = Range(Position(0, 0), Position(0, 0))

/** The end-exclusive LSP range of this end-inclusive JavaParser range. */
val com.github.javaparser.Range.asRange: Range
    get() = Range(begin.asPosition, end.withColumn(end.column + 1).asPosition)

/** The LSP range of this node, or a valid zero-width range when the node has no range. */
val Node.asRange: Range
    get() = range.asRange()

/**
 * Converts an end-exclusive LSP range into an end-inclusive JavaParser range.
 *
 * For a non-empty selection the last selected character is at `end.character - 1`, whose
 * JavaParser column is `end.character` (the 1-based inclusive column of that character).
 * A zero-width LSP range becomes a zero-width JavaParser point at its start. A selection
 * ending at column 0 of a later line includes the end of the previous line, represented
 * as an unbounded column on that previous JavaParser line because the line length is not
 * known here.
 */
val Range.asRange: com.github.javaparser.Range
    get() {
        val begin = start.asPosition
        val end = when {
            start == end -> begin
            end.character > 0 -> com.github.javaparser.Position(end.line + 1, end.character)
            else -> com.github.javaparser.Position(end.line, Int.MAX_VALUE)
        }
        return com.github.javaparser.Range(begin, end)
    }

/** The 1-based JavaParser position of this non-null LSP position. */
val Position?.toPosition: com.github.javaparser.Position?
    get() = this?.asPosition

/** The 1-based JavaParser position of this 0-based LSP position. */
val Position.asPosition: com.github.javaparser.Position
    get() = com.github.javaparser.Position(this.line + 1, this.character + 1)

private val JavaToken.asStartPosition: Position?
    get() = this.range.getOrNull()?.asStartPosition

/** The 0-based LSP start position of this JavaParser range. */
val com.github.javaparser.Range.asStartPosition: Position
    get() = this.begin.asPosition

/** The 0-based end-exclusive LSP end position of this JavaParser range. */
val com.github.javaparser.Range.asEndPosition: Position
    get() = this.end.withColumn(this.end.column + 1).asPosition

/** The 0-based end-exclusive LSP end position of this token, if it has a range. */
val JavaToken.asEndPosition: Position?
    get() = this.range.getOrNull()?.asEndPosition

/** The end-exclusive LSP range of this token range, or `null` when absent. */
val TokenRange?.asRange: Range?
    get() = this?.let { Range(begin.asStartPosition, end.asEndPosition) }

/**
 * Converts a 0-based column counted in Unicode code points (as produced by ANTLR's
 * `CharStreams.fromString`/`charPositionInLine`) into the UTF-16 code-unit column required
 * by LSP, so non-BMP characters count as two columns.
 */
internal fun utf16Column(line: String, codePointColumn: Int): Int {
    if (codePointColumn <= 0) return 0
    var codePointIndex = 0
    var utf16Index = 0
    while (codePointIndex < codePointColumn && utf16Index < line.length) {
        val codePoint = line.codePointAt(utf16Index)
        utf16Index += Character.charCount(codePoint)
        codePointIndex++
    }
    return utf16Index.coerceAtMost(line.length)
}
