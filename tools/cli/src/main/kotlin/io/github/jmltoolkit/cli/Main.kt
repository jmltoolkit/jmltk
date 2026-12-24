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
import com.github.javaparser.JavaParser
import com.github.javaparser.JmlTkBuild
import com.github.javaparser.ParseResult
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.Problem
import com.github.javaparser.ast.CompilationUnit
import io.github.jmltoolkit.prettyprinting.PpCommand
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.jvm.optionals.getOrNull
import kotlin.system.exitProcess

/**
 * Entry point of the `jmltk` CLI.
 *
 * Example:
 * ```bash
 * jmltk vcg Example.java --loop-invariant
 * ```
 */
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
 * Top-level `jmltk` command that dispatches to the tool subcommands.
 *
 * Example:
 * ```bash
 * jmltk --help
 * ```
 *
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

/**
 * Expands the given files and directories into a deterministic, sorted list of `.java` files.
 *
 * Directory traversal uses [Files.walkFileTree] without following symlinks, so symlink cycles
 * terminate. Symbolic links are skipped, and unreadable directories are reported through
 * [reportError] instead of silently disappearing.
 *
 * Example:
 * ```kotlin
 * val files = expandInputFiles(listOf(File("src/main/java")))
 * ```
 */
internal fun expandInputFiles(
    files: List<File>,
    reportError: (String) -> Unit = { System.err.println(it) }
): List<File> {
    val expanded = mutableListOf<File>()
    for (input in files) {
        val path = input.toPath()
        if (Files.isDirectory(path)) {
            Files.walkFileTree(
                path,
                object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (!Files.isReadable(dir)) {
                        reportError("Cannot read directory: $dir")
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (!Files.isSymbolicLink(file) && file.fileName.toString().endsWith(".java")) {
                        expanded.add(file.toFile())
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    reportError("Cannot read $file: ${exc.message}")
                    return FileVisitResult.CONTINUE
                }
            }
            )
        } else {
            expanded.add(input)
        }
    }
    return expanded.sortedBy { it.path }
}

/**
 * Base class for commands that parse Java/JML files and share `--jml-key`,
 * `--disable-jml` and positional file arguments.
 *
 * Example:
 * ```bash
 * jmltk stat --jml-key key Example.java
 * ```
 */
abstract class FileBasedCommand(name: String) : CliktCommand(name) {
    val activeJmlKeys by option("--jml-key").multiple()
    val disableJml by option("--disable-jml").flag()
    val files by argument("").file().multiple()

    internal var parseFailed: Boolean = false
        private set

    internal fun throwIfParseFailed() {
        if (parseFailed) {
            throw CliktError("Parsing failed", statusCode = 1)
        }
    }

    internal fun expandFiles(files: List<File>): List<File> {
        parseFailed = false
        return expandInputFiles(files) { message ->
            parseFailed = true
            echo(message, err = true)
        }
    }

    internal fun parseExpanded(expanded: List<File>, config: ParserConfiguration): Collection<CompilationUnit> =
        expanded.asSequence().map { parse(it, config) }.map { reportOnError(it) }.filterNotNull().toList()

    fun parse(files: List<File>, config: ParserConfiguration): Collection<CompilationUnit> =
        parseExpanded(expandFiles(files), config)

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
}
