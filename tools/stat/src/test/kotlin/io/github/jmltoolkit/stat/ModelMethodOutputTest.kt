/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.PrintWriter
import java.io.StringWriter

class ModelMethodOutputTest {
    private val parser =
        JavaParser(
            ParserConfiguration().apply {
                setProcessJml(true)
                setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
            }
        )

    private fun parse(code: String): CompilationUnit = parser.parse(code).result.orElseThrow()

    private fun stats(cu: CompilationUnit): Statistics {
        val stats = Statistics()
        JmlStatisticsReporter().visit(cu, stats)
        return stats.summary()
    }

    private fun csv(cu: CompilationUnit, columns: Set<String>? = null): String {
        val stats = Statistics()
        JmlStatisticsReporter().visit(cu, stats)
        val writer = StringWriter()
        val output = StatisticsCsvOutput(PrintWriter(writer), columns)
        output.start()
        output.run(stats, listOf(cu))
        output.end()
        return writer.toString()
    }

    @Test
    fun `model method row is emitted and class totals reconcile`() {
        val cu =
            parse(
                """
                class A {
                    /*@ model int m() { return 1; } @*/
                    int f() { return 1; }
                }
                """.trimIndent()
            )
        val summary = stats(cu)
        val cls = cu.getType(0)
        assertThat(cls.getData(DATA_KEY_STATISTICS).summary()[StatisticKey.TOTAL_METHODS]).isEqualTo(2)
        assertThat(summary[StatisticKey.TOTAL_METHODS]).isEqualTo(2)

        val wrapper = cls.members.first { it is JmlMethodDeclaration } as JmlMethodDeclaration
        val inner = wrapper.methodDeclaration
        assertThat(inner.getData(DATA_KEY_STATISTICS).summary()[StatisticKey.TOTAL_METHODS]).isEqualTo(1)
        assertThat(wrapper.getData(DATA_KEY_STATISTICS).summary()[StatisticKey.TOTAL_METHODS]).isEqualTo(1)

        val csv = csv(cu)
        val lines = csv.lines().filter { it.isNotBlank() }
        val methodRows = lines.filter { it.startsWith("\"c\",") }
        assertThat(methodRows).hasSize(2)
        assertThat(methodRows.any { it.contains("m()") }).isTrue()
        assertThat(methodRows.any { it.contains("f()") }).isTrue()
        val header = lines.first().split(",")
        val totalMethodsColumn = header.indexOf("TOTAL_METHODS")
        val classRow = lines.first { it.startsWith("\"T\",") }
        assertThat(classRow.split(",")[totalMethodsColumn]).isEqualTo("2")
        val methodTotal =
            methodRows.sumOf { row ->
                row.split(",")[totalMethodsColumn].toInt()
            }
        assertThat(methodTotal).isEqualTo(2)
    }

    @Test
    fun `model columns apply to model rows`() {
        val cu =
            parse(
                """
                class A {
                    /*@ model int m() { return 1; } @*/
                    /*@ requires m() > 0; @*/
                    int f() { return 1; }
                }
                """.trimIndent()
            )
        val csv = csv(cu, setOf("MODEL_METHOD_USED_SHARE"))
        assertThat(csv.lines().first()).isEqualTo("TYPE,NAME,MODEL_METHOD_USED_SHARE")
        val modelRow = csv.lines().first { it.contains("m()") }
        assertThat(modelRow).contains("100")
        val classRow = csv.lines().first { it.startsWith("\"T\",") }
        assertThat(classRow).contains("100")
        val allMethods = cu.findAll(MethodDeclaration::class.java)
        assertThat(allMethods).hasSize(2)
    }

    @Test
    fun `model method usage is collected for non-class types`() {
        val cu =
            parse(
                """
                enum E {
                    A;
                    /*@ model int m() { return 1; } @*/
                    /*@ requires m() > 0; @*/
                    int f() { return 1; }
                }
                """.trimIndent()
            )
        val summary = stats(cu)
        assertThat(summary[StatisticKey.totalModelMethods]).isEqualTo(1)
        assertThat(summary[StatisticKey.MODEL_METHOD_USAGES]).isEqualTo(1)
        assertThat(summary[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(0)
        assertThat(summary[StatisticKey.TOTAL_METHODS]).isEqualTo(2)
        val csv = csv(cu)
        val methodRows = csv.lines().filter { it.startsWith("\"c\",") }
        assertThat(methodRows).hasSize(2)
    }
}
