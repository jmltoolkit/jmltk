/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context

/**
 * Placeholder command for evaluating XPath queries over Java/JML files.
 *
 * @author Alexander Weigl
 * @version 1 (09.04.23)
 */
class XPathCommand : CliktCommand(name = "xpath") {
    override fun help(context: Context): String =
        "Evaluate XPath queries on Java/JML files (not yet implemented)."

    override fun run(): Unit = throw CliktError("The xpath command is not yet implemented.", statusCode = 1)
}
