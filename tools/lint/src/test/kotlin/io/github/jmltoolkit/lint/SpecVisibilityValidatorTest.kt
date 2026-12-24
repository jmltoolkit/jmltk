/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpecVisibilityValidatorTest : TestWithJavaParser() {
    @Test
    fun `implicitly public interface members are visible in public specs`() {
        val problems = visibilityProblems(
            """
            interface I {
                int CONST = 1;

                //@ public invariant CONST >= 0;

                int helper();

                //@ public requires helper() >= 0;
                //@ ensures \result >= 0;
                int use();
            }
            """.trimIndent()
        )
        assertTrue(problems.isEmpty(), "Implicit public interface members must be accepted, got: $problems")
    }

    @Test
    fun `jml statements are checked for visibility`() {
        val problems = visibilityProblems(
            """
            class A {
                private int secret;

                public void pub() {
                    //@ assert secret >= 0;
                }

                private void priv() {
                    //@ assert secret >= 0;
                }
            }
            """.trimIndent()
        )
        assertEquals(1, problems.size, "Expected only the public method assertion to be reported, got: $problems")
        assertEquals("JML-VISIBILITY-1", problems.single().ruleId)
    }

    private fun visibilityProblems(code: String): List<LintProblem> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .filter { it.ruleId == "JML-VISIBILITY-1" }
    }
}
