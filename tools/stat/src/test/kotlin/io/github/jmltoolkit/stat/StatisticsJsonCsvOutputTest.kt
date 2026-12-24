/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.PrintWriter
import java.io.StringWriter

class StatisticsJsonCsvOutputTest {
    private fun stats(): Statistics {
        val s = Statistics()
        s[StatisticKey.SPEC_LINES] = 3
        s[StatisticKey.totalModelMethods] = 2
        s[StatisticKey.UNUSED_MODEL_METHODS] = 1
        s[StatisticKey.REQUIRES_DISJUNCTS] = 2
        return s
    }

    private fun renderJson(columns: Set<String>? = null): String {
        val sw = StringWriter()
        val out = StatisticsJsonOutput(PrintWriter(sw), columns)
        out.start()
        out.reportLine("C", "A \"quoted\", name", stats())
        out.end()
        return sw.toString()
    }

    @Test
    fun `json contains selected columns and escapes names`() {
        val json = renderJson(setOf("SPEC_LINES"))
        assertThat(json).isEqualTo(
            "[\n  {\"TYPE\": \"C\", \"NAME\": \"A \\\"quoted\\\", name\", \"SPEC_LINES\": 3}\n]\n"
        )
        assertThat(json).doesNotContain("REQUIRES_DISJUNCTS")
    }

    @Test
    fun `json derives used model share`() {
        val json = renderJson(null)
        assertThat(json).contains("\"MODEL_METHOD_USED_SHARE\": 50")
    }

    @Test
    fun `csv quotes fields and keeps type and name`() {
        val sw = StringWriter()
        val out = StatisticsCsvOutput(PrintWriter(sw), setOf("SPEC_LINES"))
        out.start()
        out.reportLine("C", "A, B", stats())
        out.end()
        assertThat(sw.toString()).isEqualTo(
            "TYPE,NAME,SPEC_LINES\n\"C\",\"A, B\",3\n"
        )
    }

    @Test
    fun `json escapes object keys from parameterized statistics`() {
        val stats = Statistics()
        stats[StatisticKeys.lemma("A\"B")] = 1
        val sw = StringWriter()
        val out = StatisticsJsonOutput(PrintWriter(sw), null)
        out.start()
        out.reportLine("T", "A", stats)
        out.end()
        val json = sw.toString()
        assertThat(json).contains("\"LEMMA_A\\\"B\": 1")
    }

    @Test
    fun `csv escapes header names containing separators and quotes`() {
        val stats = Statistics()
        stats[StatisticKeys.lemma("A,B\"C")] = 1
        val sw = StringWriter()
        val out = StatisticsCsvOutput(PrintWriter(sw), null)
        out.start()
        out.reportLine("T", "A", stats)
        out.end()
        val lines = sw.toString().lines()
        assertThat(lines.first()).contains("\"LEMMA_A,B\"\"C\"")
        assertThat(lines.first().split(",\"LEMMA_").size).isEqualTo(2)
    }
}
