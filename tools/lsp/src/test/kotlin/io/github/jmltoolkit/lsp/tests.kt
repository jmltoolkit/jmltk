/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth
import io.github.jmltoolkit.lsp.hover.JmlDocumentationIndex
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.services.LanguageClient
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File
import java.util.concurrent.CompletableFuture
import kotlin.test.assertTrue

open class TestUtilities {
    internal val File.toUri: String
        get() = toPath().toUri().toString()

    val workspace = File("workspace")
    val languageServer = JmlLanguageServer().also {
        val params = InitializeParams()
        val workspaceFolder = WorkspaceFolder(workspace.toUri, "Test Bed")
        params.workspaceFolders = arrayListOf(workspaceFolder)
        params.rootUri = workspace.toUri
        params.rootPath = workspace.absolutePath.toString()

        params.capabilities = ClientCapabilities(
            WorkspaceClientCapabilities(),
            TextDocumentClientCapabilities(),
            WindowClientCapabilities(), false
        )

        it.connect(EmptyLanguageClient())
        it.initialize(params).get()
    }

    val docService = languageServer.textDocumentService

    class EmptyLanguageClient : LanguageClient {
        override fun telemetryEvent(`object`: Any?) {
        }

        override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams?) {
        }

        override fun showMessage(messageParams: MessageParams?) {
        }

        override fun showMessageRequest(requestParams: ShowMessageRequestParams?): CompletableFuture<MessageActionItem> =
            CompletableFuture.completedFuture(MessageActionItem("Test!"))

        override fun logMessage(message: MessageParams?) {
        }
    }
}

class HoverTest : TestUtilities() {
    @Test
    fun docIndex() {
        val idx = JmlDocumentationIndex()
        val mbtext = idx.get("model_behavior")
        val btext = idx.get("behavior")
        Truth.assertThat(mbtext).isEqualTo(btext)
    }

    @Test
    fun test1() {
        val file = TextDocumentIdentifier(File(workspace, "Example.java").toUri)
        val params = HoverParams(file, Position(12, 10)) // requires
        val resp = docService.hover(params).get()
        println(resp.range)
        println(resp.contents.right.value)
    }
}

class CodeActionTests : TestUtilities() {
    @Test
    @Disabled
    fun test1() {
        val file = TextDocumentIdentifier(File(workspace, "Example.java").toUri)
        val params = CodeActionParams(
            file, Range(Position(6, 35), Position(6, 35)),
            CodeActionContext(listOf(), null)
        )
        val resp = docService.codeAction(params).get()
        println(resp)
        with(Truth.assertThat(resp)) {
            isNotNull()
            isNotEmpty()
        }
    }
}

class FileDiagnosticTests : TestUtilities() {
    @Test
    fun test1() {
        val file = TextDocumentIdentifier(File(workspace, "Errors.java").toUri)
        val params = DocumentDiagnosticParams(file)
        val resp = docService.diagnostic(params).get()
        resp.left.items.forEach {
            println(it.message)
        }
    }
}

class DeclarationTests : TestUtilities() {
    @Test
    fun test1() {
        val file = TextDocumentIdentifier(File(workspace, "Declarations.java").toUri)
        val variableInClause = DeclarationParams(file, Position(5, 16))
        val variableInAssert = DeclarationParams(file, Position(10, 18))
        val forall = DeclarationParams(file, Position(7, 16))

        val result0 = docService.declaration(forall).get()
        println(result0)

        // val result1 = docService.declaration(variableInClause).get()
        // val result2 = docService.declaration(variableInAssert).get()
    }
}

/**
 *
 * @author Alexander Weigl
 * @version 1 (20.07.22)
 */
class DocumentSymbolTests : TestUtilities() {
    private fun testDocumentSymbols(javaFile: File, symbolsTruth: File) {
        val params = DocumentSymbolParams(TextDocumentIdentifier(javaFile.toUri))
        val result = docService.documentSymbol(params).get()
        val sb = toCsv(result.map { it.right }, javaFile.name)
        // Normalize line endings: expected fixtures may be checked out with CRLF on Windows
        Truth.assertThat(sb.toString().replace("\r\n", "\n"))
            .isEqualTo(symbolsTruth.readText().replace("\r\n", "\n"))
    }

    @TestFactory
    fun documentSymbols(): List<DynamicTest> {
        println(workspace.absoluteFile)

        return workspace.absoluteFile.walkTopDown().asSequence()
            .filter {
                File("$it.symbols").exists()
            }
            .filter { it.name.endsWith(".java") }
            .map { file ->
                DynamicTest.dynamicTest(file.name) {
                    testDocumentSymbols(file, File("$file.symbols"))
                }
            }
            .toList()
    }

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
