/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.nodeTypes.NodeWithTokenRange
import io.github.jmltoolkit.lint.rules.LintProblemMeta
import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JmlLintingFacadeTest : TestWithJavaParser() {
    @Test
    fun `nullity problem metadata carries the rule id and location`() {
        val result = parser.parse(
            """
            @NonNullByDefault
            @NullableByDefault
            class Both {
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful, result.problems.toString())
        val problems = JmlLintingFacade(JmlLintingConfig()).lint(listOf(result.result.get()))
        val finding = problems.single { it.message.contains("conflicting default nullity") }

        assertEquals("JML-NULLITY-1", finding.ruleId)
        assertNull(finding.category)
        assertNotNull(finding.location)
        assertTrue(finding.location!!.toRange().orElseThrow().begin.line >= 1)
    }

    @Test
    fun `problem meta create preserves id category and level`() {
        val node = StaticJavaParser.parse("class A {}")

        @Suppress("UNCHECKED_CAST")
        val typed = node as NodeWithTokenRange<Node?>
        val meta = LintProblemMeta("JML-TEST-1", "A test message", LintRule.WARN, "test-category")
        val problem = meta.create(typed)

        assertEquals("JML-TEST-1", problem.ruleId)
        assertEquals("test-category", problem.category)
        assertEquals(LintRule.WARN, problem.level)
        assertEquals("A test message", problem.message)
        assertNotNull(problem.location)
    }

    @Test
    fun `lint sorts problems with null locations last`() {
        val cu = StaticJavaParser.parse("class A {}")
        val range = cu.tokenRange.orElseThrow()
        val nullProblem = LintProblem(LintRule.WARN, "no location", null, null, null, "null-location")
        val locatedProblem = LintProblem(LintRule.WARN, "located", range, null, null, "located")
        val rule = ReportingRule(listOf(nullProblem, locatedProblem))
        val problems = JmlLintingFacade(JmlLintingConfig(), listOf(rule)).lint(listOf(cu))

        assertEquals(listOf("located", "null-location"), problems.map { it.ruleId })
    }

    @Test
    fun `internal rule failure is returned as a problem with cause`() {
        val cu = StaticJavaParser.parse("class A {}")
        val facade = JmlLintingFacade(JmlLintingConfig(), listOf(ThrowingRule()))
        val problems = facade.lint(listOf(cu))

        val failure = problems.single()
        assertEquals(LintRule.ERROR, failure.level)
        assertTrue(failure.message.contains("boom"), "Message should mention the failure: ${failure.message}")
        assertTrue(failure.cause is IllegalStateException, "Cause should be preserved: ${failure.cause}")
        assertEquals("internal", failure.category)
    }

    private class ReportingRule(private val emitted: List<LintProblem>) : LintRule() {
        override fun accept(node: Node) {
            emitted.forEach { problemReporter.report(it) }
        }
    }

    private class ThrowingRule : LintRule() {
        override fun accept(node: Node): Unit = throw IllegalStateException("boom")
    }
}
