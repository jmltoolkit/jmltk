/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExceptionVarCheckTest : TestWithJavaParser() {
    @Test
    fun `exception outside signals clause is an error`() {
        val problems = exceptionProblems(
            """
            class A {
                //@ requires \exception != null;
                void m() {}
            }
            """.trimIndent()
        )
        assertEquals(1, problems.size, "Got: $problems")
        assertEquals("JML-EXCEPTION-1", problems.single().ruleId)
    }

    @Test
    fun `exception shadowed by signals identifier is a warning`() {
        val problems = exceptionProblems(
            """
            class A {
                //@ signals (Exception e) \exception != null;
                void m() {}
            }
            """.trimIndent()
        )
        assertEquals(1, problems.size, "Got: $problems")
        val problem = problems.single()
        assertEquals("JML-EXCEPTION-2", problem.ruleId)
        assertTrue(problem.message.contains("'e'"), "Got: ${problem.message}")
    }

    @Test
    fun `implicit exception identifier is accepted`() {
        val problems = exceptionProblems(
            """
            class A {
                //@ signals (Exception) \exception != null;
                void m() {}
            }
            """.trimIndent()
        )
        assertTrue(problems.isEmpty(), "Got: $problems")
    }

    private fun exceptionProblems(code: String): List<LintProblem> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .filter { it.ruleId.startsWith("JML-EXCEPTION") }
    }
}
