/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintRule
import io.github.jmltoolkit.lsp.actions.LspAction
import org.eclipse.lsp4j.ClientCapabilities
import org.eclipse.lsp4j.CodeLens
import org.eclipse.lsp4j.DocumentDiagnosticParams
import org.eclipse.lsp4j.ExecuteCommandParams
import org.eclipse.lsp4j.InitializeParams
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.eclipse.lsp4j.WorkspaceFolder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.ServiceLoader
import java.util.concurrent.CompletableFuture

class ProjectConfigWiringTest : TestUtilities() {
    private fun disableAllRules(dir: Path) {
        val ids = ServiceLoader.load(LintRule::class.java)
            .joinToString(",") { "\"${it.javaClass.name}\"" }
        dir.resolve("jmlproject.json").toFile().writeText("""{"disabledLinter":[$ids]}""")
    }

    private fun serverOn(dir: Path, withWorkspaceFolders: Boolean): JmlLanguageServer {
        val server = JmlLanguageServer()
        server.connect(RecordingClient())
        server.initialize(
            InitializeParams().apply {
                rootUri = dir.toUri().toString()
                if (withWorkspaceFolders) {
                    workspaceFolders = listOf(WorkspaceFolder(dir.toUri().toString(), "test"))
                }
                capabilities = ClientCapabilities()
            }
        ).get()
        return server
    }

    private fun assertNoLintDiagnostics(dir: Path, withWorkspaceFolders: Boolean) {
        Files.copy(File(workspace, "Errors.java").toPath(), dir.resolve("Errors.java"))
        disableAllRules(dir)
        val server = serverOn(dir, withWorkspaceFolders)
        try {
            val uri = dir.resolve("Errors.java").toUri().toString()

            val cu = server.jmlTextDocumentService.repo.getParseResult(Uri(uri)).get().result.get()
            // Control: the fixture does produce findings when no rule is disabled.
            assertThat(JmlLintingFacade(JmlLintingConfig()).lint(listOf(cu))).isNotEmpty()

            val report = server.jmlTextDocumentService
                .diagnostic(DocumentDiagnosticParams(TextDocumentIdentifier(uri))).get()
            assertThat(report.left.items).isEmpty()
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `all lint rules can be disabled through the project config`(@TempDir dir: Path) {
        assertNoLintDiagnostics(dir, withWorkspaceFolders = true)
    }

    @Test
    fun `rootUri alone supplies the workspace config`(@TempDir dir: Path) {
        assertNoLintDiagnostics(dir, withWorkspaceFolders = false)
    }

    @Test
    fun `a bare rootUri does not get a default config written`(@TempDir dir: Path) {
        serverOn(dir, withWorkspaceFolders = false)
        assertThat(Files.exists(dir.resolve("jmlproject.json"))).isFalse()
    }

    @Test
    fun `a declared workspace folder gets a default config`(@TempDir dir: Path) {
        serverOn(dir, withWorkspaceFolders = true)
        assertThat(Files.exists(dir.resolve("jmlproject.json"))).isTrue()
    }

    @Test
    fun `unknown commands and malformed arguments fail asynchronously`() {
        val unknown = languageServer.jmlWorkspaceService.executeCommand(
            ExecuteCommandParams("does.not.exist", emptyList())
        )
        assertThat(unknown.isCompletedExceptionally).isTrue()

        val noArgs = languageServer.jmlWorkspaceService.executeCommand(
            ExecuteCommandParams("jml.welldefinedness-check", emptyList())
        )
        assertThat(noArgs.isCompletedExceptionally).isTrue()

        val wrongType = languageServer.jmlWorkspaceService.executeCommand(
            ExecuteCommandParams("jml.welldefinedness-check", listOf(42, "not-a-range"))
        )
        assertThat(wrongType.isCompletedExceptionally).isTrue()

        val stubNoArgs = languageServer.jmlWorkspaceService.executeCommand(
            ExecuteCommandParams("io.github.jmltoolkit.lsp.actions.AddStubs", emptyList())
        )
        assertThat(stubNoArgs.isCompletedExceptionally).isTrue()
    }

    @Test
    fun `disabled code actions are filtered`() {
        val cu = JmlTestSupport.parse("class A { /*@ requires true; @*/ void m() {} }")
        val contract = cu.findAll(JmlContract::class.java).first()
        val actions = CodeActionCollector(testActions, disabled = setOf("jml.verify.liskov"))
            .collect("file:///A.java", contract)
        assertThat(actions.mapNotNull { it.left?.command }).doesNotContain("jml.verify.liskov")
    }

    @Test
    fun `disabled actions are not dispatched`() {
        val file = File(workspace, "Stack.java")
        val cu = languageServer.jmlTextDocumentService.repo
            .getParseResult(Uri(file.toUri)).get().result.get()
        val contract = cu.findAll(JmlContract::class.java).first()
        val client = RecordingClient()
        languageServer.client = client

        val result = languageServer.jmlWorkspaceService.executeCommand(
            ExecuteCommandParams("jml.verify.liskov", listOf(file.toUri, contract.asRange))
        ).get()

        assertThat(result).isEqualTo("Action jml.verify.liskov is disabled by jmlproject.json")
        assertThat(client.messages.map { it.message }).isEmpty()
    }

    @Test
    fun `disabled code lenses are filtered`() {
        val cu = JmlTestSupport.parse("class A { /*@ requires true; @*/ void m() {} }")
        val uri = "file:///A.java"

        val enabled = CodeLensCollector(uri, testActions)
        cu.accept(enabled, null)
        assertThat(enabled.result).isNotEmpty()

        val disabled = CodeLensCollector(uri, testActions, setOf("jml.verify.vcg"))
        cu.accept(disabled, null)
        assertThat(disabled.result).isEmpty()
    }

    @Test
    fun `a throwing code lens action does not drop the other lenses`() {
        val cu = JmlTestSupport.parse("class A { /*@ requires true; @*/ void m() {} }")
        val throwing = object : LspAction {
            override val id = "test.throwing"
            override val title = "Throwing"
            override fun createCodeLens(uri: String, node: Node): CodeLens? = error("broken action")
            override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> =
                CompletableFuture.completedFuture(null)
        }

        val collector = CodeLensCollector("file:///A.java", listOf(throwing) + testActions)
        cu.accept(collector, null)

        assertThat(collector.result.map { it.command.command }).contains("jml.verify.vcg")
    }
}
