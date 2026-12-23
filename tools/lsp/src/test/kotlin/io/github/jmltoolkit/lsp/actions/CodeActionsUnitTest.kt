/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.JmlTestSupport
import io.github.jmltoolkit.lsp.asRange
import io.github.jmltoolkit.utils.JMLUtils.isInJML
import org.eclipse.lsp4j.InitializeParams
import org.eclipse.lsp4j.MessageActionItem
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.ShowMessageRequestParams
import org.eclipse.lsp4j.WorkspaceFolder
import org.eclipse.lsp4j.services.LanguageClient
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CompletableFuture

/** Minimal language client, mirroring [io.github.jmltoolkit.lsp.TestUtilities.EmptyLanguageClient]. */
private class StubLanguageClient : LanguageClient {
    override fun telemetryEvent(`object`: Any?) {}
    override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams?) {}
    override fun showMessage(messageParams: MessageParams?) {}
    override fun showMessageRequest(requestParams: ShowMessageRequestParams?): CompletableFuture<MessageActionItem> =
        CompletableFuture.completedFuture(MessageActionItem("Test!"))
    override fun logMessage(message: MessageParams?) {}
}

private fun initializedServer(rootUri: String): JmlLanguageServer =
    JmlLanguageServer().also {
        it.connect(StubLanguageClient())
        val params = InitializeParams().also { p ->
            p.rootUri = rootUri
            p.workspaceFolders = listOf(WorkspaceFolder(rootUri, "Test Bed"))
            p.rootPath = rootUri.removePrefix("file://")
            p.capabilities = org.eclipse.lsp4j.ClientCapabilities(
                org.eclipse.lsp4j.WorkspaceClientCapabilities(),
                org.eclipse.lsp4j.TextDocumentClientCapabilities(),
                org.eclipse.lsp4j.WindowClientCapabilities(),
                false
            )
        }
        it.initialize(params).get()
    }

private fun snippetTexts(edit: org.eclipse.lsp4j.WorkspaceEdit): List<String> =
    edit.documentChanges
        .mapNotNull { it.left }
        .flatMap { it.edits }
        .mapNotNull { it.left?.newText ?: it.right?.snippet?.value }

/** [source] with the (snippet) edits of [edit] applied, positions taken in the
 *  original text, as a client applies them. */
private fun applyEdits(source: String, edit: org.eclipse.lsp4j.WorkspaceEdit): String {
    val lines = source.split("\n")
    fun offset(p: org.eclipse.lsp4j.Position): Int = lines.take(p.line).sumOf { it.length + 1 } + p.character
    val edits = edit.documentChanges.mapNotNull { it.left }.flatMap { it.edits }.map { e ->
        val range = e.left?.range ?: e.right!!.range
        Triple(offset(range.start), offset(range.end), e.left?.newText ?: e.right!!.snippet.value)
    }
    var out = source
    for ((from, to, text) in edits.sortedByDescending { it.first }) out = out.substring(0, from) + text + out.substring(to)
    return out
}

/** The quick fixes insert *after* the last character of the node they extend:
 *  a JavaParser end position is inclusive. */
class QuickFixInsertionPointTest {
    private val source =
        """
        class A {
            int size;
            /*@ public normal_behavior
              @ requires size > 0; @*/
            int getSize() { return size; }
            /*@ public requires size > 1; @*/
            int other() { return size; }
        }
        """.trimIndent()

    @Test
    fun `quantification closes after the whole expression`() {
        val cu = JmlTestSupport.parse(source)
        val name = cu.findAll(NameExpr::class.java).first { it.nameAsString == "size" && it.isInJML() }
        val edit = AddQuantification().createCodeAction("file:///A.java", name)!!.right.edit
        assertThat(applyEdits(source, edit)).contains("requires (\\forall int size;size > 0);")
    }

    @Test
    fun `clause name goes after the keyword without a double space`() {
        val cu = JmlTestSupport.parse(source)
        val clause = cu.findAll(com.github.javaparser.ast.jml.clauses.JmlClause::class.java)
            .first { it.toString().contains("size > 0") }
        val edit = AddNameToClauseOrContract().createCodeAction("file:///A.java", clause)!!.right.edit
        assertThat(applyEdits(source, edit)).contains("requires \${1:name}: size > 0;")
    }

    @Test
    fun `unsupported snippets fall back to plain text edits`() {
        val cu = JmlTestSupport.parse(source)
        val clause = cu.findAll(com.github.javaparser.ast.jml.clauses.JmlClause::class.java)
            .first { it.toString().contains("size > 0") }
        val edit = AddNameToClauseOrContract().createCodeAction("file:///A.java", clause, snippetSupport = false)!!.right.edit
        val textEdits = edit.documentChanges.mapNotNull { it.left }.flatMap { it.edits }.map { it.left }
        assertThat(textEdits).hasSize(1)
        assertThat(textEdits.single()!!.newText).isEqualTo(" name:")
        assertThat(applyEdits(source, edit)).contains("requires name: size > 0;")
    }

    @Test
    fun `behavior keyword fallback is plain text with the default choice`() {
        val cu = JmlTestSupport.parse(source)
        val contract = cu.findAll(JmlContract::class.java).first { it.toString().contains("size > 1") }
        val edit = AddBehaviorKeyword().createCodeAction("file:///A.java", contract, snippetSupport = false)!!.right.edit
        val textEdits = edit.documentChanges.mapNotNull { it.left }.flatMap { it.edits }.map { it.left }
        assertThat(textEdits).hasSize(1)
        assertThat(textEdits.single()!!.newText).doesNotContain("$")
        assertThat(applyEdits(source, edit)).contains("public behavior requires")
    }

    @Test
    fun `quantification fallback is plain text`() {
        val cu = JmlTestSupport.parse(source)
        val name = cu.findAll(NameExpr::class.java).first { it.nameAsString == "size" && it.isInJML() }
        val edit = AddQuantification().createCodeAction("file:///A.java", name, snippetSupport = false)!!.right.edit
        val textEdits = edit.documentChanges.mapNotNull { it.left }.flatMap { it.edits }.map { it.left }
        assertThat(textEdits).hasSize(2)
        assertThat(textEdits.map { it!!.newText }).containsExactly("(\\forall int size;", ")")
    }

    @Test
    fun `behavior keyword goes after the last modifier`() {
        val cu = JmlTestSupport.parse(source)
        val contract = cu.findAll(JmlContract::class.java).first { it.toString().contains("size > 1") }
        val edit = AddBehaviorKeyword().createCodeAction("file:///A.java", contract)!!.right.edit
        assertThat(applyEdits(source, edit)).contains("/*@ public \${1|")
    }
}

class CodeActionServerSnippetAndRangeTest : io.github.jmltoolkit.lsp.TestUtilities() {
    private fun open(dir: Path, source: String): String {
        val uri = dir.resolve("A.java").toUri().toString()
        docService.didOpen(
            org.eclipse.lsp4j.DidOpenTextDocumentParams(
                org.eclipse.lsp4j.TextDocumentItem(uri, "java", 1, source)
            )
        )
        return uri
    }

    @Test
    fun `client without snippet support receives plain text edits`(@TempDir dir: Path) {
        val source = """
            class A {
                int size;
                /*@ requires size > 0; @*/
                int getSize() { return 0; }
            }
        """.trimIndent()
        val uri = open(dir, source)
        languageServer.capabilities = org.eclipse.lsp4j.ClientCapabilities(
            null,
            org.eclipse.lsp4j.TextDocumentClientCapabilities().apply {
                completion = org.eclipse.lsp4j.CompletionCapabilities().apply {
                    completionItem = org.eclipse.lsp4j.CompletionItemCapabilities().apply { snippetSupport = false }
                }
            },
            null,
            null
        )
        val line = source.lines()[2]
        val range = org.eclipse.lsp4j.Range(org.eclipse.lsp4j.Position(2, 0), org.eclipse.lsp4j.Position(2, line.length))
        val actions = docService.codeAction(
            org.eclipse.lsp4j.CodeActionParams(
                org.eclipse.lsp4j.TextDocumentIdentifier(uri), range,
                org.eclipse.lsp4j.CodeActionContext(emptyList(), null)
            )
        ).get()
        val addName = actions.first { (it.right?.title ?: it.left?.title) == "Add a name to clause or contract" }
        val edit = addName.right!!.edit
        val edits = edit.documentChanges.mapNotNull { it.left }.flatMap { it.edits }
        assertThat(edits).isNotEmpty()
        assertThat(edits.all { it.isLeft }).isTrue()
        assertThat(edits.first().left!!.newText).doesNotContain("$")
    }

    @Test
    fun `selection spanning sibling expressions only yields overlapping actions`(@TempDir dir: Path) {
        val source = """
            class A {
                int size;
                int count;
                //@ invariant size > 0 && count > 0;
            }
        """.trimIndent()
        val uri = open(dir, source)
        val line = source.lines()[3]
        val start = line.indexOf("&&")
        val end = line.indexOf(";")
        val range = org.eclipse.lsp4j.Range(org.eclipse.lsp4j.Position(3, start), org.eclipse.lsp4j.Position(3, end))
        val actions = docService.codeAction(
            org.eclipse.lsp4j.CodeActionParams(
                org.eclipse.lsp4j.TextDocumentIdentifier(uri), range,
                org.eclipse.lsp4j.CodeActionContext(emptyList(), null)
            )
        ).get()
        val quantifications = actions.filter { it.right?.title == "Add Quantification" }
        assertThat(quantifications).hasSize(1)
        val edit = quantifications.single().right!!.edit
        val newText = edit.documentChanges.single().left.edits.first().let {
            it.left?.newText ?: it.right?.snippet?.value
        }
        // the action belongs to the selected `count` expression, not to the earlier `size`
        assertThat(newText).contains("count")
    }
}

class AddBehaviorKeywordTest {

    private fun contract(source: String): JmlContract {
        val cu = JmlTestSupport.parse(source)
        return cu.findAll(JmlContract::class.java).first()
    }

    @Test
    fun `is callable only for contracts`() {
        val action = AddBehaviorKeyword()
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;
                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        assertThat(action.isCallableForNode(cu.findAll(JmlContract::class.java).first())).isTrue()
        assertThat(action.isCallableForNode(NameExpr("x"))).isFalse()
        assertThat(action.isCallableForNode(FieldDeclaration())).isFalse()
    }

    @Test
    fun `offers action for contract without behavior keyword`() {
        val contract = contract(
            """
            class A {
                /*@ requires size > 0; @*/
                int getSize() { return 0; }
                int size;
            }
            """.trimIndent()
        )
        assertThat(contract.behavior()).isNull()
        val action = AddBehaviorKeyword().createCodeAction("file:///A.java", contract)
        assertThat(action).isNotNull()
        assertThat(action!!.right.kind).isEqualTo(AddBehaviorKeyword().kind)
        val snippet = snippetTexts(action.right.edit).joinToString("")
        assertThat(snippet).contains("normal_behavior")
        assertThat(snippet).contains(JmlBehaviorKeyword.NORMAL.jmlSymbol())
    }

    @Test
    fun `does not offer action for contract that already has a behavior keyword`() {
        val contract = contract(
            """
            class A {
                /*@ model_behavior requires size > 0; @*/
                int getSize() { return 0; }
                int size;
            }
            """.trimIndent()
        )
        assertThat(contract.behavior()?.value).isEqualTo(JmlBehaviorKeyword.MODEL)
        assertThat(AddBehaviorKeyword().createCodeAction("file:///A.java", contract)).isNull()
    }
}

class AddNameToClauseOrContractTest {

    @Test
    fun `offers action for contract without a name`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                /*@ requires size > 0; @*/
                int getSize() { return 0; }
                int size;
            }
            """.trimIndent()
        )
        val contract = cu.findAll(JmlContract::class.java).first()
        assertThat(contract.name.isPresent).isFalse()
        val action = AddNameToClauseOrContract().createCodeAction("file:///A.java", contract)
        assertThat(action).isNotNull()
        val snippet = snippetTexts(action!!.right.edit).joinToString("")
        assertThat(snippet).contains("name")
    }

    @Test
    fun `does not offer action for a named contract`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                /*@ normal_behavior myName: requires size > 0; @*/
                int getSize() { return 0; }
                int size;
            }
            """.trimIndent()
        )
        val contract = cu.findAll(JmlContract::class.java).first()
        assertThat(contract.name.map { it.asString() }.orElse("")).isEqualTo("myName")
        assertThat(AddNameToClauseOrContract().createCodeAction("file:///A.java", contract)).isNull()
    }

    @Test
    fun `offers and withholds action for clauses depending on their name`() {
        val named = JmlTestSupport.parse(
            """
            class A {
                /*@ requires r1: size > 0; @*/
                int getSize() { return 0; }
                int size;
            }
            """.trimIndent()
        )
        val action = AddNameToClauseOrContract()
        val namedClause = named.findAll(com.github.javaparser.ast.jml.clauses.JmlClause::class.java).first()
        assertThat(namedClause.name.isPresent).isTrue()
        assertThat(action.createCodeAction("file:///A.java", namedClause)).isNull()

        val unnamed = JmlTestSupport.parse(
            """
            class A {
                /*@ requires size > 0; @*/
                int getSize() { return 0; }
                int size;
            }
            """.trimIndent()
        )
        val unnamedClause = unnamed.findAll(com.github.javaparser.ast.jml.clauses.JmlClause::class.java).first()
        assertThat(action.createCodeAction("file:///A.java", unnamedClause)).isNotNull()
    }

    @Test
    fun `offers action for class invariants and detects their names`() {
        val action = AddNameToClauseOrContract()
        val unnamed = JmlTestSupport.parse(
            """
            class A {
                //@ invariant size >= 0;
                int size;
            }
            """.trimIndent()
        )
        val unnamedInvariant = unnamed.findAll(JmlClassExprDeclaration::class.java).first()
        assertThat(action.createCodeAction("file:///A.java", unnamedInvariant)).isNotNull()

        // The parser currently drops the name of named class level declarations
        // (see the `//TODO weigl` in the JmlClassExpr grammar rule), so the parsed
        // node reports no name. Construct the node by hand to cover hasName().
        assertThat(action.hasName(unnamedInvariant)).isFalse()
        assertThat(action.hasName(JmlClassExprDeclaration().setName(SimpleName("inv1")))).isTrue()
        assertThat(action.hasName(NameExpr("x"))).isFalse()
    }

    @Test
    fun `not callable for unrelated nodes`() {
        assertThat(AddNameToClauseOrContract().isCallableForNode(NameExpr("x"))).isFalse()
        assertThat(AddNameToClauseOrContract().isCallableForNode(FieldDeclaration())).isFalse()
    }
}

class AddQuantificationTest {

    @Test
    fun `offers action for names inside JML clauses`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;
                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        val nameInJml = cu.findAll(NameExpr::class.java).first { it.nameAsString == "size" && it.isInJML() }
        val action = AddQuantification().createCodeAction("file:///A.java", nameInJml)
        assertThat(action).isNotNull()
        val snippets = snippetTexts(action!!.right.edit)
        // The action wraps the innermost JML expression into a universal quantifier.
        assertThat(snippets.joinToString(" ")).contains("\\forall")
        assertThat(snippets.joinToString(" ")).contains("int")
    }

    @Test
    fun `unresolved names yield no action instead of an error`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                /*@ requires missing > 0; @*/
                void m() {}
            }
            """.trimIndent()
        )
        val name = cu.findAll(NameExpr::class.java).first { it.nameAsString == "missing" }
        assertThat(AddQuantification().createCodeAction("file:///A.java", name)).isNull()
    }

    @Test
    fun `no action for names outside JML context`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        val nameInCode = cu.findAll(NameExpr::class.java).first { it.nameAsString == "size" }
        assertThat(AddQuantification().createCodeAction("file:///A.java", nameInCode)).isNull()
    }
}

class AddStubsTest {

    @Test
    fun `does not advertise code lens before it is implemented`() {
        val cu = JmlTestSupport.parse("public class A { }")
        val type = cu.types.first() as TypeDeclaration<*>
        val lens = AddStubs().createCodeLens("file:///A.java", type)
        assertThat(lens).isNull()
    }

    @Test
    fun `no code lens for non type declarations`() {
        val name = JmlTestSupport.parse("class A { int size; }").findAll(FieldDeclaration::class.java).first()
        assertThat(AddStubs().createCodeLens("file:///A.java", name)).isNull()
    }

    @Test
    fun `execute fails when no parameters are given`() {
        val future = AddStubs().execute(JmlLanguageServer(), null)
        assertThat(future.isCompletedExceptionally).isTrue()
    }
}

class GsonHelperTest {
    @Test
    fun `unwrap round trips a range`() {
        val range = Range(org.eclipse.lsp4j.Position(3, 7), org.eclipse.lsp4j.Position(3, 11))
        val unwrapped = GsonHelper.unwrap<Range>(range)
        assertThat(unwrapped).isEqualTo(range)
    }
}

class WellDefinednessCheckTest {

    @Test
    fun `is callable for JML clause and statement nodes`() {
        val action = WellDefinednessCheck()
        assertThat(
            action.isCallableForNode(
                JmlTestSupport.parse(
                    """
                    class A {
                        int size;
                        /*@ requires size > 0; @*/
                        int getSize() { return size; }
                    }
                    """.trimIndent()
                ).findAll(com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause::class.java).first()
            )
        ).isTrue()
        assertThat(action.isCallableForNode(NameExpr("x"))).isFalse()
        assertThat(action.isCallableForNode(FieldDeclaration())).isFalse()
    }

    @Test
    fun `does not advertise itself before it is implemented`() {
        val clause = JmlTestSupport.parse(
            """
            class A {
                int size;
                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        ).findAll(com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause::class.java).first()

        assertThat(WellDefinednessCheck().createCodeAction("file:///A.java", clause)).isNull()
    }

    @Test
    fun `execute fails when no parameters are given`() {
        val future = WellDefinednessCheck().execute(JmlLanguageServer(), null)
        assertThat(future.isCompletedExceptionally).isTrue()
    }
}

class VerifyAgainstParentTest {
    @Test
    fun `creates command carrying uri and range for contracts`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;
                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        val contract = cu.findAll(JmlContract::class.java).first()
        assertThat(VerifyAgainstParent().isCallableForNode(contract)).isTrue()
        val result = VerifyAgainstParent().createCodeAction("file:///A.java", contract)
        assertThat(result!!.left.command).isEqualTo("jml.verify.liskov")
        assertThat(result.left.arguments).containsExactly("file:///A.java", contract.asRange).inOrder()
    }

    @Test
    fun `no action for non contract nodes`() {
        val action = VerifyAgainstParent()
        assertThat(action.createCodeAction("file:///A.java", NameExpr("x"))).isNull()
        assertThat(action.isCallableForNode(NameExpr("x"))).isFalse()
    }

    @Test
    fun `executes without value`() {
        val result = VerifyAgainstParent().execute(JmlLanguageServer(), null).get()
        assertThat(result).isNull()
    }

    @Test
    fun `executes with value`() {
        val result = VerifyAgainstParent().execute(JmlLanguageServer(), listOf(42)).get()
        assertThat(result).isEqualTo("")
    }
}

class CreateKeyProjectFileTest {
    @Test
    fun `creates project file once`(@TempDir dir: Path) {
        val rootUri = dir.toUri().toString()
        val server = initializedServer(rootUri)
        val action = CreateKeyProjectFile()
        try {
            assertThat(action.execute(server, null).get()).isEqualTo("")
            assertThat(dir.resolve("project.key").toFile().exists()).isTrue()
            assertThat(action.execute(server, null).get()).isEqualTo("Project key already exists")
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `writes next to the selected document`(@TempDir first: Path, @TempDir second: Path) {
        val server = JmlLanguageServer()
        server.connect(StubLanguageClient())
        server.initialize(
            InitializeParams().apply {
                workspaceFolders = listOf(
                    WorkspaceFolder(first.toUri().toString(), "first"),
                    WorkspaceFolder(second.toUri().toString(), "second")
                )
                capabilities = org.eclipse.lsp4j.ClientCapabilities()
            }
        ).get()
        try {
            val doc = second.resolve("Doc.java")
            val result = CreateKeyProjectFile().execute(server, listOf(doc.toUri().toString())).get()
            assertThat(result).isEqualTo("")
            assertThat(Files.exists(second.resolve("project.key"))).isTrue()
            assertThat(Files.exists(first.resolve("project.key"))).isFalse()
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `reports io errors as failed futures`(@TempDir dir: Path) {
        val server = initializedServer(dir.toUri().toString())
        val readOnly = Files.createDirectory(dir.resolve("read-only"))
        try {
            Assumptions.assumeTrue(
                Files.getFileStore(readOnly).supportsFileAttributeView(PosixFileAttributeView::class.java),
                "POSIX file permissions required"
            )
            Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("r-xr-xr-x"))
            Assumptions.assumeFalse(Files.isWritable(readOnly), "directory is still writable (e.g. running as root)")
            val future = CreateKeyProjectFile().execute(server, listOf(readOnly.resolve("A.java").toUri().toString()))
            val failure = runCatching { future.get(5, java.util.concurrent.TimeUnit.SECONDS) }.exceptionOrNull()
            assertThat(failure).isNotNull()
        } finally {
            runCatching { Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("rwxr-xr-x")) }
            server.shutdown().get()
        }
    }
}

class LspActionDefaultsTest {
    private val action = object : LspAction {
        override val title: String = "defaults"
        override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> =
            CompletableFuture.completedFuture("")
    }

    @Test
    fun `default members behave as documented`() {
        assertThat(action.id).isEqualTo(action.javaClass.name)
        assertThat(action.kind).isNull()
        assertThat(action.isCallableForNode(NameExpr("x"))).isTrue()
        assertThat(action.command()).isEqualTo(org.eclipse.lsp4j.Command("defaults", action.id, null))
        assertThat(action.command(listOf("a"))).isEqualTo(org.eclipse.lsp4j.Command("defaults", action.id, listOf("a")))
    }

    @Test
    fun `default action and lens are absent`() {
        assertThat(action.createCodeAction("file:///A.java", NameExpr("x"))).isNull()
        assertThat(action.createCodeLens("file:///A.java", NameExpr("x"))).isNull()
    }
}
