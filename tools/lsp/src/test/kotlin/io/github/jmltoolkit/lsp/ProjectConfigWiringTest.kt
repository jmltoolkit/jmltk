/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.jml.clauses.JmlContract
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintRule
import org.eclipse.lsp4j.ClientCapabilities
import org.eclipse.lsp4j.DocumentDiagnosticParams
import org.eclipse.lsp4j.InitializeParams
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.eclipse.lsp4j.WorkspaceFolder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.ServiceLoader

class ProjectConfigWiringTest : TestUtilities() {
    @Test
    fun `all lint rules can be disabled through the project config`(@TempDir dir: Path) {
        val source = File(workspace, "Errors.java")
        Files.copy(source.toPath(), dir.resolve("Errors.java"))
        val ids = ServiceLoader.load(LintRule::class.java)
            .joinToString(",") { "\"${it.javaClass.name}\"" }
        dir.resolve("jmlproject.json").toFile().writeText("""{"disabledLinter":[$ids]}""")

        val server = JmlLanguageServer()
        server.connect(RecordingClient())
        server.initialize(
            InitializeParams().apply {
                rootUri = dir.toUri().toString()
                workspaceFolders = listOf(WorkspaceFolder(dir.toUri().toString(), "test"))
                capabilities = ClientCapabilities()
            }
        ).get()

        val uri = dir.resolve("Errors.java").toUri().toString()
        val cu = server.jmlTextDocumentService.repo.getParseResult(Uri(uri)).get().result.get()
        // Control: the fixture does produce findings when no rule is disabled.
        assertThat(JmlLintingFacade(JmlLintingConfig()).lint(listOf(cu))).isNotEmpty()

        val report = server.jmlTextDocumentService
            .diagnostic(DocumentDiagnosticParams(TextDocumentIdentifier(uri))).get()
        assertThat(report.left.items).isEmpty()
    }

    @Test
    fun `disabled code actions are filtered`() {
        val cu = JmlTestSupport.parse("class A { /*@ requires true; @*/ void m() {} }")
        val contract = cu.findAll(JmlContract::class.java).first()
        val actions = CodeActionCollector(testActions, disabled = setOf("jml.verify.liskov"))
            .collect("file:///A.java", contract)
        assertThat(actions.mapNotNull { it.left?.command }).doesNotContain("jml.verify.liskov")
    }
}
