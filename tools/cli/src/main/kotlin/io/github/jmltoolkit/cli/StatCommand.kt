/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.enum
import com.github.javaparser.ast.CompilationUnit
import io.github.jmltoolkit.stat.CollectingStatisticOutput
import io.github.jmltoolkit.stat.JmlStatisticsReporter
import io.github.jmltoolkit.stat.NAME
import io.github.jmltoolkit.stat.TYPE
import io.github.jmltoolkit.stat.Statistics
import io.github.jmltoolkit.stat.StatisticsCsvOutput
import io.github.jmltoolkit.stat.StatisticsJsonOutput
import io.github.jmltoolkit.stat.StatisticsTxtOutput
import java.io.PrintWriter

/**
 * Command for computing and printing JML statistics.
 *
 * Reports coverage, complexity, quality indicators, and size metrics.
 *
 * @author Alexander Weigl
 * @version 1 (7/19/26)
 */
class StatCommand : FileBasedCommand("stat") {
    enum class OutputFormat {
        TEXT,
        JSON,
        CSV,
        XML
    }

    override fun help(context: Context): String = "Print statistics on JML specifications"

    val textOutput by option(
        "-t", "--target",
        help = "Output in user specified format"
    ).enum<OutputFormat>(true).default(OutputFormat.TEXT)

    val selectedColumns by option(
        "--column", "-c",
        help = "Specifies the attribute to report on"
    ).multiple()

    override fun run() {
        if (files.isEmpty()) {
            throw CliktError("No input files specified", statusCode = 1)
        }
        val config = createParserConfiguration(activeJmlKeys, disableJml, keepJmlDocs = true)

        val nodes: Collection<CompilationUnit> = parse(files, config)
        throwIfParseFailed()

        // Compute statistics by visiting each compilation unit
        val rootStats = Statistics()
        val reporter = JmlStatisticsReporter()
        for (node in nodes) {
            reporter.visit(node, rootStats)
        }

        val columns =
            selectedColumns
                .flatMap { it.split(",") }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
                .takeIf { it.isNotEmpty() }

        val writer = PrintWriter(System.out)

        fun runOutput(output: io.github.jmltoolkit.stat.StatisticOutput) {
            output.start()
            output.run(rootStats, nodes.toList())
            output.end()
        }

        when (textOutput) {
            OutputFormat.TEXT -> runOutput(StatisticsTxtOutput(writer, columns))
            OutputFormat.JSON -> runOutput(StatisticsJsonOutput(writer, columns))
            OutputFormat.CSV -> runOutput(StatisticsCsvOutput(writer, columns))
            OutputFormat.XML -> runOutput(StatisticsXmlOutput(writer, columns))
        }
        writer.flush()
    }
}

/** Renders collected statistic rows as XML, honouring the selected columns. */
private class StatisticsXmlOutput(
    private val out: PrintWriter,
    statSelect: Set<String>?
) : CollectingStatisticOutput(statSelect) {
    override fun start() {
        out.print("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<statistics>\n")
    }

    override fun end() {
        val keys = columns().filter { it != TYPE && it != NAME }
        rows.forEach { row ->
            out.print("  <row type=\"${xmlEscape(row.type)}\" name=\"${xmlEscape(row.name)}\">\n")
            keys.forEach { key ->
                val value = row.values[key]?.let { textValue(key, it) } ?: ""
                out.print("    <column name=\"${xmlEscape(key)}\" value=\"${xmlEscape(value)}\"/>\n")
            }
            out.print("  </row>\n")
        }
        out.print("</statistics>\n")
    }

    private fun xmlEscape(value: String): String = buildString {
        for (c in value) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }
}
