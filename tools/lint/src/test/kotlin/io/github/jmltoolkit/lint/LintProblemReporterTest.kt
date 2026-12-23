/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LintProblemReporterTest : TestWithJavaParser() {
    @Test
    fun `formats trivial formula clause argument`() {
        val result = parser.parse(
            """
            class A {
                //@ requires true;
                void m() {}
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful, result.problems.toString())
        val problems = JmlLintingFacade(JmlLintingConfig()).lint(listOf(result.result.get()))
        val finding = problems.single { it.ruleId == "trivial-formula" }

        assertEquals(
            "The formula of the 'requires' clause is trivially true; the clause is vacuous.",
            finding.message,
        )
        assertFalse(finding.message.contains("[Ljava.lang.Object;"))
    }

    @Test
    fun `formats duplicate ghost variable name argument`() {
        val result = parser.parse(
            """
            class A {
                void m(int x) {
                    //@ ghost int x = 0;
                }
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful, result.problems.toString())
        val problems = JmlLintingFacade(JmlLintingConfig()).lint(listOf(result.result.get()))
        val finding = problems.single { it.ruleId == "JML-GHOST-1" }

        assertEquals("Variable x already declared in Java.", finding.message)
        assertFalse(finding.message.contains("[Ljava.lang.Object;"))
    }

    @Test
    fun `report formats varargs with locale root`() {
        val problems = ArrayList<LintProblem>()
        val reporter = LintProblemReporter(problems::add)
        reporter.report(LintRule.ERROR, null, "cat", "rule", "value=%s count=%d ratio=%.1f", "x", 2, 1.5)
        assertEquals("value=x count=2 ratio=1.5", problems.single().message)
    }
}
