/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.NameExpr
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.asLeft
import io.github.jmltoolkit.lsp.asAfterPosition
import io.github.jmltoolkit.lsp.asPosition
import io.github.jmltoolkit.lsp.asRight
import io.github.jmltoolkit.utils.JMLUtils.findTopMostAncestorConsecutive
import io.github.jmltoolkit.utils.JMLUtils.isInJML
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import java.util.concurrent.CompletableFuture
import kotlin.jvm.optionals.getOrNull

/**
 *
 * @author Alexander Weigl
 * @version 1 (20.09.26)
 */
class AddQuantification : LspAction {
    override val title: String = "Add Quantification"

    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> = CompletableFuture.completedFuture("")

    override fun createCodeAction(uri: String, node: Node): Either<Command, CodeAction>? =
        createCodeAction(uri, node, snippetSupport = true)

    override fun createCodeAction(
        uri: String,
        node: Node,
        snippetSupport: Boolean
    ): Either<Command, CodeAction>? {
        if (node !is NameExpr || !node.isInJML()) {
            return null
        }
        // An unresolved name cannot be quantified; skip it instead of aborting the request.
        val type = runCatching { node.calculateResolvedType().describe() }.getOrNull() ?: return null
        val range = node.findTopMostAncestorConsecutive<Expression>() ?: return null
        val start = range.begin.getOrNull()?.asPosition ?: return null
        val end = range.end.getOrNull()?.asAfterPosition ?: return null
        val v = node.toString()
        val startRange = Range(start, start)
        val endRange = Range(end, end)
        val opening = "(\\forall $type $v;"
        val edits: List<Either<TextEdit, SnippetTextEdit>> =
            if (snippetSupport) {
                listOf(
                    SnippetTextEdit(startRange, StringValue(StringValueKind.SNIPPET, opening)).asRight(),
                    SnippetTextEdit(endRange, StringValue(StringValueKind.SNIPPET, ")")).asRight()
                )
            } else {
                listOf(
                    TextEdit(startRange, opening).asLeft(),
                    TextEdit(endRange, ")").asLeft()
                )
            }
        val x = TextDocumentEdit(
            VersionedTextDocumentIdentifier(uri, null),
            edits
        )
        return CodeAction(title)
            .also {
                it.kind = kind
                it.edit = WorkspaceEdit(listOf(x.asLeft()))
            }
            .asRight()
    }
}
