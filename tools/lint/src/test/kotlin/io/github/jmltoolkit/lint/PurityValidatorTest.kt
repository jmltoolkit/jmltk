/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PurityValidatorTest : TestWithJavaParser() {
    @Test
    fun `ghost set statement with pure right hand side is accepted`() {
        val findings = purityProblems(
            """
            class A {
                int rep;
                void m(int x) {
                    //@ set rep = x;
                }
            }
            """.trimIndent()
        )
        assertTrue(findings.isEmpty(), "Ghost set statements must be accepted, got: $findings")
    }

    @Test
    fun `ghost set statement checks right hand side purity`() {
        val findings = purityProblems(
            """
            class A {
                int rep;
                void sideEffect() {}
                void m() {
                    //@ set rep = sideEffect();
                }
            }
            """.trimIndent()
        )
        val finding = findings.single()
        assertTrue(finding.contains("might not be pure"), "Expected impure RHS finding, got: $findings")
    }

    @Test
    fun `assignment clause reports a meaningful reason`() {
        val findings = purityProblems(
            """
            class A {
                //@ requires x = 2;
                void m(int x) {}
            }
            """.trimIndent()
        )
        val finding = findings.single()
        assertTrue(finding.contains("assignments are not pure"), "Expected assignment reason, got: $finding")
        assertFalse(finding.contains("null"), "Assignment reason must not contain null, got: $finding")
    }

    @Test
    fun `unresolved method call does not abort purity checks`() {
        val findings = purityProblems(
            """
            class A {
                //@ requires missing() > 0;
                //@ requires x++ > 0;
                void m(int x) {}
            }
            """.trimIndent()
        )
        assertTrue(findings.size >= 2, "Expected both clauses to be checked, got: $findings")
        assertTrue(
            findings.any { it.contains("might not be pure") },
            "Expected unresolved call to be reported as possibly impure, got: $findings",
        )
        assertTrue(
            findings.any { it.contains("increment") },
            "Expected following increment clause to be checked, got: $findings",
        )
    }

    @Test
    fun `signals clause expression is checked for purity`() {
        val findings = purityProblems(
            """
            class A {
                void impure() {}
                //@ signals (Exception e) impure() > 0;
                void m() {}
            }
            """.trimIndent()
        )
        val finding = findings.single()
        assertTrue(finding.contains("might not be pure"), "Expected impure signals expression, got: $findings")
    }

    private fun purityProblems(code: String): List<String> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .map { it.message }
            .filter { it.contains("must be pure") }
    }
}
