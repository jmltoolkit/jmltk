/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DefaultNullityValidatorTest : TestWithJavaParser() {
    @Test
    fun `constructor with default nullity annotation is reported`() {
        val problems = nullityProblems(
            """
            class A {
                @NullableByDefault
                A() {}
            }
            """.trimIndent()
        )
        assertEquals(1, problems.count { it.ruleId == "JML-NULLITY-2" }, "Got: $problems")
    }

    @Test
    fun `enum record and annotation conflicting defaults are reported`() {
        for (code in listOf(
            """
            @NonNullByDefault
            @NullableByDefault
            enum E { A }
            """.trimIndent(),
            """
            @NonNullByDefault
            @NullableByDefault
            record R(int x) {}
            """.trimIndent(),
            """
            @NonNullByDefault
            @NullableByDefault
            @interface Ann {}
            """.trimIndent(),
        )) {
            val problems = nullityProblems(code)
            assertEquals(1, problems.count { it.ruleId == "JML-NULLITY-1" }, "Code: $code, got: $problems")
        }
    }

    @Test
    fun `annotation name suffix does not match`() {
        val problems = nullityProblems(
            """
            @interface MyNullMarked {}
            @interface MyNullableByDefault {}

            @MyNullMarked
            @NullUnmarked
            class A {}

            class B {
                @MyNullableByDefault
                void m() {}
            }
            """.trimIndent(),
            checkJspecify = true,
        )
        assertTrue(problems.isEmpty(), "Custom annotation names must not be recognized, got: $problems")
    }

    @Test
    fun `conflicting ancestor default is reported once`() {
        val problems = nullityProblems(
            """
            @NonNullByDefault
            @NullableByDefault
            class Parent {}

            class Child extends Parent {}
            """.trimIndent()
        )
        assertEquals(1, problems.count { it.ruleId == "JML-NULLITY-1" }, "Got: $problems")
    }

    private fun nullityProblems(code: String, checkJspecify: Boolean = false): List<LintProblem> {
        parser.getParserConfiguration().setLanguageLevel(
            com.github.javaparser.ParserConfiguration.LanguageLevel.JAVA_17
        )
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig(checkJspecifyNullness = checkJspecify))
            .lint(listOf(result.result.get()))
            .filter { it.ruleId.startsWith("JML-NULLITY") }
    }
}
