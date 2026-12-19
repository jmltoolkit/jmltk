/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ResolutionTest : TestUtilities() {
    private fun file(dir: Path): TextDocumentIdentifier {
        val target = dir.resolve("A.java")
            .also { it.toFile().writeText("class A { void m() { missing.call(); } }") }
        return TextDocumentIdentifier(target.toUri().toString())
    }

    @Test
    fun `hover on an unresolved name returns the unresolved markdown`(@TempDir dir: Path) {
        val hover = docService.hover(HoverParams(file(dir), Position(0, 23))).get()
        assertThat(hover).isNotNull()
        assertThat(hover.contents.right.value).contains("unresolved")
    }

    @Test
    fun `declaration on an unresolved name returns no locations`(@TempDir dir: Path) {
        val result = docService.declaration(DeclarationParams(file(dir), Position(0, 23))).get()
        assertThat(result.left).isEmpty()
    }
}
