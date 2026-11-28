/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.body.MethodDeclaration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SpecLinesTest {
    @Test
    fun `counts contract lines once`() {
        val cu = parse(
            """
            class A {
                /*@ requires x > 0;
                    ensures \result > 0;
                @*/
                int f(int x) { return x; }
            }
            """.trimIndent()
        )
        val global = computeStatistics(cu)
        assertThat(global[StatisticKey.SPEC_LINES]).isEqualTo(3)

        val method = cu.findFirst(MethodDeclaration::class.java).get()
        val methodStats = method.getData(DATA_KEY_STATISTICS).summary()
        assertThat(methodStats[StatisticKey.SPEC_LINES]).isEqualTo(3)
    }

    @Test
    fun `does not double count nested clauses or class expressions`() {
        val cu = parse(
            """
            class A {
                /*@ invariant x >= 0; @*/
                int x;
                /*@ requires x > 0;
                    ensures \result > 0;
                @*/
                int f(int x) {
                    /*@ assert x > 0; @*/
                    return x;
                }
            }
            """.trimIndent()
        )
        assertThat(computeStatistics(cu)[StatisticKey.SPEC_LINES]).isEqualTo(5)
    }

    @Test
    fun `does not count model method wrappers and bodies as class spec lines`() {
        val cu = parse(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    model int m() { return 1; }
                @*/
            }
            """.trimIndent()
        )
        assertThat(computeStatistics(cu)[StatisticKey.SPEC_LINES]).isEqualTo(4)
    }

    @Test
    fun `identical methods in different types keep separate line counts`() {
        val cu = parse(
            """
            class A {
                /*@ requires x > 0; @*/
                int f(int x) { return x; }
            }
            class B {
                /*@ requires x > 0; @*/
                int f(int x) { return x; }
            }
            """.trimIndent()
        )
        assertThat(computeStatistics(cu)[StatisticKey.SPEC_LINES]).isEqualTo(2)
        val methods = cu.findAll(MethodDeclaration::class.java)
        assertThat(methods).hasSize(2)
        methods.forEach { method ->
            assertThat(method.getData(DATA_KEY_STATISTICS).summary()[StatisticKey.SPEC_LINES]).isEqualTo(1)
        }
    }

    private fun parse(code: String) =
        com.github.javaparser.JavaParser(
            com.github.javaparser.ParserConfiguration().apply {
                setProcessJml(true)
                setKeepJmlDocs(true)
            }
        ).parse(code).result.orElseThrow()

    private fun computeStatistics(cu: com.github.javaparser.ast.CompilationUnit): Statistics {
        val stats = Statistics()
        JmlStatisticsReporter().visit(cu, stats)
        return stats.summary()
    }
}
