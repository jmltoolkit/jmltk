/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.jml.clauses.JmlContract
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.Uri
import io.github.jmltoolkit.lsp.asLeft
import io.github.jmltoolkit.lsp.asRange
import org.eclipse.lsp4j.CodeAction
import org.eclipse.lsp4j.Command
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.MessageType
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.jsonrpc.messages.Either
import java.util.concurrent.CompletableFuture

/**
 * Offers "Verify against parent" (Liskov) on contracts.
 *
 * The action is stateless: the command carries the document uri and the contract range,
 * and [execute] re-resolves the contract from the document. The proof itself is not
 * implemented yet; a resolved contract is answered with a warning message.
 */
class VerifyAgainstParent : LspAction {
    override val id: String = "jml.verify.liskov"
    override val title: String = "Verify against parent"

    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> {
        if (value == null) return CompletableFuture.completedFuture(null)
        val uri = GsonHelper.stringArg(value.getOrNull(0)) ?: return CompletableFuture.completedFuture("")
        val range = value.getOrNull(1)?.let { runCatching { GsonHelper.unwrap<Range>(it) }.getOrNull() }
            ?: return CompletableFuture.completedFuture("")
        // compose on the parse future instead of blocking: `workspace/executeCommand`
        // runs on LSP4J's message-reader thread, and a cold-cache parse would stall
        // every other request (including `$/cancelRequest`) until it finished
        val parse = runCatching { server.jmlTextDocumentService.repo.getParseResult(Uri(uri)) }
            .getOrElse { return CompletableFuture.completedFuture("") }
        return parse.handle { result, error ->
            val contract = if (error != null) {
                null
            } else {
                result.result.orElse(null)
                    ?.findAll(JmlContract::class.java)
                    ?.firstOrNull { it.asRange == range }
            }
            contract?.let {
                server.client.showMessage(
                    MessageParams(MessageType.Warning, "Prove is not implemented yet.")
                )
            }
            ""
        }
    }

    override fun isCallableForNode(node: Node): Boolean = node is JmlContract

    override fun createCodeAction(
        uri: String,
        node: Node
    ): Either<Command, CodeAction>? =
        if (node is JmlContract) {
            command(listOf(uri, node.asRange)).asLeft()
        } else {
            null
        }
}
