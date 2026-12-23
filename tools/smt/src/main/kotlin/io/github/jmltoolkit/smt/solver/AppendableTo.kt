/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.solver

import java.io.PrintWriter

/**
 * Writes an SMT-LIB script to the solver's stdin.
 *
 * Example:
 * ```
 * val query: AppendableTo = AppendableTo { writer -> writer.println("(check-sat)") }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (08.08.22)
 */
fun interface AppendableTo {
    fun appendTo(writer: PrintWriter)
}
