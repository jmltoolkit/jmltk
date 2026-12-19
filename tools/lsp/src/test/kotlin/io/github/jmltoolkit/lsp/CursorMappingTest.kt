/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import java.io.File

class CursorMappingTest : TestUtilities() {
    @Test
    fun `hover works on the first character of a JML keyword`() {
        val file = TextDocumentIdentifier(File(workspace, "Example.java").toUri)
        // line 12 (0-based 11) is `    requires req1 : true;`
        val hover = docService.hover(HoverParams(file, Position(11, 4))).get()
        assertThat(hover).isNotNull()
    }

    @Test
    fun `diagnostics cover the whole token with an exclusive end`() {
        val file = TextDocumentIdentifier(File(workspace, "Example.java").toUri)
        val report = docService.diagnostic(DocumentDiagnosticParams(file)).get()
        val item = report.left.items.firstOrNull { it.range.start == Position(11, 20) }
        assertThat(item).isNotNull()
        // line 11 is `    requires req1 : true;`; `true` spans characters 20..23
        assertThat(item!!.range.end).isEqualTo(Position(11, 24))
    }

    @Test
    fun `selection ranges cover every requested position`() {
        val cu = JmlTestSupport.parse("class A { }\n")
        val ranges = languageServer.jmlTextDocumentService.selectionRanges(cu, listOf(Position(100, 0)))
        assertThat(ranges).hasSize(1)
        assertThat(ranges[0].range.start).isEqualTo(Position(100, 0))
        assertThat(ranges[0].range.end).isEqualTo(Position(100, 0))
    }
}
