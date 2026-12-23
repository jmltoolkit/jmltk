/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import io.github.jmltoolkit.vcg.CallStrategy
import io.github.jmltoolkit.vcg.LoopStrategy
import io.github.jmltoolkit.vcg.VerificationMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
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
    fun `vcg option mapping applies policies and flags`() {
        val defaults = VcgCommand.mapVcgOptions()
        assertEquals(VerificationMode.BOUNDED, defaults.mode)
        assertEquals(LoopStrategy.UNROLL, defaults.defaultLoopStrategy)
        assertEquals(10, defaults.defaultUnrollDepth)
        assertEquals(CallStrategy.CONTRACT, defaults.defaultCallStrategy)
        assertTrue(defaults.checkUnwinding)
        assertTrue(defaults.checkNull)
        assertTrue(defaults.checkDivision)
        assertTrue(defaults.checkIndex)
        assertTrue(defaults.checkCast)
        assertTrue(defaults.checkNegativeArraySize)
        assertTrue(defaults.checkStringIndex)
        assertFalse(defaults.checkOverflow)

        val none = VcgCommand.mapVcgOptions(checksPolicy = "none")
        assertFalse(none.checkNull)
        assertFalse(none.checkDivision)
        assertFalse(none.checkOverflow)
        val noneWithNull = VcgCommand.mapVcgOptions(checksPolicy = "none", checkNull = true)
        assertTrue(noneWithNull.checkNull)
        assertFalse(noneWithNull.checkDivision)

        val all = VcgCommand.mapVcgOptions(checksPolicy = "all")
        assertTrue(all.checkOverflow && all.checkNull && all.checkDivision && all.checkIndex)
        assertTrue(all.checkCast && all.checkNegativeArraySize && all.checkStringIndex)

        val strict = VcgCommand.mapVcgOptions(
            unbounded = true,
            invariant = true,
            unroll = 3,
            allowUnrefinedCalls = true,
            noUnwindingCheck = true,
            checkOverflow = true,
        )
        assertEquals(VerificationMode.UNBOUNDED, strict.mode)
        assertEquals(LoopStrategy.INVARIANT, strict.defaultLoopStrategy)
        assertEquals(3, strict.defaultUnrollDepth)
        assertTrue(strict.allowUnrefinedCalls)
        assertFalse(strict.checkUnwinding)
        assertTrue(strict.checkOverflow)
    }

    @Test
    fun `verification failure policy pins unknown handling`() {
        assertNull(VcgCommand.verificationFailureMessage(failed = 0, unknown = 0, failOnUnknown = false))
        assertNull(VcgCommand.verificationFailureMessage(failed = 0, unknown = 0, failOnUnknown = true))
        assertNull(VcgCommand.verificationFailureMessage(failed = 0, unknown = 2, failOnUnknown = false))
        assertEquals(
            "verification failed: 2 failing condition(s)",
            VcgCommand.verificationFailureMessage(failed = 2, unknown = 1, failOnUnknown = false)
        )
        assertEquals(
            "verification failed: 3 unknown condition(s)",
            VcgCommand.verificationFailureMessage(failed = 0, unknown = 3, failOnUnknown = true)
        )
        assertEquals(
            "verification failed: 2 failing condition(s)",
            VcgCommand.verificationFailureMessage(failed = 2, unknown = 3, failOnUnknown = true)
        )
    }

    @Test
    fun `source-root rejects files`() {
        val notADirectory = temp.resolve("NotADir.java")
        notADirectory.writeText("class NotADir {}")
        val input = temp.resolve("Input.java")
        input.writeText("class Input {}")

        val result = runCliProcess("vcg", "--source-root", notADirectory.toString(), input.toString())

        assertTrue(result.exitCode != 0, "file --source-root was accepted: ${result.stdout}")
        assertTrue(result.stderr.contains("--source-root"), result.stderr)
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
