/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.jml.expr.JmlSetComprehensionExpr
import com.github.javaparser.ast.type.PrimitiveType
import io.github.jmltoolkit.lint.rules.locset.AbsLoc
import io.github.jmltoolkit.lint.rules.locset.Emptiness
import io.github.jmltoolkit.lint.rules.locset.LocsetEvaluator
import io.github.jmltoolkit.lint.rules.locset.Universality
import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LocsetEvaluatorTest : TestWithJavaParser() {
    @Test
    fun `lattice join and difference keep sound information`() {
        assertEquals(
            AbsLoc.EVERYTHING,
            AbsLoc(Emptiness.MAYBE, Universality.MAYBE) union AbsLoc.EVERYTHING,
        )
        assertEquals(
            Universality.DEF_NOT_UNIV,
            (AbsLoc.SINGLE_LOCATION intersect AbsLoc.TOP).univ,
        )
        assertEquals(
            Universality.DEF_NOT_UNIV,
            (AbsLoc.EVERYTHING minus AbsLoc.EVERYTHING).univ,
        )
        assertEquals(AbsLoc.NOTHING, AbsLoc.SINGLE_LOCATION minus AbsLoc.EVERYTHING)
    }

    @Test
    fun `array and object wildcard shapes are distinguished`() {
        val ev = LocsetEvaluator()
        assertNotEquals(AbsLoc.ALL_ARRAY_ELEMENTS, AbsLoc.ALL_OBJECT_FIELDS)
        assertEquals("ALL_ARRAY_ELEMENTS", AbsLoc.ALL_ARRAY_ELEMENTS.toString())
        assertEquals("ALL_OBJECT_FIELDS", AbsLoc.ALL_OBJECT_FIELDS.toString())
        assertEquals(AbsLoc.ALL_ARRAY_ELEMENTS, ev.eval(expr("a[*]")))
        assertEquals(AbsLoc.ALL_OBJECT_FIELDS, ev.eval(expr("o.*")))
        assertEquals(AbsLoc.ALL_ARRAY_ELEMENTS, ev.eval(expr("a[0..n]")))
    }

    @Test
    fun `special literals and comprehensions are handled`() {
        val ev = LocsetEvaluator()
        assertEquals(AbsLoc.NOTHING, ev.eval(expr("\\empty")))
        assertEquals(AbsLoc.NOTHING, ev.eval(expr("\\nothing")))
        assertEquals(AbsLoc.EVERYTHING, ev.eval(expr("\\everything")))
        val binding = VariableDeclarator(PrimitiveType.intType(), "i")
        val comprehension = JmlSetComprehensionExpr(binding, BooleanLiteralExpr(true))
        val result = ev.eval(comprehension)
        assertNotEquals(AbsLoc.ALL_ARRAY_ELEMENTS, result)
        assertTrue(!result.containsEverything)
    }

    @Test
    fun `ghost locset environment is passed by frame validator`() {
        val result = parser.parse(
            """
            class A {
                int x;

                /*@ ghost \locset g = \nothing; @*/

                //@ assignable g;
                void m() {}
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful, result.problems.toString())
        val problems = JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .filter { it.ruleId == "JML-LOCSET-1" }
        assertEquals(1, problems.size, "Expected ghost locset to be provably empty, got: $problems")
    }

    @Test
    fun `ghost locset environment is scoped per method and declaration order`() {
        val result = parser.parse(
            """
            class A {
                int x;

                void empty() {
                    //@ ghost \locset g = \nothing;
                    /*@ loop_invariant x >= 0;
                      @ assignable g;
                      @*/
                    while (x > 0) {
                        x--;
                    }
                }

                void vacuous() {
                    //@ ghost \locset g = \everything;
                    /*@ loop_invariant x >= 0;
                      @ assignable g;
                      @*/
                    while (x > 0) {
                        x--;
                    }
                }

                void declaredAfterClause() {
                    /*@ loop_invariant x >= 0;
                      @ assignable g;
                      @*/
                    while (x > 0) {
                        x--;
                    }
                    //@ ghost \locset g = \nothing;
                }
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful, result.problems.toString())
        val problems = JmlLintingFacade(JmlLintingConfig()).lint(listOf(result.result.get()))
        val empty = problems.filter { it.ruleId == "JML-LOCSET-1" }
        val vacuous = problems.filter { it.ruleId == "JML-LOCSET-2" }
        assertEquals(1, empty.size, "Only method empty() should be provably empty, got: $problems")
        assertEquals(1, vacuous.size, "Only method vacuous() should be vacuous, got: $problems")
    }

    private fun expr(text: String): Expression = StaticJavaParser.parseExpression<Expression>(text)
}
