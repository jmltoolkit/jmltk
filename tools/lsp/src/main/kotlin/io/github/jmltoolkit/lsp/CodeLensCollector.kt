/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.jml.clauses.ContractType
import com.github.javaparser.ast.jml.clauses.JmlContract
import io.github.jmltoolkit.lsp.actions.LspAction
import org.eclipse.lsp4j.CodeLens
import org.tinylog.kotlin.Logger

/**
 * Runs through the AST and collects the code lenses offered by the action registry.
 */
class CodeLensCollector(
    private val uri: String,
    private val actions: List<LspAction>,
    private val disabled: Set<String> = emptySet(),
) : ResultingVisitor<MutableList<out CodeLens>>() {
    override val result = arrayListOf<CodeLens>()

    override fun visit(n: JmlContract, arg: Unit?) {
        if (n.type == ContractType.METHOD) {
            // result.add(VerifyAgainstParent.createCodeLens(n))
        }
    }

    override fun visit(n: MethodDeclaration, arg: Unit?) {
        if (n.contracts.isNotEmpty()) {
            actions.asSequence()
                .filterNot { it.id in disabled }
                .forEach { action ->
                    // One failing action must not abort the visit and drop every other lens.
                    try {
                        action.createCodeLens(uri, n)?.let { result.add(it) }
                    } catch (e: Exception) {
                        Logger.error(e)
                        Logger.error(
                            "Failed to create code lens '{}' on node {}",
                            action.id, n.range.orElse(null)
                        )
                    }
                }
        }
    }
}
