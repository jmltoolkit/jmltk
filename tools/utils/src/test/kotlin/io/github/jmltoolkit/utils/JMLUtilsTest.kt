/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

internal class JMLUtilsTest {
    @Test
    fun `unroll leaves parent child list consistent`() {
        val expression: Expression = StaticJavaParser.parseJmlExpression("0 <= x < n")
        val multi = expression as JmlMultiCompareExpr
        val parent = BinaryExpr(multi, BooleanLiteralExpr(true), BinaryExpr.Operator.AND)
        val out = JMLUtils.unroll(multi)
        assertThat(out.parentNode).isEmpty()
        assertThat(parent.childNodes).contains(multi)
        assertThat(parent.childNodes).doesNotContain(out)
    }

    @Test
    fun `single expression returns a clone`() {
        val expression: Expression = StaticJavaParser.parseJmlExpression("0 <= x")
        val multi = JmlMultiCompareExpr(NodeList<Expression>(expression), JmlMultiCompareExpr.Operators(emptyList()))
        val out = JMLUtils.unroll(multi)
        assertThat(out).isNotSameAs(multi.expressions[0])
        assertThat(out.parentNode).isEmpty()
    }

    @Test
    fun `unroll rejects empty expressions`() {
        val multi = JmlMultiCompareExpr(NodeList(), JmlMultiCompareExpr.Operators(emptyList()))
        assertThatThrownBy { JMLUtils.unroll(multi) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("no expressions")
    }

    @Test
    fun `unroll rejects too few operators`() {
        val expressions = NodeList<Expression>(NameExpr("a"), NameExpr("b"), NameExpr("c"))
        val multi = JmlMultiCompareExpr(expressions, JmlMultiCompareExpr.Operators(emptyList()))
        assertThatThrownBy { JMLUtils.unroll(multi) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("operators")
    }
}
