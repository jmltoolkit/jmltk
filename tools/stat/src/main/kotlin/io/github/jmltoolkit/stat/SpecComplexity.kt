/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import kotlin.math.max

/**
 * Heuristic complexity of one specification expression, used by `SPEC_COMPLEXITY`.
 *
 * For example, `(\forall int i; i >= 0 ==> (\exists int j; j > i))` contributes `quantifiers = 2`,
 * `maxDepth = 2`, and one `alternation` between `\forall` and `\exists`.
 */
data class SpecComplexity(
    val quantifiers: Int,
    val maxDepth: Int,
    val alternations: Int,
    val rebindings: Int,
    val polarityFlips: Int,
    val size: Int,
) {
    /** Documented additive score: `quantifiers*3 + maxDepth*2 + alternations*5 + rebindings*3 + polarityFlips*2 + ceil(size/10)`. */
    val score: Int
        get() = quantifiers * 3 + maxDepth * 2 + alternations * 5 + rebindings * 3 + polarityFlips * 2 + (size + 9) / 10
}

internal object SpecComplexityAnalyzer {
    fun analyze(expression: Expression): SpecComplexity {
        val walker = Walker()
        walker.walk(expression, 0, emptySet(), null)
        return walker.result()
    }

    private class Walker {
        private var quantifiers = 0
        private var maxDepth = 0
        private var alternations = 0
        private var rebindings = 0
        private var polarityFlips = 0
        private var size = 0

        fun walk(
            node: Node,
            depth: Int,
            bound: Set<String>,
            parentBinder: JmlQuantifiedExpr.JmlBinder?,
        ) {
            size++
            when (node) {
                is JmlQuantifiedExpr -> walkQuantified(node, depth, bound, parentBinder)

                is UnaryExpr -> {
                    if (node.operator == UnaryExpr.Operator.LOGICAL_COMPLEMENT) polarityFlips++
                    walk(node.expression, depth, bound, parentBinder)
                }

                is BinaryExpr -> {
                    if (node.operator == BinaryExpr.Operator.IMPLICATION) {
                        polarityFlips++
                    }
                    walk(node.left, depth, bound, parentBinder)
                    walk(node.right, depth, bound, parentBinder)
                }

                else -> node.childNodes.forEach { walk(it, depth, bound, parentBinder) }
            }
        }

        private fun walkQuantified(
            node: JmlQuantifiedExpr,
            depth: Int,
            bound: Set<String>,
            parentBinder: JmlQuantifiedExpr.JmlBinder?,
        ) {
            quantifiers++
            val newDepth = depth + 1
            maxDepth = max(maxDepth, newDepth)
            if (parentBinder != null &&
                isLogical(parentBinder) &&
                isLogical(node.binder) &&
                parentBinder.jmlSymbol() != node.binder.jmlSymbol()
            ) {
                alternations++
            }

            val names = node.variables.map { it.nameAsString }
            rebindings += names.count { it in bound }
            val newBound = bound + names
            node.variables.forEach { walk(it, newDepth, newBound, node.binder) }
            node.expressions.forEach { walk(it, newDepth, newBound, node.binder) }
        }

        private fun isLogical(binder: JmlQuantifiedExpr.JmlBinder): Boolean =
            binder.jmlSymbol() == "\\forall" || binder.jmlSymbol() == "\\exists"

        fun result(): SpecComplexity =
            SpecComplexity(
                quantifiers = quantifiers,
                maxDepth = maxDepth,
                alternations = alternations,
                rebindings = rebindings,
                polarityFlips = polarityFlips,
                size = size,
            )
    }
}
