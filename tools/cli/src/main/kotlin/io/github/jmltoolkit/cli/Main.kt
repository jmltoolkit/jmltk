/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.file
import com.github.ajalt.clikt.parameters.types.int
import com.github.javaparser.JavaParser
import com.github.javaparser.JmlTkBuild
import com.github.javaparser.ParseResult
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.Problem
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintProblem
import io.github.jmltoolkit.prettyprinting.PpCommand
import java.io.File
import java.io.FileNotFoundException
import kotlin.jvm.optionals.getOrNull
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val cmd = Main().subcommands(
        J2JCommand(), LintCommand(), PrettyPrintCommand(), PpCommand(), XPathCommand(),
        StatCommand(), WdCommand(), JmlStubCommand(), VcgCommand()
    )
    try {
        cmd.parse(args)
    } catch (e: UsageError) {
        cmd.echoFormattedHelp(e)
        exitProcess(2)
    } catch (e: CliktError) {
        cmd.echoFormattedHelp(e)
        exitProcess(e.statusCode)
    } catch (e: Exception) {
        System.err.println("Error: ${e.message ?: e.javaClass.simpleName}")
        exitProcess(1)
    }
}

/**
 * @author Alexander Weigl
 * @version 1 (12/31/21)
 */
class Main : CliktCommand("jmltk") {
    val showVersion by option("--version", help = "show the version").flag()

    override fun helpEpilog(context: Context): String = super.helpEpilog(context)

    override fun run() {
        if (showVersion) {
            println(JmlTkBuild.PROJECT_VERSION)
        }
    }
}

abstract class FileBasedCommand(name: String) : CliktCommand(name) {
    val activeJmlKeys by option("--jml-key").multiple()
    val verbose by option("--verbose", "-v", help = "Level of verbosity").int().default(1)
    val disableJml by option("--disable-jml").flag()
    val files by argument("").file().multiple()

    fun lint(nodes: Collection<Node>) {
        val lconfig: JmlLintingConfig = createLinterConfiguration()
        val problems = JmlLintingFacade(lconfig).lint(nodes)
        for (problem in problems) {
            report(problem)
        }
    }

    private fun createLinterConfiguration(): JmlLintingConfig = JmlLintingConfig()

    internal var parseFailed: Boolean = false
        private set

    internal fun throwIfParseFailed() {
        if (parseFailed) {
            throw CliktError("Parsing failed", statusCode = 1)
        }
    }

    fun parse(files: List<File>, config: ParserConfiguration): Collection<CompilationUnit> {
        parseFailed = false
        val expanded: MutableList<File> = ArrayList(files.size * 10)
        for (f in files) {
            if (f.isDirectory) {
                expandDirectory(expanded, f)
            } else {
                expanded.add(f)
            }
        }

        return expanded.asSequence().map { parse(it, config) }.map { reportOnError(it) }.filterNotNull().toList()
    }

    private fun reportOnError(it: ParseResult<CompilationUnit>?): CompilationUnit? {
        if (it == null) {
            parseFailed = true
            return null
        }

        val result = it.result.getOrNull()
        if (it.problems.isNotEmpty() || result == null) {
            parseFailed = true
        }
        for (problem in it.problems) {
            report(problem)
        }
        return result
    }

    private fun expandDirectory(target: MutableCollection<File>, dir: File) {
        val files = dir.listFiles()
        if (files != null) {
            for (file in files) {
                if (file.isDirectory) {
                    expandDirectory(target, file)
                } else {
                    if (file.name.endsWith(".java")) {
                        target.add(file)
                    }
                }
            }
        }
    }

    internal fun parse(file: File, configuration: ParserConfiguration): ParseResult<CompilationUnit>? {
        val p = JavaParser(configuration)
        try {
            return p.parse(file)
        } catch (e: FileNotFoundException) {
            parseFailed = true
            report(Problem("File not found", null, e))
            return null
        }
    }

    internal fun createParserConfiguration(
        jmlKeys: List<String> = listOf(),
        disableJml: Boolean = false,
        keepJmlDocs: Boolean = false
    ): ParserConfiguration {
        val config = ParserConfiguration()
        // ParserConfiguration starts with an unconditional empty key pass; clear it so
        // every contract is processed exactly once.
        config.jmlKeys.clear()
        config.setProcessJml(!disableJml)
        config.setKeepJmlDocs(keepJmlDocs)
        if (!disableJml) {
            val normalized = jmlKeys
                .flatMap { it.split(",") }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("key") }
            config.jmlKeys.add(normalized)
        }
        return config
    }

    private fun report(problem: Problem) {
        echo(problem.toString(), err = true)
    }

    private fun report(problem: LintProblem) {
        echo(problem.toString(), err = true)
    }
}
