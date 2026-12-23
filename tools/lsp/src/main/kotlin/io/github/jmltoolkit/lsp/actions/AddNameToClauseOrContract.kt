/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.clauses.JmlClause
import com.github.javaparser.ast.jml.clauses.JmlContract
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.asLeft
import io.github.jmltoolkit.lsp.asAfterPosition
import io.github.jmltoolkit.lsp.asPosition
import io.github.jmltoolkit.lsp.asRight
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import java.util.concurrent.CompletableFuture
import kotlin.jvm.optionals.getOrNull

/**
 *
 * @author Alexander Weigl
 * @version 1 (20.09.26)
 */
class AddNameToClauseOrContract : LspAction {
    override val title: String = "Add a name to clause or contract"

    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> = CompletableFuture.completedFuture("")

    override fun isCallableForNode(node: Node): Boolean =
        (node is JmlContract || node is JmlClause || node is JmlClassExprDeclaration)

    fun hasName(node: Node): Boolean =
        when (node) {
            is JmlContract -> node.name.isPresent
            is JmlClause -> node.name.isPresent
            is JmlClassExprDeclaration -> node.name.isPresent
            else -> false
        }

    override fun createCodeAction(uri: String, node: Node): Either<Command, CodeAction>? =
        createCodeAction(uri, node, snippetSupport = true)

    override fun createCodeAction(
        uri: String,
        node: Node,
        snippetSupport: Boolean
    ): Either<Command, CodeAction>? {
        if (isCallableForNode(node) && !hasName(node)) {
            val afterNode = insertionPoint(node) ?: return null
            val range = Range(afterNode, afterNode)
            val edit: Either<TextEdit, SnippetTextEdit> =
                if (snippetSupport) {
                    SnippetTextEdit(
                        range,
                        StringValue(StringValueKind.SNIPPET, " \${1:name}:")
                    ).asRight()
                } else {
                    TextEdit(range, " name:").asLeft()
                }
            return CodeAction(title)
                .also {
                    it.kind = kind
                    val documentEdit = TextDocumentEdit(
                        VersionedTextDocumentIdentifier(uri, null),
                        listOf(edit)
                    )
                    it.edit = WorkspaceEdit(listOf(documentEdit.asLeft()))
                }
                .asRight()
        }
        return null
    }

    // just after the keyword (an inclusive end); a contract without modifiers or
    // behavior keyword gets the name at its start
    private fun insertionPoint(node: Node): Position? = when (node) {
        is JmlContract ->
            listOfNotNull(
                node.modifiers().lastOrNull()?.end?.getOrNull(),
                node.behavior()?.end?.getOrNull()
            ).lastOrNull()?.asAfterPosition ?: node.begin.getOrNull()?.asPosition

        is JmlClause -> node.kind.end.getOrNull()?.asAfterPosition

        is JmlClassExprDeclaration -> node.kind.end.getOrNull()?.asAfterPosition

        else -> null
    }
}
