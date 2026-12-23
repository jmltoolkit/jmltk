/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.hover.JmlDocumentationIndex
import org.eclipse.lsp4j.HoverParams
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.junit.jupiter.api.Test
import java.io.File

class HoverTest : TestUtilities() {
    @Test
    fun docIndex() {
        val idx = JmlDocumentationIndex()
        val mbtext = idx.get("model_behavior")
        val btext = idx.get("behavior")
        assertThat(mbtext).isEqualTo(btext)
    }

    @Test
    fun `final documentation entry at end of file is indexed`() {
        val idx = JmlDocumentationIndex()
        val real = idx.get("\\real")
        assertThat(real).isNotNull()
        assertThat(real).contains("real type")
        assertThat(idx.get("definitely-not-a-jml-keyword")).isNull()
    }

    @Test
    fun `hover on a keyword returns its documentation`() {
        val file = TextDocumentIdentifier(File(workspace, "Example.java").toUri)
        val hover = docService.hover(HoverParams(file, Position(11, 4))).get()
        assertThat(hover).isNotNull()
        assertThat(hover.contents.right.value).contains("requires")
    }
}
