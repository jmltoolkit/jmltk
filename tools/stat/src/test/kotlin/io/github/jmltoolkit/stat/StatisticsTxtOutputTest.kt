/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Locale

/**
 * Test cases for StatisticsTxtOutput.
 *
 * @author Alexander Weigl
 * @version 1 (8/12/26)
 */
internal class StatisticsTxtOutputTest {
    @Test
    fun testTextAlignsColumnsForLongNames() {
        val writer = StringWriter()
        val output = StatisticsTxtOutput(PrintWriter(writer), null)
        val stats = Statistics()
        stats[StatisticKey.SPEC_LINES] = 1
        output.start()
        output.reportLine("c", "  aVeryLongMethodNameIndeed(int, int)", stats)
        output.end()

        val lines = writer.toString().lines().filter { it.contains("|") }
        val headerPipes = lines[0].indices.filter { lines[0][it] == '|' }
        val rowPipes = lines[2].indices.filter { lines[2][it] == '|' }
        assertThat(rowPipes).isEqualTo(headerPipes)
    }

    @Test
    fun testColumnNamesWithFormatSpecifiersAreRenderedLiterally() {
        val writer = StringWriter()
        val output = StatisticsTxtOutput(PrintWriter(writer), null)
        val stats = Statistics()
        stats[StatisticKeys.lemma("%s")] = 7
        output.start()
        output.reportLine("c", "m()", stats)
        output.end()
        assertThat(writer.toString()).contains("LEMMA_%S")
        assertThat(writer.toString()).contains("7")
    }

    @Test
    fun testRepeatedRunReplacesCollectedRows() {
        val writer = StringWriter()
        val output = StatisticsTxtOutput(PrintWriter(writer), null)
        val stats = Statistics()
        stats[StatisticKey.SPEC_LINES] = 1
        output.start()
        output.run(stats, emptyList())
        output.run(stats, emptyList())
        output.end()

        val lines = writer.toString().lines().filter { it.contains("TOTAL") }
        assertThat(lines).hasSize(1)
    }

    @Test
    fun testFormattingUsesRootLocaleDigits() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            val writer = StringWriter()
            val output = StatisticsTxtOutput(PrintWriter(writer), setOf("SPEC_LINES"))
            val stats = Statistics()
            stats[StatisticKey.SPEC_LINES] = 12345
            output.start()
            output.reportLine("c", "m()", stats)
            output.end()
            assertThat(writer.toString()).contains("12345")
            assertThat(writer.toString()).doesNotContain("١٢٣٤٥")
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun testWithIndentRestoresIndentAfterFailure() {
        val output =
            object : StatisticOutput(null) {
                override fun start() {}

                override fun end() {}

                override fun reportLine(type: String, repr: String, summary: Statistics) {}

                fun failInside() {
                    withIndent { throw IllegalStateException("boom") }
                }

                fun currentIndent(): Int = indent
            }
        assertThrows<IllegalStateException> { output.failInside() }
        assertThat(output.currentIndent()).isEqualTo(0)
    }

    @Test
    fun testLengthyJmlExampleWithComprehensiveFeatures() {
        val code =
            javaClass.getResourceAsStream("/VerifiedBankAccount.java")!!
                .bufferedReader()
                .use { it.readText() }
        val output = parse(code)

        // Verify classes are detected
        assertThat(output).contains("VerifiedBankAccount")
        assertThat(output).contains("InsufficientFundsException")

        // Verify all methods are detected
        assertThat(output).contains("deposit")
        assertThat(output).contains("withdraw")
        assertThat(output).contains("closeAccount")
        assertThat(output).contains("getBalance")
        assertThat(output).contains("getOwner")
        assertThat(output).contains("getOverdraftLimit")
        assertThat(output).contains("getTransactionCount")
        assertThat(output).contains("compareTo")
        assertThat(output).contains("bulkDeposit")
        assertThat(output).contains("availableFunds")
        assertThat(output).contains("setOverdraftLimit")

        // Verify constructor is detected
        assertThat(output).contains("VerifiedBankAccount")

        // Verify table format
        assertThat(output).contains("|")
        assertThat(output).contains("TYPE")
        assertThat(output).contains("NAME")

        // Verify JML-specific statistics are present
        assertThat(output).containsMatch("(?i)(requires|ensures|invariant|pure|ghost|spec)")
        assertThat(output).doesNotContain("Optional")
        assertThat(output).doesNotContain("null")
    }

    // ==================== Helper Methods ====================
    private fun parse(code: String): String {
        val parse = javaParser.parse(code)
        require(parse.isSuccessful) {
            "Parsing failed: ${parse.problems.joinToString()}"
        }

        val cu = parse.result.orElseThrow()

        val global = Statistics()
        cu.accept(JmlStatisticsReporter(), global)

        val stringWriter = StringWriter()
        val writer = PrintWriter(stringWriter)
        val output = StatisticsTxtOutput(writer, null)
        output.start()
        output.run(global, listOf(cu))
        output.end()
        writer.flush()
        return stringWriter.toString()
    }
}
