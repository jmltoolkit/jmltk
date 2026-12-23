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
import kotlin.io.path.readText

class AstRepositoryContentTest : TestUtilities() {
    // `documentSymbol` returns the file symbol with the types as children, so collect the whole tree.
    private fun names(uri: String): List<String> =
        docService.documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
            .mapNotNull { it.right }
            .flatMap { flatten(it) }

    private fun flatten(symbol: DocumentSymbol): List<String> =
        listOf(symbol.name) + symbol.children.orEmpty().flatMap { flatten(it) }

    @Test
    fun `didOpen analyses a buffer whose file is not on disk`(@TempDir dir: Path) {
        val uri = dir.resolve("New.java").toUri().toString()
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, "class New { int size; }"))
        )
        assertThat(names(uri)).contains("New")
    }

    @Test
    fun `didChange replaces the analysed text`(@TempDir dir: Path) {
        val uri = dir.resolve("A.java").toUri().toString()
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, "class Before { int a; }"))
        )
        docService.didChange(
            DidChangeTextDocumentParams(
                VersionedTextDocumentIdentifier(uri, 2),
                listOf(TextDocumentContentChangeEvent().apply { text = "class After { int b; }" })
            )
        )
        assertThat(names(uri)).contains("After")
        assertThat(names(uri)).doesNotContain("Before")
    }

    /** Opens [name] with [languageId] and a syntax error; true once parse diagnostics arrive. */
    private fun parsedOnOpen(dir: Path, name: String, languageId: String): Boolean {
        val client = RecordingClient()
        languageServer.client = client
        val uri = dir.resolve(name).toUri().toString()
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, languageId, 1, "class Broken {")))
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            if (client.diagnostics.any { it.uri == uri && it.diagnostics.isNotEmpty() }) return true
            Thread.sleep(50)
        }
        return false
    }

    @Test
    fun `didOpen parses a jml spec file`(@TempDir dir: Path) {
        assertThat(parsedOnOpen(dir, "Broken.jml", "jml")).isTrue()
    }

    @Test
    fun `didOpen parses a java file whose languageId is empty`(@TempDir dir: Path) {
        // `nvim -u NONE` detects no filetype and sends ""
        assertThat(parsedOnOpen(dir, "Broken.java", "")).isTrue()
    }

    @Test
    fun `didOpen parses an uppercase java extension whose languageId is empty`(@TempDir dir: Path) {
        assertThat(parsedOnOpen(dir, "Broken.JAVA", "")).isTrue()
    }

    @Test
    fun `didOpen of a key file is not parsed as Java`(@TempDir dir: Path) {
        val file = dir.resolve("project.key").also { it.toFile().writeText("\\sorts { Nat; }") }
        val client = RecordingClient()
        languageServer.client = client
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(file.toUri().toString(), "key", 1, file.readText()))
        )
        assertThat(client.diagnostics).isEmpty()
    }

    @Test
    fun `invalidate forgets an in-flight parse without cancelling it`() {
        val uri = Uri("file:///InFlight.java")
        val inFlight = java.util.concurrent.CompletableFuture<com.github.javaparser.ParseResult<com.github.javaparser.ast.CompilationUnit>>()
        val repo = languageServer.jmlTextDocumentService.repo
        repo.inParsing[uri] = inFlight

        repo.invalidate(uri)

        assertThat(repo.inParsing).doesNotContainKey(uri)
        // A request that joined the parse must still receive its result.
        assertThat(inFlight.isCancelled).isFalse()
    }
}
