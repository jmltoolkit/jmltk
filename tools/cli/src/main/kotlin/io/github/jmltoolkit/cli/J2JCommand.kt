/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.file
import java.io.File

/**
 * @author Alexander Weigl
 * @version 1 (09.04.23)
 */
class J2JCommand : CliktCommand("jml2java") {
    override fun help(context: Context): String =
        "Submit usage for a given customer and subscription, accepts one usage item"

    private val outputFolder by option("-o", "--output", help = "Output folder of the Java Files")
        .file()
        .default(File("out"))

    private val jjbmcMode by option("--jjbmc", help = "JBMC mode")
    private val files by argument("FILES").file().multiple()
    override fun run(): Unit = throw CliktError("The jml2java command is not yet implemented.")
}
