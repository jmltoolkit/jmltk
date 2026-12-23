/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import java.io.PrintWriter

/**
 * Renders collected statistic rows as a JSON array of objects, escaping keys and string values.
 * Example output:
 * ```json
 * [
 *   {"TYPE": "T", "NAME": " Example", "SPEC_LINES": 1}
 * ]
 * ```
 */
class StatisticsJsonOutput(val out: PrintWriter, statSelect: Set<String>?) : CollectingStatisticOutput(statSelect) {
    override fun start() {}

    override fun end() {
        val keys = columns()
        out.print("[\n")
        rows.forEachIndexed { index, row ->
            val fields =
                keys.map { key ->
                    val value =
                        when (key) {
                            TYPE -> row.type
                            NAME -> row.name
                            else -> row.values[key]
                        }
                    "${jsonValue(key)}: ${jsonValue(value)}"
                }
            out.print("  {")
            out.print(fields.joinToString(", "))
            out.print("}")
            if (index < rows.lastIndex) out.print(",")
            out.print("\n")
        }
        out.print("]\n")
    }
}
