/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.Position
import com.github.javaparser.Range

/**
 * Maps 1-based JavaParser positions (line/column) to 0-based character offsets in [content].
 *
 * The first character begins at line 1, column 1. Substrings use inclusive end positions, matching JavaParser
 * token ranges. Example:
 * ```kotlin
 * val index = LineColumnIndex("a\nbc")
 * index.substring(1, 1, 2, 2) // "a\nbc"
 * index.positionToOffset(2, 1) // 2
 * ```
 *
 * Invalid lines, columns or ranges raise [IllegalArgumentException].
 *
 * @author Alexander Weigl
 * @version 1 (18.10.22)
 */
class LineColumnIndex(private val content: String) {
    private val lineOffsets: IntArray =
        IntArray(1 + content.chars().filter { it: Int -> it == '\n'.code }.count().toInt())

    init {
        var cur = 1
        val chars = content.toCharArray()
        for (i in chars.indices) {
            if (chars[i] == '\n') lineOffsets[cur++] = i + 1
        }
    }

    fun substring(range: Range): String = substring(range.begin, range.end)

    private fun substring(begin: Position, end: Position): String = substring(begin.line, begin.column, end.line, end.column)

    fun substring(beginLine: Int, beginColumn: Int, endLine: Int, endColumn: Int): String {
        val a = positionToOffset(beginLine, beginColumn)
        val b = positionToOffset(endLine, endColumn)
        require(a <= b) {
            "Range begin ($beginLine, $beginColumn) is after end ($endLine, $endColumn)"
        }
        require(b < content.length) {
            "Range end ($endLine, $endColumn) is outside content of length ${content.length}"
        }
        return content.substring(a, b + 1)
    }

    fun positionToOffset(p: Position): Int = positionToOffset(p.line, p.column)

    fun positionToOffset(line: Int, column: Int): Int {
        require(line in 1..lineOffsets.size) {
            "Line $line is outside 1..${lineOffsets.size}"
        }
        require(column >= 1) { "Column $column must be at least 1" }
        val start = lineOffsets[line - 1]
        val endInclusive = if (line < lineOffsets.size) lineOffsets[line] - 1 else content.length
        val offset = start + column - 1
        require(offset <= endInclusive) {
            "Position ($line, $column) is outside the line (offset $offset, line ends at $endInclusive)"
        }
        return offset
    }
}
