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

/**
 * Requests the client makes while a document is broken or is a KeY file must answer with an empty
 * result, never with a JSON-RPC error and never by parsing a `.key` document as Java.
 */
class LspRequestRobustnessTest : TestUtilities() {
    private fun open(uri: String, text: String, languageId: String = "java") {
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, languageId, 1, text)))
    }

    @Test
    fun `code requests answer for a buffer that does not parse`(@TempDir dir: Path) {
        val uri = dir.resolve("Broken.java").toUri().toString()
        open(uri, "class Broken { void m( }")
        val params = DeclarationParams(TextDocumentIdentifier(uri), Position(0, 6))

        assertThat(docService.declaration(params).get().left).isEmpty()
        assertThat(docService.codeAction(codeActionParams(uri)).get()).isNotNull()
        assertThat(docService.foldingRange(foldingParams(uri)).get()).isEmpty()
        val ranges = docService.selectionRange(
            SelectionRangeParams(TextDocumentIdentifier(uri), listOf(Position(0, 6), Position(0, 10)))
        ).get()
        assertThat(ranges).hasSize(2)
    }

    @Test
    fun `key documents are not parsed as Java by the request entry points`(@TempDir dir: Path) {
        val client = RecordingClient()
        languageServer.client = client
        val keyFile = dir.resolve("unsaved.key")
        val uri = keyFile.toUri().toString()
        open(uri, "\\sorts {\n    Nat;\n}\n", languageId = "key")

        assertThat(docService.diagnostic(DocumentDiagnosticParams(TextDocumentIdentifier(uri))).get().left.items)
            .isEmpty()
        assertThat(
            docService.declaration(DeclarationParams(TextDocumentIdentifier(uri), Position(0, 3))).get().left
        ).isEmpty()
        assertThat(docService.codeLens(CodeLensParams(TextDocumentIdentifier(uri))).get()).isEmpty()
        assertThat(docService.codeAction(codeActionParams(uri)).get()).isEmpty()
        assertThat(client.diagnostics).isEmpty()
    }

    @Test
    fun `key document symbols come from the buffer of an unsaved file`(@TempDir dir: Path) {
        val uri = dir.resolve("unsaved.key").toUri().toString()
        open(uri, "\\sorts {\n    Nat;\n}\n", languageId = "key")

        val names = docService.documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
            .mapNotNull { it.right?.name }
        assertThat(names).contains("Sorts")
    }

    private fun codeActionParams(uri: String) =
        CodeActionParams(
            TextDocumentIdentifier(uri),
            Range(Position(0, 0), Position(0, 0)),
            CodeActionContext(listOf(), null)
        )

    private fun foldingParams(uri: String) =
        FoldingRangeRequestParams(TextDocumentIdentifier(uri))
}
