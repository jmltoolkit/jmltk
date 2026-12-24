/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.ArrayAccessExpr
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr.JmlDefaultBinder
import com.github.javaparser.ast.jml.expr.JmlQuantifiedVariable
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.asLeft
import io.github.jmltoolkit.lsp.asPosition
import io.github.jmltoolkit.lsp.asRight
import org.eclipse.lsp4j.CodeAction
import org.eclipse.lsp4j.Command
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.TextDocumentEdit
import org.eclipse.lsp4j.TextEdit
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier
import org.eclipse.lsp4j.WorkspaceEdit
import org.eclipse.lsp4j.jsonrpc.messages.Either
import java.util.concurrent.CompletableFuture
import kotlin.jvm.optionals.getOrNull

/**
 * Offers an "Add boundary" quick-fix on classic `\forall`/`\exists`
 * quantifiers (`(\forall int i; a[i] > 0)`), i.e. quantifiers whose binding
 * carries a declared integer range instead of an element/range domain.
 *
 * The fix is the classic guard insertion: for a quantifier with one variable `v`,
 * one expression `body` and an array access `array[v]` in `body`, it inserts
 * `0 <= v && v < array.length; ` before `body` — the same guard
 * [com.github.javaparser.jml.JmlQuantifierDesugarer] builds for range and array
 * domains. A quantifier without an array access, with an element domain
 * ([JmlQuantifiedVariable]), several variables/expressions, or an existing guard
 * yields no action.
 *
 * The edit is applied by the client, so [execute] is a no-op.
 *
 * @author Alexander Weigl
 */
class AddBoundary : LspAction {
    override val title: String = "Add boundary"

    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> =
        CompletableFuture.completedFuture("")

    // Callability is a pure function of the node class here: the collector
    // caches per-class which actions are callable (CodeActionCollector#actionTable),
    // while whether this particular quantifier needs a boundary is decided per node
    // in createCodeAction.
    override fun isCallableForNode(node: Node): Boolean = node is JmlQuantifiedExpr

    override fun createCodeAction(uri: String, node: Node): Either<Command, CodeAction>? {
        val quantified = node as? JmlQuantifiedExpr ?: return null
        if (quantified.binder != JmlDefaultBinder.FORALL && quantified.binder != JmlDefaultBinder.EXISTS) {
            return null
        }
        if (quantified.variables.size != 1 || quantified.expressions.size != 1) {
            return null
        }
        val variable = quantified.variables.first()
        if (variable is JmlQuantifiedVariable) {
            return null
        }
        val name = variable.nameAsString
        val body = quantified.expressions.first()
        val arrays = mutableListOf<String>()
        collectArrayAccesses(body, name, arrays)
        if (arrays.isEmpty()) {
            return null
        }
        val guards = arrays.distinct().joinToString(" && ") { array -> "$name < $array.length" }
        val guard = "0 <= $name && $guards; "
        val start = body.begin.getOrNull()?.asPosition ?: return null
        return CodeAction(title)
            .also {
                it.edit = WorkspaceEdit(
                    listOf(
                        TextDocumentEdit(
                            VersionedTextDocumentIdentifier(uri, null),
                            listOf(TextEdit(Range(start, start), guard).asLeft())
                        ).asLeft()
                    )
                )
            }
            .asRight()
    }

    /**
     * Collects arrays indexed by the bound [name] in [node], in source order, without
     * descending into nested quantifiers that shadow [name] with their own binder.
     */
    private fun collectArrayAccesses(node: Node, name: String, out: MutableList<String>) {
        if (node is JmlQuantifiedExpr && node.variables.any { it.nameAsString == name }) {
            return
        }
        if (node is ArrayAccessExpr && (node.index as? NameExpr)?.nameAsString == name ) {
            val array = node.name
            if (array is NameExpr || array is FieldAccessExpr) {
                out.add(array.toString())
            }
        }
        for (child in node.childNodes) {
            collectArrayAccesses(child, name, out)
        }
    }
}
