/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class VcgCommandTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `directory inputs become solver roots and explicit roots are included`() {
        val inputDir = temp.resolve("src").apply { createDirectories() }
        val otherDir = temp.resolve("other").apply { createDirectories() }
        val file = inputDir.resolve("A.java").apply { writeText("class A {}") }

        val roots = VcgCommand.sourceRoots(
            expandedFiles = listOf(file.toFile()),
            directoryInputs = listOf(inputDir.toFile()),
            explicitRoots = listOf(otherDir),
        )

        assertTrue(roots.any { it == inputDir.toAbsolutePath().normalize() }, roots.toString())
        assertTrue(roots.any { it == otherDir.toAbsolutePath().normalize() }, roots.toString())
    }

    @Test
    fun `packaged source file resolves its sibling type`() {
        val root = temp.resolve("src")
        val pkg = root.resolve("com/example")
        pkg.createDirectories()
        val helper = pkg.resolve("Helper.java")
        helper.writeText(
            """
            package com.example;
            class Helper { int one() { return 1; } }
            """.trimIndent()
        )
        val widget = pkg.resolve("Widget.java")
        widget.writeText(
            """
            package com.example;
            class Widget {
                Helper helper;
                /*@ requires true; @*/
                int use() { return helper.one(); }
            }
            """.trimIndent()
        )

        val solvers = VcgCommand.combinedTypeSolvers(
            expandedFiles = listOf(widget.toFile()),
            directoryInputs = emptyList(),
            explicitRoots = emptyList(),
            classPath = emptyList(),
        )
        val config = ParserConfiguration()
        config.setProcessJml(true)
        config.jmlKeys.clear()
        config.jmlKeys.add(listOf("key"))
        config.setSymbolResolver(JavaSymbolSolver(solvers))
        val parseResult = JavaParser(config).parse(widget)
        assertTrue(parseResult.isSuccessful, parseResult.problems.toString())
        val field = parseResult.result.get().findFirst(FieldDeclaration::class.java).orElseThrow()
        val resolved = field.getElementType().asClassOrInterfaceType().resolve()
        assertEquals("com.example.Helper", resolved.describe())
    }

    @Test
    fun `source-root option is accepted`() {
        val root = temp.resolve("empty-src").apply { createDirectories() }
        val file = root.resolve("Empty.java")
        file.writeText("class Empty {}")

        val result = runCliProcess("vcg", "--source-root", root.toString(), file.toString())

        assertEquals(0, result.exitCode, result.stderr)
        assertTrue(result.stdout.contains("0 conditions, 0 failing"), result.stdout)
    }
}
