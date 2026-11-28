/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SpecComplexityTest {
    private fun expr(code: String): Expression =
        parse("class A { /*@ requires $code; @*/ void m() {} }")
            .findFirst(JmlSimpleExprClause::class.java)
            .get()
            .expression

    @Test
    fun `counts nesting alternation and rebinding`() {
        val c =
            SpecComplexityAnalyzer.analyze(
                expr("(\\forall int i; i >= 0 ==> (\\exists int i; i > 0 && p(i)))")
            )
        assertThat(c.quantifiers).isEqualTo(2)
        assertThat(c.maxDepth).isEqualTo(2)
        assertThat(c.alternations).isEqualTo(1)
        assertThat(c.rebindings).isEqualTo(1)
    }

    @Test
    fun `counts polarity flips and size`() {
        val c = SpecComplexityAnalyzer.analyze(expr("!(a > 0) ==> (b > 0 && c > 0)"))
        assertThat(c.polarityFlips).isAtLeast(2)
        assertThat(c.size).isGreaterThan(5)
        assertThat(c.score).isGreaterThan(0)
    }

    @Test
    fun `score uses the documented weights`() {
        val c =
            SpecComplexity(
                quantifiers = 1,
                maxDepth = 2,
                alternations = 1,
                rebindings = 0,
                polarityFlips = 2,
                size = 25,
            )
        assertThat(c.score).isEqualTo(3 + 4 + 5 + 0 + 4 + 3)
    }

    private fun parse(code: String) =
        JavaParser(
            ParserConfiguration().apply {
                setProcessJml(true)
                setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
            }
        ).parse(code).result.orElseThrow()
}
