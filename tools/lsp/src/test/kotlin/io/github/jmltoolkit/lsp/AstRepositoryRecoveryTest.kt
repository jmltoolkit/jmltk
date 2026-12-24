/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ParseResult
import com.github.javaparser.ast.CompilationUnit
import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

class AstRepositoryRecoveryTest : TestUtilities() {
    // `documentSymbol` returns the file symbol with the types as children, so collect the whole tree.
    private fun names(uri: String): List<String> =
        docService.documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
            .mapNotNull { it.right }
            .flatMap { flatten(it) }

    private fun flatten(symbol: DocumentSymbol): List<String> =
        listOf(symbol.name) + symbol.children.orEmpty().flatMap { flatten(it) }

    @Test
    fun `a failed read for an unopened file does not poison later requests`(@TempDir dir: Path) {
        val target = dir.resolve("Later.java")
        val uri = target.toUri().toString()
        // no didOpen: the parse reads a missing file and must fail without pinning the URI
        docService.hover(HoverParams(TextDocumentIdentifier(uri), Position(0, 0))).get()
        target.toFile().writeText("class Later { int a; }")
        assertThat(names(uri)).contains("Later")
    }

    @Test
    fun `a completed failed parse in the in-flight map is not reused`(@TempDir dir: Path) {
        val target = dir.resolve("Later.java").also { it.toFile().writeText("class Later { int a; }") }
        val uri = Uri(target.toUri().toString())
        val repo = (docService as JmlTextDocumentService).repo
        val failed = CompletableFuture<ParseResult<CompilationUnit>>()
        failed.completeExceptionally(IOException("missing"))
        repo.inParsing[uri] = failed
        assertThat(repo.getParseResult(uri).get().isSuccessful).isTrue()
    }

    @Test
    fun `a package that does not match its directory still yields symbols`(@TempDir dir: Path) {
        val target = dir.resolve("Flat.java")
            .also { it.toFile().writeText("package a.b;\nclass Flat { int x; }\n") }
        assertThat(names(target.toUri().toString())).contains("Flat")
    }
}
