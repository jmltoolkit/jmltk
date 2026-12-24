/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.lint.rules.ResultVarCheck
import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ResultVarCheckTest : TestWithJavaParser() {
    @Test
    fun `result in method body reports only non-postcondition error`() {
        val problems = resultProblems(
            """
            class A {
                int m() {
                    //@ assert \result > 0;
                    return 0;
                }
            }
            """.trimIndent()
        )
        assertEquals(1, problems.size, "Expected only the non-postcondition finding, got: $problems")
        assertTrue(problems.single().contains("non-post-conditional"), "Got: $problems")
        assertTrue(problems.none { it.contains(ResultVarCheck.NO_METHOD_RESULT) }, "Got: $problems")
    }

    @Test
    fun `result in void method body reports both errors`() {
        val problems = resultProblems(
            """
            class A {
                void v() {
                    //@ assert \result > 0;
                }
            }
            """.trimIndent()
        )
        assertTrue(problems.any { it.contains("non-post-conditional") }, "Got: $problems")
        assertTrue(problems.any { it.contains(ResultVarCheck.NO_METHOD_RESULT) }, "Got: $problems")
    }

    @Test
    fun `result in constructor reports no return value`() {
        val problems = resultProblems(
            """
            class A {
                //@ ensures \result == null;
                A() {}
            }
            """.trimIndent()
        )
        assertTrue(problems.any { it.contains(ResultVarCheck.NO_METHOD_RESULT) }, "Got: $problems")
    }

    @Test
    fun `result in ensures of non-void method is accepted`() {
        val problems = resultProblems(
            """
            class A {
                //@ ensures \result >= 0;
                int good() {
                    return 0;
                }
            }
            """.trimIndent()
        )
        assertTrue(problems.isEmpty(), "Expected no findings, got: $problems")
    }

    private fun resultProblems(code: String): List<String> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .map { it.message }
            .filter {
                it.contains("non-post-conditional") || it.contains(ResultVarCheck.NO_METHOD_RESULT)
            }
    }
}
