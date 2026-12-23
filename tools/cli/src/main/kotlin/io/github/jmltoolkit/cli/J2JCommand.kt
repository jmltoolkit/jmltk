/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context

/**
 * Placeholder command for translating JML constructs into Java code.
 *
 * @author Alexander Weigl
 * @version 1 (09.04.23)
 */
class J2JCommand : CliktCommand("jml2java") {
    override fun help(context: Context): String =
        "Translate JML constructs into Java code (not yet implemented)."

    override fun run(): Unit = throw CliktError("The jml2java command is not yet implemented.", statusCode = 1)
}
