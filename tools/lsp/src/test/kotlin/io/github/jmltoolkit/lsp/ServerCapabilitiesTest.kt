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

class ServerCapabilitiesTest {
    @Test
    fun `advertises only implemented capabilities`(@TempDir dir: Path) {
        val server = JmlLanguageServer()
        server.connect(TestUtilities.EmptyLanguageClient())
        try {
            val capabilities = server.initialize(
                InitializeParams().apply {
                    rootUri = dir.toUri().toString()
                    capabilities = ClientCapabilities()
                }
            ).get().capabilities

            assertThat(capabilities.foldingRangeProvider).isNull()
            assertThat(capabilities.workspaceSymbolProvider).isNull()
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `the KeY command is offered for java documents only`() {
        val service = JmlLanguageServer().jmlTextDocumentService
        assertThat(service.universalCommands(Uri("file:///A.java"))).hasSize(1)
        assertThat(service.universalCommands(Uri("file:///project.key"))).isEmpty()
    }

    @Test
    fun `document symbols degrade to SymbolInformation without hierarchical support`(@TempDir dir: Path) {
        val file = dir.resolve("A.java").also { it.toFile().writeText("class A { int x; }") }
        val server = JmlLanguageServer()
        server.connect(TestUtilities.EmptyLanguageClient())
        try {
            server.initialize(
                InitializeParams().apply {
                    rootUri = dir.toUri().toString()
                    capabilities = ClientCapabilities(
                        null,
                        TextDocumentClientCapabilities().apply {
                            documentSymbol = DocumentSymbolCapabilities().apply {
                                hierarchicalDocumentSymbolSupport = false
                            }
                        },
                        null,
                        null
                    )
                }
            ).get()
            val uri = file.toUri().toString()
            val symbols = server.jmlTextDocumentService
                .documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
            assertThat(symbols).isNotEmpty()
            assertThat(symbols.all { it.isLeft }).isTrue()
            assertThat(symbols.map { it.left.name }).contains("A")
            assertThat(symbols.first().left.location.uri).isEqualTo(uri)
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `hover markup uses plaintext when the client does not support markdown`(@TempDir dir: Path) {
        val server = JmlLanguageServer()
        server.connect(TestUtilities.EmptyLanguageClient())
        try {
            server.initialize(
                InitializeParams().apply {
                    rootUri = dir.toUri().toString()
                    capabilities = ClientCapabilities(
                        null,
                        TextDocumentClientCapabilities().apply {
                            hover = HoverCapabilities().apply { contentFormat = listOf(MarkupKind.PLAINTEXT) }
                        },
                        null,
                        null
                    )
                }
            ).get()
            val file = dir.resolve("A.java").also { it.toFile().writeText("class A { /*@ requires true; @*/ void m() {} }") }
            val hover = server.jmlTextDocumentService.hover(
                HoverParams(TextDocumentIdentifier(file.toUri().toString()), Position(0, 20))
            ).get()
            assertThat(hover).isNotNull()
            assertThat(hover!!.contents.right.kind).isEqualTo(MarkupKind.PLAINTEXT)
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `folding returns empty immediately for a missing file`(@TempDir dir: Path) {
        val server = JmlLanguageServer()
        server.connect(TestUtilities.EmptyLanguageClient())
        try {
            server.initialize(InitializeParams().apply { rootUri = dir.toUri().toString(); capabilities = ClientCapabilities() }).get()
            val missing = dir.resolve("Missing.java").toUri().toString()
            val folding = server.jmlTextDocumentService.foldingRange(
                FoldingRangeRequestParams(TextDocumentIdentifier(missing))
            ).get()
            assertThat(folding).isEmpty()
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `resolveCodeLens returns its input`() {
        val server = JmlLanguageServer()
        val lens = CodeLens()
        assertThat(server.jmlTextDocumentService.resolveCodeLens(lens).get()).isSameInstanceAs(lens)
    }
}
