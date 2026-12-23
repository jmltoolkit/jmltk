/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.SwitchExpr
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ExpressionComplexityTest {
    private val parser =
        JavaParser(
            ParserConfiguration().apply {
                setProcessJml(true)
                setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
            }
        )

    private fun expr(code: String): Expression =
        parser.parse("class A { /*@ requires $code; @*/ void m() {} }")
            .result.orElseThrow()
            .findFirst(com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause::class.java)
            .get()
            .expression

    private fun cost(code: String, costs: ExpressionCosts = ExpressionCosts()): Int =
        expr(code).accept(ExpressionComplexity(), costs)

    @Test
    fun `literals and common references do not crash and have stable costs`() {
        val costs = ExpressionCosts(name = 5, stringLiteral = 2, fieldAccess = 7, call = 11, objectCreation = 13)
        assertThat(cost("\"abc\"", costs)).isEqualTo(2)
        assertThat(cost("s.equals(\"a\")", costs)).isEqualTo(11 + 5 + 2)
        assertThat(cost("this.x", costs)).isEqualTo(7 + 5)
        assertThat(cost("new Object()", costs)).isEqualTo(13)
        assertThat(cost("null", costs)).isEqualTo(costs.nullLiteral)
        assertThat(cost("42L", costs)).isEqualTo(costs.longLiteral)
    }

    @Test
    fun `each binary operator uses its matching cost`() {
        val costs =
            ExpressionCosts(
                name = 0,
                plus = 101,
                minus = 103,
                times = 107,
                div = 109,
                rem = 113,
                and = 127,
                or = 131,
                comparison = 137,
            )
        val expected =
            mapOf(
                BinaryExpr.Operator.PLUS to 101,
                BinaryExpr.Operator.MINUS to 103,
                BinaryExpr.Operator.MULTIPLY to 107,
                BinaryExpr.Operator.DIVIDE to 109,
                BinaryExpr.Operator.REMAINDER to 113,
                BinaryExpr.Operator.AND to 127,
                BinaryExpr.Operator.OR to 131,
                BinaryExpr.Operator.EQUALS to 137,
                BinaryExpr.Operator.NOT_EQUALS to 137,
                BinaryExpr.Operator.LESS to 137,
                BinaryExpr.Operator.GREATER to 137,
                BinaryExpr.Operator.LESS_EQUALS to 137,
                BinaryExpr.Operator.GREATER_EQUALS to 137,
            )
        expected.forEach { (operator, value) ->
            assertThat(cost("a ${operator.asString()} b", costs)).isEqualTo(value)
        }
    }

    @Test
    fun `nested binary and unary expressions sum all children`() {
        val costs = ExpressionCosts(name = 0)
        val default = costs.plus + costs.times + costs.minus + costs.lnot
        assertThat(cost("a + b * c - !d", costs)).isEqualTo(default)
    }

    @Test
    fun `quantified variables cover element domains filters and bodies`() {
        val costs = ExpressionCosts(name = 3, comparison = 5, quantor = 7, binderCostsPerVariable = 2)
        // domain arr (3) + filter i >= 0 (5+3) + body i > 0 (5+3)
        assertThat(cost("(\\forall int i; i >= 0; i > 0)", costs)).isEqualTo(7 + 2 + 5 + 3 + 5 + 3)
        // domain arr (3) + body e > 0 (5+3)
        assertThat(cost("(\\forall int e : arr; e > 0)", costs)).isEqualTo(7 + 2 + 3 + 5 + 3)
    }

    @Test
    fun `let expressions include initializers and body`() {
        val costs = ExpressionCosts(name = 3, plus = 11, comparison = 5, let = 17, binderCostsPerVariable = 2)
        // let + binder + init (a + b) + body (x > 0)
        assertThat(cost("(\\let int x = a + b; x > 0)", costs))
            .isEqualTo(17 + 2 + 11 + 3 + 3 + 5 + 3)
    }

    @Test
    fun `multi compare covers all operands and operators`() {
        val costs = ExpressionCosts(name = 3, comparison = 5)
        // 0 <= x < y
        assertThat(cost("0 <= x < y", costs)).isEqualTo(5 * 2 + 3 + 3)
    }

    @Test
    fun `switch expressions count each label once`() {
        val cu =
            parser.parse(
                """
                class A {
                    int m(int x) {
                        return switch (x) {
                            case 1, 2 -> true;
                            default -> false;
                        };
                    }
                }
                """.trimIndent()
            ).result.orElseThrow()
        val switchExpr = cu.findFirst(SwitchExpr::class.java).get()
        val costs = ExpressionCosts(name = 0, integerLiteral = 5, switchEntry = 7)
        // selector x (0) + labels 1,2 (5 + 5) + two entries (7 + 7); boolean arms cost 0
        assertThat(switchExpr.accept(ExpressionComplexity(), costs)).isEqualTo(5 * 2 + 7 * 2)
    }
}
