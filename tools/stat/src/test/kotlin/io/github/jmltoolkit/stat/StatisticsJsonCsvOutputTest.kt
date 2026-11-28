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
        assertThat(json).contains("\"TYPE\": \"C\"")
        assertThat(json).contains("\"NAME\": \"A \\\"quoted\\\", name\"")
        assertThat(json).contains("\"SPEC_LINES\": 3")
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
}
