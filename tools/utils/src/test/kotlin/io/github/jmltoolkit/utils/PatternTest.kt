/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.NameExpr
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class PatternTest {
    @Test
    fun `parsed node with line comment matches fresh pattern`() {
        val pattern = Pattern(
            StaticJavaParser.parseStatement("if (a > 0) { return 1; } else { return 2; }")
        )
        val candidate = StaticJavaParser.parseStatement(
            "if (a > 0) { // note\n return 1; } else { return 2; }"
        )

        assertThat(candidate.findAll(Node::class.java).any { it.comment.isPresent }).isTrue()
        assertThat(pattern.match(candidate)).isNotNull()
    }

    @Test
    fun `repeated placeholder label compares structurally ignoring comments`() {
        val left = NameExpr("left")
        val right = NameExpr("right")
        val pattern = Pattern(BinaryExpr(left, right, BinaryExpr.Operator.PLUS))
        pattern.addPlaceholder(left, "operand")
        pattern.addPlaceholder(right, "operand")

        val candidate = StaticJavaParser.parseExpression("a + a") as BinaryExpr
        candidate.left.setLineComment("left comment")

        assertThat(pattern.match(candidate)).containsKey("operand")
        assertThat(pattern.match(StaticJavaParser.parseExpression("a + b"))).isNull()
    }
}
