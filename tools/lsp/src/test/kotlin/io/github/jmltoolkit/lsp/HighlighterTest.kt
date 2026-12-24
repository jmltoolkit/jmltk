/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.highlighting.JmlDocumentHighlighter
import io.github.jmltoolkit.lsp.highlighting.KeyDocumentHighlighter
import io.github.jmltoolkit.lsp.highlighting.SupportedTokenTypes
import org.eclipse.lsp4j.SemanticTokens
import org.eclipse.lsp4j.SemanticTokensParams
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class HighlighterTest : TestUtilities() {
    data class Entry(
        val line: Int,
        val column: Int,
        val len: Int,
        val type: Int,
        val modifiers: Int
    )

    private fun decode(tokens: SemanticTokens): List<Entry> {
        assertThat(tokens.data.size % 5).isEqualTo(0)
        val result = mutableListOf<Entry>()
        var line = 0
        var column = 0
        for (i in 0 until tokens.data.size / 5) {
            val deltaLine = tokens.data[5 * i]
            val deltaStart = tokens.data[5 * i + 1]
            val len = tokens.data[5 * i + 2]
            val type = tokens.data[5 * i + 3]
            val modifiers = tokens.data[5 * i + 4]
            line += deltaLine
            column = if (deltaLine == 0) column + deltaStart else deltaStart
            result.add(Entry(line, column, len, type, modifiers))
        }
        return result
    }

    private fun assertTokensFitLines(tokens: SemanticTokens, text: String) {
        val lines = text.split("\n").map { it.removeSuffix("\r") }
        val entries = decode(tokens)
        assertThat(entries).isNotEmpty()
        for (entry in entries) {
            assertThat(entry.line).isAtLeast(0)
            assertThat(entry.line).isLessThan(lines.size)
            assertThat(entry.column).isAtLeast(0)
            assertThat(entry.len).isGreaterThan(0)
            assertThat(entry.column + entry.len).isAtMost(lines[entry.line].length)
        }
    }

    @Test
    fun `multi-line key comment is split into line-bounded tokens`() {
        val text = "/* first line\n   second line with \uD83D\uDE00\n   third */\n\\sorts {\n    Nat;\n}\n"
        val tokens = KeyDocumentHighlighter().analyzeToken(text)
        assertTokensFitLines(tokens, text)
        val commentLines = decode(tokens)
            .filter { it.type == SupportedTokenTypes.COMMENT.ordinal }
            .map { it.line }
            .toSet()
        assertThat(commentLines).containsAtLeast(0, 1, 2)
    }

    @Test
    fun `key tokens after non-BMP characters use UTF-16 columns`() {
        val text = "/* \uD83D\uDE00 */ \\sorts { Nat; }\n"
        val tokens = KeyDocumentHighlighter().analyzeToken(text)
        assertTokensFitLines(tokens, text)
        val sorts = decode(tokens).first { entry ->
            val line = text.split("\n")[entry.line]
            line.substring(entry.column, entry.column + entry.len) == "Nat"
        }
        val expected = text.lineSequence().first().indexOf("Nat")
        assertThat(sorts.column).isEqualTo(expected)
    }

    @Test
    fun `multi-line JML comment is split into line-bounded tokens`() {
        val text = """
            class A {
                /*@ requires true &&
                    true; @*/
            }
        """.trimIndent()
        val tokens = JmlDocumentHighlighter().analyzeToken(text)
        assertTokensFitLines(tokens, text)
    }

    @Test
    fun `literal token types distinguish string number and boolean`() {
        val text = "class A { /*@ ensures \"s\" != null && true && 1 == 1 && 'a' == 'a'; @*/ }"
        val tokens = JmlDocumentHighlighter().analyzeToken(text)
        val entries = decode(tokens)
        val lines = text.split("\n")
        fun typeOf(literal: String): Int {
            val entry = entries.first { e ->
                val line = lines[e.line]
                e.column + e.len <= line.length &&
                    line.substring(e.column, e.column + e.len) == literal
            }
            return entry.type
        }
        assertThat(typeOf("\"s\"")).isEqualTo(SupportedTokenTypes.STRING.ordinal)
        assertThat(typeOf("1")).isEqualTo(SupportedTokenTypes.NUMBER.ordinal)
        assertThat(typeOf("true")).isNotEqualTo(SupportedTokenTypes.NUMBER.ordinal)
        assertThat(typeOf("'a'")).isEqualTo(SupportedTokenTypes.STRING.ordinal)
    }

    @Test
    fun `missing file returns empty semantic tokens instead of failing`(@TempDir dir: Path) {
        val uri = dir.resolve("Missing.java").toUri().toString()
        val tokens = docService.semanticTokensFull(SemanticTokensParams(TextDocumentIdentifier(uri))).get()
        assertThat(tokens.data).isEmpty()
    }

    @Test
    fun `java semantic tokens from workspace fit their lines`() {
        val file = File(workspace, "Declarations.java")
        val res = docService.semanticTokensFull(
            SemanticTokensParams(TextDocumentIdentifier(file.toUri))
        ).get()
        assertTokensFitLines(res, file.readText())
    }
}
