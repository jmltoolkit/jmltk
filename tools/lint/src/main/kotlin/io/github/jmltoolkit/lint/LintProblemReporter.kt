/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.TokenRange
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.nodeTypes.NodeWithTokenRange
import java.util.Locale
import java.util.function.Consumer

/**
 * Collects lint findings and renders message arguments at the single reporting point.
 *
 * Example:
 * ```kotlin
 * val reporter = LintProblemReporter(problems::add)
 * reporter.warn(node, "names", "JML-GHOST-1", "Variable %s already declared.", "x")
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (13.10.22)
 */
class LintProblemReporter(private val problemConsumer: Consumer<LintProblem>) {

    fun warn(node: NodeWithTokenRange<*>, category: String?, ruleId: String, message: String, vararg args: Any?) {
        reportNode(LintRule.WARN, node, category, ruleId, message, args)
    }

    fun hint(node: NodeWithTokenRange<*>, category: String?, ruleId: String, message: String, vararg args: Any?) {
        reportNode(LintRule.HINT, node, category, ruleId, message, args)
    }

    fun error(node: NodeWithTokenRange<*>, category: String?, ruleId: String, message: String, vararg args: Any?) {
        reportNode(LintRule.ERROR, node, category, ruleId, message, args)
    }

    fun report(
        level: String,
        range: TokenRange?,
        category: String?,
        ruleId: String,
        message: String,
        vararg args: Any?
    ) {
        accept(level, range, category, ruleId, message, args, null)
    }

    fun report(lintProblem: LintProblem) {
        problemConsumer.accept(lintProblem)
    }

    private fun reportNode(
        level: String,
        node: NodeWithTokenRange<*>,
        category: String?,
        ruleId: String,
        message: String,
        args: Array<out Any?>,
    ) {
        val nodeValue = node as? Node
        accept(
            level,
            node.tokenRange.orElse(null),
            category,
            ruleId,
            message,
            args,
            nodeValue?.let { artifactUriOf(it) },
        )
    }

    private fun accept(
        level: String,
        range: TokenRange?,
        category: String?,
        ruleId: String,
        message: String,
        args: Array<out Any?>,
        artifactUri: String?,
    ) {
        val rendered = String.format(Locale.ROOT, message, *args)
        problemConsumer.accept(LintProblem(level, rendered, range, null, category, ruleId, artifactUri))
    }
}
