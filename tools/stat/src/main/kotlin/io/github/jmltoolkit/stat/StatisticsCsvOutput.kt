/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import java.io.PrintWriter

/**
 * Renders collected statistic rows as CSV with a header row, quoting header names and fields that
 * contain separators, quotes or line breaks. Example:
 * ```csv
 * TYPE,NAME,SPEC_LINES
 * "T"," Example",1
 * ```
 */
class StatisticsCsvOutput(val out: PrintWriter, statSelect: Set<String>?) : CollectingStatisticOutput(statSelect) {
    override fun start() {}

    override fun end() {
        val keys = columns()
        out.print(keys.joinToString(",") { csvHeaderValue(it) })
        out.print("\n")
        rows.forEach { row ->
            val cells =
                keys.map { key ->
                    when (key) {
                        TYPE -> csvValue(row.type)
                        NAME -> csvValue(row.name)
                        else -> csvValue(row.values[key])
                    }
                }
            out.print(cells.joinToString(","))
            out.print("\n")
        }
    }
}
