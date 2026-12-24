/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.Problem
import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class FileDiagnosticTests : TestUtilities() {

    private fun waitUntil(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!condition()) {
            if (System.nanoTime() > deadline) error("condition not met within ${timeoutMillis}ms")
            Thread.sleep(10)
        }
    }

    @Test
    fun `pushed parse diagnostics are versioned and cleared when the buffer is fixed`(@TempDir dir: Path) {
        val client = RecordingClient()
        languageServer.client = client
        val uri = dir.resolve("Broken.java").toUri().toString()
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, "class Broken { void m( }"))
        )
        waitUntil { client.diagnostics.any { it.uri == uri && it.diagnostics.isNotEmpty() } }
        val failure = client.diagnostics.last { it.uri == uri && it.diagnostics.isNotEmpty() }
        assertThat(failure.version).isEqualTo(1)
        assertThat(failure.diagnostics.first().range.start.line).isAtLeast(0)
        assertThat(failure.diagnostics.first().range.end.character).isAtLeast(0)

        docService.didChange(
            DidChangeTextDocumentParams(
                VersionedTextDocumentIdentifier(uri, 2),
                listOf(TextDocumentContentChangeEvent().apply { text = "class Fixed { void m() {} }" })
            )
        )
        waitUntil { client.diagnostics.any { it.uri == uri && it.version == 2 && it.diagnostics.isEmpty() } }
        assertThat(client.diagnostics.last { it.uri == uri }.diagnostics).isEmpty()
        assertThat(docService.diagnostic(DocumentDiagnosticParams(TextDocumentIdentifier(uri))).get().left.items)
            .isEmpty()
    }

    @Test
    fun `cache hit republishes diagnostics with the new document version`(@TempDir dir: Path) {
        val client = RecordingClient()
        languageServer.client = client
        val uri = dir.resolve("Same.java").toUri().toString()
        val fixed = "class Same { void m() {} }"
        val broken = "class Same { void m( }"
        // Warm the solver/cache with a successful parse of the same directory first.
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, fixed)))
        waitUntil { client.diagnostics.any { it.uri == uri && it.version == 1 && it.diagnostics.isEmpty() } }
        docService.didChange(
            DidChangeTextDocumentParams(
                VersionedTextDocumentIdentifier(uri, 2),
                listOf(TextDocumentContentChangeEvent().apply { text = broken })
            )
        )
        waitUntil { client.diagnostics.any { it.uri == uri && it.version == 2 && it.diagnostics.isNotEmpty() } }

        // The text is unchanged, so the parse hits the cache; the diagnostics must still be
        // republished for the new document version.
        docService.didChange(
            DidChangeTextDocumentParams(
                VersionedTextDocumentIdentifier(uri, 3),
                listOf(TextDocumentContentChangeEvent().apply { text = broken })
            )
        )

        waitUntil { client.diagnostics.any { it.uri == uri && it.version == 3 && it.diagnostics.isNotEmpty() } }
        val republished = client.diagnostics.last { it.uri == uri && it.version == 3 }
        assertThat(republished.diagnostics).isNotEmpty()
    }

    @Test
    fun `closing a document clears its pushed diagnostics`(@TempDir dir: Path) {
        val client = RecordingClient()
        languageServer.client = client
        val uri = dir.resolve("Closed.java").toUri().toString()
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, "class Closed { void m( }"))
        )
        waitUntil { client.diagnostics.any { it.uri == uri && it.diagnostics.isNotEmpty() } }

        docService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(uri)))

        waitUntil { client.diagnostics.any { it.uri == uri && it.diagnostics.isEmpty() } }
        assertThat(client.diagnostics.last { it.uri == uri }.diagnostics).isEmpty()
    }

    @Test
    fun `parse problem without a location uses a valid zero range`() {
        val diagnostic = parseProblemDiagnostic(Problem("broken", null, null))
        assertThat(diagnostic.range).isEqualTo(Range(Position(0, 0), Position(0, 0)))
        assertThat(diagnostic.severity).isEqualTo(DiagnosticSeverity.Error)
    }

    @Test
    fun `lint diagnostic keeps its warning severity`(@TempDir dir: Path) {
        val uri = dir.resolve("Warning.java").toUri().toString()
        val source = """
            class Warning {
                /*@ signals (RuntimeException e) \exception != null; @*/
                void m() {}
            }
        """.trimIndent()
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, source)))

        val items = docService.diagnostic(DocumentDiagnosticParams(TextDocumentIdentifier(uri))).get().left.items

        val warning = items.firstOrNull { it.message?.left?.contains("identifier") == true }
        assertThat(warning).isNotNull()
        assertThat(warning!!.severity).isEqualTo(DiagnosticSeverity.Warning)
        assertThat(warning.range.start.line).isAtLeast(0)
    }

    @Test
    fun `workspace fixture diagnostics can be pulled`() {
        val file = TextDocumentIdentifier(File(workspace, "Errors.java").toUri)
        val items = docService.diagnostic(DocumentDiagnosticParams(file)).get().left.items
        assertThat(items).isNotEmpty()
        assertThat(items.map { it.severity }).doesNotContain(null)
    }
}
