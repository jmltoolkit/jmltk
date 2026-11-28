/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.EnclosedExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword

/** Number of top-level disjuncts in an expression; `a && (b || c)` is one disjunct. */
internal fun topLevelDisjuncts(expression: Expression): Int =
    when (expression) {
        is EnclosedExpr -> topLevelDisjuncts(expression.inner)

        is BinaryExpr ->
            if (expression.operator == BinaryExpr.Operator.OR) {
                topLevelDisjuncts(expression.left) + topLevelDisjuncts(expression.right)
            } else {
                1
            }

        else -> 1
    }

internal fun Statistics.addComplexity(complexity: SpecComplexity) {
    this[StatisticKey.QUANTIFIER_MAX_DEPTH] =
        maxOf(this[StatisticKey.QUANTIFIER_MAX_DEPTH], complexity.maxDepth)
    this[StatisticKey.QUANTIFIER_ALTERNATIONS] =
        this[StatisticKey.QUANTIFIER_ALTERNATIONS] + complexity.alternations
    this[StatisticKey.QUANTIFIER_REBINDINGS] =
        this[StatisticKey.QUANTIFIER_REBINDINGS] + complexity.rebindings
    this[StatisticKey.POLARITY_FLIPS] =
        this[StatisticKey.POLARITY_FLIPS] + complexity.polarityFlips
    this[StatisticKey.SPEC_NODES] = this[StatisticKey.SPEC_NODES] + complexity.size
    this[StatisticKey.SPEC_COMPLEXITY] = this[StatisticKey.SPEC_COMPLEXITY] + complexity.score
}

internal fun Statistics.addDisjuncts(
    keyword: JmlClauseKeyword,
    expression: Expression,
) {
    val disjuncts = topLevelDisjuncts(expression)
    when (keyword) {
        JmlClauseKeyword.REQUIRES,
        JmlClauseKeyword.REQUIRES_FREE,
        JmlClauseKeyword.REQUIRES_REDUNDANTLY,
        -> {
            this[StatisticKey.REQUIRES_DISJUNCTS] = this[StatisticKey.REQUIRES_DISJUNCTS] + disjuncts
            this[StatisticKey.MAX_REQUIRES_DISJUNCTS] =
                maxOf(this[StatisticKey.MAX_REQUIRES_DISJUNCTS], disjuncts)
        }

        JmlClauseKeyword.ENSURES,
        JmlClauseKeyword.ENSURES_FREE,
        JmlClauseKeyword.ENSURES_REDUNDANTLY,
        -> {
            this[StatisticKey.ENSURES_DISJUNCTS] = this[StatisticKey.ENSURES_DISJUNCTS] + disjuncts
            this[StatisticKey.MAX_ENSURES_DISJUNCTS] =
                maxOf(this[StatisticKey.MAX_ENSURES_DISJUNCTS], disjuncts)
        }

        else -> {}
    }
}
