/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.Node
import io.github.jmltoolkit.lsp.actions.LspAction
import org.eclipse.lsp4j.CodeAction
import org.eclipse.lsp4j.Command
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.tinylog.kotlin.Logger
import java.util.*

/**
 * This visitor gathers actions, that can be executed on nodes within the given range.
 *
 * The collector is constructed from the server's single action registry and holds a
 * per-node-class table of the actions that are callable for that class. That table is only
 * safe while actions are stateless across `createCodeAction`/`createCodeLens` and `execute`:
 * the instance that answers a command is a different one than the instance that offered it.
 * State that has to survive the client round trip therefore travels in the command arguments
 * (`(uri: String, range: Range)`), and `execute` resolves the node from [AstRepository] again.
 *
 * @param actions the action registry, usually [JmlLanguageServer.actions]
 * @param disabled [LspAction.id] values that must not be offered
 */
class CodeActionCollector(
    private val actions: List<LspAction>,
    private val disabled: Set<String> = emptySet(),
    private val snippetSupport: Boolean = true,
) {
    private val enabledActions = actions.filterNot { it.id in disabled }

    private val actionTable = HashMap<Class<out Node>, List<LspAction>>(128)

    /**
     * Collects actions for [node] (usually the compilation unit). When [range] is given,
     * only candidate nodes whose source range overlaps that requested selection are
     * considered, so a selection never offers actions for unrelated sibling nodes.
     */
    fun collect(uri: String, node: Node?, range: Range? = null): List<Either<Command, CodeAction>> {
        if (node == null) {
            return emptyList()
        }
        val requested = range?.asRange
        val result: MutableList<Either<Command, CodeAction>> = arrayListOf()
        node.walk { candidate ->
            if (requested == null || candidate.range.orElse(null)?.overlapsWith(requested) == true) {
                result += createCodeAction(uri, candidate)
            }
        }
        return result
    }

    fun createCodeAction(uri: String, node: Node): List<Either<Command, CodeAction>> =
        createCodeAction(uri, node, snippetSupport)

    fun createCodeAction(
        uri: String,
        node: Node,
        snippetSupport: Boolean
    ): List<Either<Command, CodeAction>> {
        val actions = actionTable.computeIfAbsent(node.javaClass) {
            enabledActions.filter { action ->
                try {
                    action.isCallableForNode(node)
                } catch (e: Exception) {
                    Logger.error(e)
                    Logger.error(
                        "isCallableForNode failed for action '{}' on node {}",
                        action.id, node.range.orElse(null)
                    )
                    false
                }
            }.toList()
        }
        return actions.mapNotNull { action ->
            try {
                action.createCodeAction(uri, node, snippetSupport)
            } catch (e: Exception) {
                Logger.error(e)
                Logger.error(
                    "Failed to create code action '{}' on node {}",
                    action.id, node.range.orElse(null)
                )
                null
            }
        }
    }
}
