/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OverridingLocalNamesInGhostTest : TestWithJavaParser() {
    @Test
    fun `fresh ghost locals are not reported`() {
        val findings = ghostProblems(
            """
            class A {
                void m(int p) {
                    //@ ghost int q = 0;
                    //@ ghost int r = q + p;
                    if (p > 0) {
                        //@ ghost int inner = 1;
                    }
                }
            }
            """.trimIndent()
        )
        assertTrue(findings.isEmpty(), "Fresh ghost locals must not be reported, got: $findings")
    }

    @Test
    fun `ghost variable shadowing a parameter is reported once`() {
        val findings = ghostProblems(
            """
            class A {
                void m(int x) {
                    //@ ghost int x = 0;
                }
            }
            """.trimIndent()
        )
        val finding = findings.single()
        assertEquals("JML-GHOST-1", finding.ruleId)
        assertEquals("Variable x already declared in Java.", finding.message)
        assertEquals(3, finding.line())
    }

    @Test
    fun `ghost variable shadowing a preceding local is reported once`() {
        val findings = ghostProblems(
            """
            class A {
                void m() {
                    int result = 0;
                    //@ ghost int result = 1;
                }
            }
            """.trimIndent()
        )
        val finding = findings.single()
        assertEquals("Variable result already declared in Java.", finding.message)
        assertEquals(4, finding.line())
    }

    @Test
    fun `ghost variable shadowing an enclosing local is reported`() {
        val findings = ghostProblems(
            """
            class A {
                void m() {
                    int outer = 0;
                    if (true) {
                        //@ ghost int outer = 1;
                    }
                }
            }
            """.trimIndent()
        )
        val finding = findings.single()
        assertEquals("Variable outer already declared in Java.", finding.message)
        assertEquals(5, finding.line())
    }

    private fun ghostProblems(code: String): List<LintProblem> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .filter { it.ruleId == "JML-GHOST-1" }
    }

    private fun LintProblem.line(): Int =
        location?.toRange()?.orElse(null)?.begin?.line ?: -1
}
