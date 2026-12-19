/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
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
class AddBehaviorKeyword : LspAction {
    override val title: String = "Add a behavior keyword"

    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> = CompletableFuture.completedFuture("")

    override fun isCallableForNode(node: Node): Boolean = (node is JmlContract)

    override fun createCodeAction(uri: String, node: Node): Either<Command, CodeAction>? {
        val contract = node as? JmlContract ?: return null
        val keyword = contract.behavior()?.value()
        // The action adds a behavior keyword, so it only makes sense while the
        // contract does not yet carry a concrete behavior keyword (an absent
        // behavior or JmlBehaviorKeyword.NONE means no keyword is present).
        if (keyword == null || keyword == JmlBehaviorKeyword.NONE) {
            return CodeAction(title)
                .also {
                    it.kind = kind
                    it.edit = WorkspaceEdit(
                        listOf(
                            TextDocumentEdit(
                                VersionedTextDocumentIdentifier(uri, null),
                                listOf(createEdit(contract).asRight())
                            ).asLeft()
                        )
                    )
                }
                .asRight()
        }
        return null
    }

    private fun createEdit(node: JmlContract): SnippetTextEdit {
        // after the last modifier (an inclusive end), else at the contract start
        val afterNode = node.modifiers().lastOrNull()?.end?.getOrNull()?.asAfterPosition
            ?: node.begin.get().asPosition

        return SnippetTextEdit(
            Range(afterNode, afterNode),
            StringValue(
                StringValueKind.SNIPPET,
                " \${1|" + JmlBehaviorKeyword.entries
                    .filter { it != JmlBehaviorKeyword.NONE }
                    .joinToString(",") { it.jmlSymbol() } + "|}"
            )
        )
    }
}
