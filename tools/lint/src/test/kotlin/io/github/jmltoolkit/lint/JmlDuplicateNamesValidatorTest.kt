/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JmlDuplicateNamesValidatorTest : TestWithJavaParser() {
    @Test
    fun `overloaded methods with different parameter types are not duplicates`() {
        val problems = duplicateProblems(
            """
            class A {
                int m(String x) { return 0; }

                //@ model int m(int x);

                int n(int y) { return 0; }

                //@ model int n(int x);
            }
            """.trimIndent()
        ).filter { it.ruleId == "JML-DUP-1" }
        assertEquals(1, problems.size, "Expected only n(int) duplicate, got: $problems")
        assertTrue(problems.single().message.contains("'n'"), "Got: $problems")
    }

    @Test
    fun `constructor locals duplicate ghost variables`() {
        val problems = duplicateProblems(
            """
            class A {
                A() {
                    //@ ghost int c = 0;
                    int c = 1;
                }
            }
            """.trimIndent()
        ).filter { it.ruleId == "JML-DUP-2" }
        assertEquals(1, problems.size, "Expected constructor local duplicate, got: $problems")
        assertTrue(problems.single().message.contains("'c'"), "Got: $problems")
    }

    @Test
    fun `local duplicate detection respects lexical scope`() {
        val problems = duplicateProblems(
            """
            class A {
                void siblingBlocks() {
                    {
                        //@ ghost int x = 0;
                    }
                    {
                        int x = 1;
                    }
                }

                void nestedAfterGhost() {
                    //@ ghost int y = 0;
                    if (true) {
                        int y = 1;
                    }
                }

                void sameBlock() {
                    //@ ghost int w = 0;
                    int w = 1;
                }
            }
            """.trimIndent()
        ).filter { it.ruleId == "JML-DUP-2" }
        assertEquals(2, problems.size, "Expected only y and w duplicates, got: $problems")
        assertTrue(problems.any { it.message.contains("'y'") }, "Got: $problems")
        assertTrue(problems.any { it.message.contains("'w'") }, "Got: $problems")
        assertTrue(problems.none { it.message.contains("'x'") }, "Got: $problems")
    }

    @Test
    fun `annotation declarations are checked`() {
        val problems = duplicateProblems(
            """
            @interface A {
                //@ model int count();

                int count();
            }
            """.trimIndent()
        )
        // The rule must at least visit annotation declarations without crashing; the
        // annotation member and ghost field share the member namespace of the type.
        assertTrue(problems.isNotEmpty(), "Expected annotation member clash, got: $problems")
    }

    @Test
    fun `duplicate findings carry artifact uri and category from meta`() {
        val result = parser.parse(
            """
            class A {
                int count;

                //@ ghost int count;

                void m() {
                    //@ ghost int q = 0;
                    int q = 1;
                }
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful, result.problems.toString())
        val cu = result.result.get()
        cu.setStorage(java.nio.file.Paths.get("DuplicateNamesMeta.java"))
        val problems = JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(cu))
            .filter { it.ruleId.startsWith("JML-DUP") }
        assertTrue(problems.size >= 2, "Expected both duplicate findings, got: $problems")
        problems.forEach { problem ->
            assertTrue(
                problem.artifactUri?.endsWith("DuplicateNamesMeta.java") == true,
                "Missing artifact URI on $problem",
            )
            assertEquals("names", problem.category, "Missing category on $problem")
        }
    }

    private fun duplicateProblems(code: String): List<LintProblem> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .filter { it.ruleId.startsWith("JML-DUP") }
    }
}
