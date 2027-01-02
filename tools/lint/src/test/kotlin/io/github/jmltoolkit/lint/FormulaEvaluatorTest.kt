/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.DoubleLiteralExpr
import com.github.javaparser.ast.expr.Expression
import io.github.jmltoolkit.lint.rules.BoolAbsValue
import io.github.jmltoolkit.lint.rules.FormulaEvaluator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FormulaEvaluatorTest {
    private val evaluator = FormulaEvaluator()

    @Test
    fun `decides exact truth values`() {
        assertEquals(BoolAbsValue.VALID, eval("1 < 2"))
        assertEquals(BoolAbsValue.INVALID, eval("1 > 2"))
        assertEquals(BoolAbsValue.VALID, eval("1 == 1"))
        assertEquals(BoolAbsValue.INVALID, eval("1 == 2"))
        assertEquals(BoolAbsValue.VALID, eval("a || !a"))
        assertEquals(BoolAbsValue.INVALID, eval("a && !a"))
        assertEquals(BoolAbsValue.UNKNOWN, eval("a"))
    }

    @Test
    fun `float literals use float precision and promotion`() {
        assertEquals(BoolAbsValue.INVALID, eval("1.1f == 1.1"))
        assertEquals(BoolAbsValue.VALID, eval("1.1f > 1.1"))
        assertEquals(BoolAbsValue.VALID, eval("1.1f == 1.1f"))
        assertEquals(BoolAbsValue.VALID, eval("16777217.0f == 16777216.0f"))
        assertEquals(BoolAbsValue.INVALID, eval("16777217.0f > 16777216.0f"))
        assertEquals(BoolAbsValue.VALID, eval("1.0f == 1.0"))
        assertEquals(BoolAbsValue.VALID, eval("1 == 1.0"))
    }

    @Test
    fun `signed zero compares equal`() {
        assertEquals(BoolAbsValue.VALID, eval("0.0 == -0.0"))
        assertEquals(BoolAbsValue.INVALID, eval("0.0 < -0.0"))
        assertEquals(BoolAbsValue.VALID, eval("0.0 == 0"))
    }

    @Test
    fun `nan comparisons follow java semantics`() {
        // Non-finite values are rejected by the double constructor because they have no Java literal syntax.
        val nan = DoubleLiteralExpr("NaN")
        assertEquals(
            BoolAbsValue.INVALID,
            evaluator.eval(BinaryExpr(nan.clone(), nan.clone(), BinaryExpr.Operator.EQUALS)),
        )
        assertEquals(
            BoolAbsValue.VALID,
            evaluator.eval(BinaryExpr(nan.clone(), nan.clone(), BinaryExpr.Operator.NOT_EQUALS)),
        )
        assertEquals(
            BoolAbsValue.INVALID,
            evaluator.eval(BinaryExpr(nan.clone(), DoubleLiteralExpr(1.0), BinaryExpr.Operator.LESS)),
        )
    }

    private fun eval(expr: String): BoolAbsValue =
        evaluator.eval(StaticJavaParser.parseExpression<Expression>(expr))
}
