/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.google.common.truth.Truth
import io.github.jmltoolkit.lsp.symbols.JmlCatchSymbols
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.services.LanguageClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

open class TestUtilities {
    internal val File.toUri: String
        get() = toPath().toUri().toString()

    /** Absolute path to the module's `workspace/` fixture directory. */
    val workspace: File = lspWorkspace()

    val languageServer = JmlLanguageServer().also {
        val params = InitializeParams()
        val workspaceFolder = WorkspaceFolder(workspace.toUri, "Test Bed")
        params.workspaceFolders = arrayListOf(workspaceFolder)
        params.rootUri = workspace.toUri
        params.rootPath = workspace.absolutePath

        params.capabilities = ClientCapabilities(
            WorkspaceClientCapabilities(),
            TextDocumentClientCapabilities().apply {
                documentSymbol = DocumentSymbolCapabilities().apply {
                    hierarchicalDocumentSymbolSupport = true
                }
                hover = HoverCapabilities().apply { contentFormat = listOf(MarkupKind.MARKDOWN) }
                declaration = DeclarationCapabilities().apply { linkSupport = true }
                completion = CompletionCapabilities().apply {
                    completionItem = CompletionItemCapabilities().apply { snippetSupport = true }
                }
            },
            WindowClientCapabilities(), false
        )

        it.connect(EmptyLanguageClient())
        it.initialize(params).get()
    }

    val docService = languageServer.textDocumentService

    /** Shuts down the server and its watcher service after every test. */
    @AfterEach
    fun shutDownLanguageServer() {
        runCatching { languageServer.shutdown().get(5, TimeUnit.SECONDS) }
    }

    class EmptyLanguageClient : LanguageClient {
        override fun telemetryEvent(`object`: Any?) {
        }

        override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams?) {
        }

        override fun showMessage(messageParams: MessageParams?) {
        }

        override fun showMessageRequest(requestParams: ShowMessageRequestParams?): CompletableFuture<MessageActionItem> =
            CompletableFuture.completedFuture(MessageActionItem("Test!"))

        override fun logMessage(messageParams: MessageParams?) {
        }
    }
}

/**
 * Direct tests for the JML {@code predicate} declaration support in the LSP:
 * document symbols.
 */
class PredicateSupportTests {
    private fun parse(source: String) = JavaParser(
        ParserConfiguration().setProcessJml(true)
    ).parse(source).result.orElseThrow()

    @Test
    fun predicateDocumentSymbol() {
        val cu = parse(
            """
            public class P {
                //@ instance predicate Pred(int i) = i > 0;
            }
            """.trimIndent()
        )
        val klass = cu.findAll(ClassOrInterfaceDeclaration::class.java).single()
        val symbols = klass.accept(JmlCatchSymbols(), null)!!
        // The class symbol carries the predicate as a child (as in the real LSP hierarchy).
        Truth.assertThat(symbols).hasSize(1)
        Truth.assertThat(symbols[0].name).isEqualTo("P")
        val predicateSymbols = symbols.flatMap { it.children }
        Truth.assertThat(predicateSymbols).hasSize(1)
        Truth.assertThat(predicateSymbols[0].name).isEqualTo("Pred")
        Truth.assertThat(predicateSymbols[0].kind).isEqualTo(SymbolKind.Method)
    }
}

/**
 * Document symbols against the committed `.symbols` fixtures.
 */
class DocumentSymbolTests : TestUtilities() {
    private fun testDocumentSymbols(javaFile: File, symbolsTruth: File) {
        val params = DocumentSymbolParams(TextDocumentIdentifier(javaFile.toUri))
        val result = docService.documentSymbol(params).get()
        val sb = toCsv(result.mapNotNull { it.right }, javaFile.name)
        // Normalize line endings: expected fixtures may be checked out with CRLF on Windows
        Truth.assertThat(sb.toString().replace("\r\n", "\n"))
            .isEqualTo(symbolsTruth.readText().replace("\r\n", "\n"))
    }

    @TestFactory
    fun documentSymbols(): List<DynamicTest> =
        workspace.walkTopDown().asSequence()
            .filter { File("$it.symbols").exists() }
            .filter { it.name.endsWith(".java") }
            .map { file ->
                DynamicTest.dynamicTest(file.name) {
                    testDocumentSymbols(file, File("$file.symbols"))
                }
            }
            .toList()

    private fun toCsv(
        result: List<DocumentSymbol>,
        file: String,
        sb: StringBuilder = StringBuilder(),
        depth: Int = 0,
    ): StringBuilder {
        for (right in result) {
            sb.append(">".repeat(depth))
                .append(" ")
                .append(right.name)
                .append("\t")
                .append(right.kind)
                .append("\t")
                .append(file)
                .append(":")
                .append(right.selectionRange.start.line + 1)
                .append(":")
                .append(right.selectionRange.start.character + 1)
                .append("\n")
            toCsv(right.children, file, sb, depth + 1)
        }
        return sb
    }
}
