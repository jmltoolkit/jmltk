/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.ClientCapabilities
import org.eclipse.lsp4j.DeclarationCapabilities
import org.eclipse.lsp4j.DeclarationParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.TextDocumentClientCapabilities
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.eclipse.lsp4j.TextDocumentItem
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class DeclarationTests : TestUtilities() {
    private fun declarationSource(dir: Path): Pair<Path, String> {
        val folder = dir.resolve("with space")
        Files.createDirectories(folder)
        val file = folder.resolve("Decl.java")
        file.toFile().writeText("class Decl { int x; void m() { int y = x; } }")
        return file to file.toFile().readText()
    }

    private fun setDeclarationLinkSupport(enabled: Boolean) {
        languageServer.capabilities = ClientCapabilities(
            null,
            TextDocumentClientCapabilities().apply {
                declaration = DeclarationCapabilities().apply { linkSupport = enabled }
            },
            null,
            null
        )
    }

    @Test
    fun `declaration for a path with spaces uses an encoded URI and link support`(@TempDir dir: Path) {
        val (file, text) = declarationSource(dir)
        val uri = file.toUri().toString()
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, text)))
        setDeclarationLinkSupport(true)
        val position = Position(0, text.indexOf("= x") + 2)

        val result = docService.declaration(DeclarationParams(TextDocumentIdentifier(uri), position)).get()

        assertThat(result.right).isNotEmpty()
        val link = result.right.single()
        assertThat(link.targetUri).isEqualTo(uri)
        assertThat(link.targetUri).contains("%20")
    }

    @Test
    fun `declaration returns Location when the client has no link support`(@TempDir dir: Path) {
        val (file, text) = declarationSource(dir)
        val uri = file.toUri().toString()
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, text)))
        setDeclarationLinkSupport(false)
        val position = Position(0, text.indexOf("= x") + 2)

        val result = docService.declaration(DeclarationParams(TextDocumentIdentifier(uri), position)).get()

        assertThat(result.isLeft).isTrue()
        assertThat(result.left).isNotEmpty()
        assertThat(result.left.single().uri).isEqualTo(uri)
        assertThat(result.left.single().uri).contains("%20")
    }
}
