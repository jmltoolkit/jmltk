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
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import io.github.jmltoolkit.jmlstub.StubConfig
import io.github.jmltoolkit.jmlstub.StubGenerator
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Command for generating and combining JML stub files.
 *
 * Generation: Reads Java class files and generates Java stubs using JavaParser AST.
 * Combination: Merges multiple JML specifications into unified specifications.
 *
 * @author Alexander Weigl
 * @version 1 (7/19/26)
 */
class JmlStubCommand : CliktCommand(name = "stubby") {

    override fun help(context: Context): String =
        "Generate Java stubs from class files, JRE classes. Is able to create an effective JML specifications folder"

    private val outputDir by option("-o", "--output", help = "Output directory for generated stubs")
        .path()
        .default(Path("stubs"))

    private val merge by option(
        "--merge",
        help = "Methods/classes given in this set are merged. Normally, the first one wins."
    ).multiple()

    private val classes by option("--class").multiple().help("specifies a list of classes using fqn")

    private val jmlKeys by option(
        "--jml-key",
        help = "JML comment keys enabled while parsing (repeatable, comma-separated allowed)"
    ).multiple()

    private val files by argument("FILES").path(mustExist = true, mustBeReadable = true).multiple()

    override fun run() {
        if (files.isEmpty()) {
            throw CliktError("No input files specified", statusCode = 1)
        }
        val config = StubConfig(
            outputDir = outputDir,
            files = files,
            jreClasses = classes,
            mergeClasses = merge,
            jmlKeys = jmlKeys
                .flatMap { it.split(",") }
                .map { it.trim() }
                .filter { it.isNotEmpty() },
        )
        val generator = StubGenerator(config)
        validateInputs(generator)

        echo("Generating stubs for ${files.size} files...")

        val stubs = try {
            generator.call()
        } catch (e: Exception) {
            throw CliktError(e.message ?: "Stub generation failed", statusCode = 1)
        }
        if (stubs.isEmpty()) {
            throw CliktError("No stub types generated from the given inputs", statusCode = 1)
        }

        outputDir.createDirectories()
        val outputs = stubs.map { cu ->
            val type = cu.primaryType.orElse(null) ?: cu.types().firstOrNull()
                ?: throw CliktError("Generated stub has no top-level type: ${cu.packageDeclaration.map { it.nameAsString }.orElse("<default package>")}")
            val filename = type.nameAsString
            val packageName = cu.packageDeclaration.orElse(null)?.nameAsString
            val packageDir = packageName?.split('.')?.filter { it.isNotEmpty() }
                ?.fold(outputDir) { dir, segment -> dir.resolve(segment) }
                ?: outputDir
            packageDir.resolve("$filename.java") to cu.toString()
        }.sortedBy { it.first.toString() }

        outputs.forEach { (outputFile, content) ->
            outputFile.parent?.createDirectories()
            outputFile.writeText(content)
            echo("Generated: ${outputFile.toAbsolutePath()}")
        }

        echo("Successfully generated ${outputs.size} stub files")
    }

    private fun validateInputs(generator: StubGenerator) {
        var failed = false
        val javaFiles = expandInputFiles(files.map { it.toFile() }) { message ->
            echo(message, err = true)
            failed = true
        }.filter { it.isFile && it.name.endsWith(".java") }
        for (file in javaFiles) {
            // Uses the generator's parser configuration and caches the result for call().
            val result = generator.parseJavaFile(file.toPath())
            if (result.problems.isNotEmpty()) failed = true
            result.problems.forEach { echo(it.toString(), err = true) }
            val unit = result.result.orElse(null)
            if (result.problems.isEmpty() && (unit == null || unit.types().isEmpty())) {
                echo("${file.path}: no top-level type declaration found", err = true)
                failed = true
            }
        }
        if (failed) {
            throw CliktError("Parsing failed", statusCode = 1)
        }
    }
}
