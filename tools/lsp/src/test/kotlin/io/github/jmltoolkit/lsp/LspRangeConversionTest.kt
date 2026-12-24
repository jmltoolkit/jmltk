/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.TokenRange
import com.github.javaparser.ast.body.VariableDeclarator
import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.Optional

class LspRangeConversionTest : TestUtilities() {

    @Test
    fun `non-empty LSP range converts to inclusive JavaParser range`() {
        val converted = Range(Position(1, 2), Position(1, 5)).asRange
        assertThat(converted.begin).isEqualTo(com.github.javaparser.Position(2, 3))
        assertThat(converted.end).isEqualTo(com.github.javaparser.Position(2, 5))
    }

    @Test
    fun `multi-line LSP range decrements its exclusive end`() {
        val converted = Range(Position(0, 4), Position(1, 3)).asRange
        assertThat(converted.begin).isEqualTo(com.github.javaparser.Position(1, 5))
        assertThat(converted.end).isEqualTo(com.github.javaparser.Position(2, 3))
    }

    @Test
    fun `zero-width LSP range is a zero-width JavaParser point`() {
        val converted = Range(Position(2, 7), Position(2, 7)).asRange
        assertThat(converted.begin).isEqualTo(com.github.javaparser.Position(3, 8))
        assertThat(converted.end).isEqualTo(converted.begin)
    }

    @Test
    fun `missing ranges fall back to a valid zero position`() {
        assertThat(Optional.empty<TokenRange>().asRange)
            .isEqualTo(Range(Position(0, 0), Position(0, 0)))
        assertThat(Optional.empty<com.github.javaparser.Range>().asRange())
            .isEqualTo(Range(Position(0, 0), Position(0, 0)))
    }

    @Test
    fun `code action over a non-empty token selection finds action`(@TempDir dir: Path) {
        val source = """
            class A {
                int size;
                /*@ requires size > 0; @*/
                int getSize() { return 0; }
            }
        """.trimIndent()
        val uri = dir.resolve("A.java").toUri().toString()
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, source)))
        val line = source.lines()[2]
        val start = line.indexOf("size")
        val selected = Range(Position(2, start), Position(2, start + "size".length))

        val actions = docService.codeAction(
            CodeActionParams(TextDocumentIdentifier(uri), selected, CodeActionContext(emptyList(), null))
        ).get()

        assertThat(actions.mapNotNull { it.left?.title ?: it.right?.title })
            .contains("Add Quantification")
    }

    @Test
    fun `code action over a whole multi-line method selection finds actions inside it`(@TempDir dir: Path) {
        val source = """
            class A {
                int size;
                int getSize() {
                    //@ assert size > 0;
                    return 0;
                }
            }
        """.trimIndent()
        val uri = dir.resolve("B.java").toUri().toString()
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, source)))
        val lines = source.lines()
        val startLine = lines.indexOfFirst { it.contains("int getSize()") }
        val endLine = lines.indexOfFirst { it.trim() == "}" }
        val selected = Range(
            Position(startLine, lines[startLine].indexOf("int")),
            Position(endLine, lines[endLine].length)
        )

        val actions = docService.codeAction(
            CodeActionParams(TextDocumentIdentifier(uri), selected, CodeActionContext(emptyList(), null))
        ).get()

        val titles = actions.mapNotNull { it.left?.title ?: it.right?.title }
        assertThat(titles).contains("Add Quantification")
    }

    @Test
    fun `positions after non-BMP characters stay in UTF-16 columns`() {
        val code = "class A { String s = \"\uD83D\uDE00\"; int x; }"
        val cu = JmlTestSupport.parse(code)
        val x = cu.findAll(VariableDeclarator::class.java).first { it.nameAsString == "x" }
        val expectedStart = code.indexOf("x;")
        val range = x.name.asRange
        assertThat(range.start.character).isEqualTo(expectedStart)
        assertThat(range.end.character).isEqualTo(expectedStart + 1)
    }
}
