/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CliErrorHandlingTest {
    @TempDir
    lateinit var temp: Path

    private fun runCli(vararg args: String): CliRun = runCliProcess(*args, timeoutSeconds = 60)

    @Test
    fun `malformed JML reports problems on stderr and exits nonzero`() {
        val file = temp.resolve("Broken.java")
        file.writeText(
            """
            class Broken {
                /*@ requires ; @*/
                void f() {}
            }
            """.trimIndent()
        )
        val result = runCli("stat", file.toString())
        assertNotEquals(0, result.exitCode, "stdout=${result.stdout}\nstderr=${result.stderr}")
        assertTrue(result.stderr.contains("Problem"), "expected parse problems on stderr: ${result.stderr}")
        assertFalse(result.stderr.contains("Exception in thread"), result.stderr)
        assertFalse(result.stdout.contains("TOTAL"), "partial AST must not be reported as a success: ${result.stdout}")
    }

    @Test
    fun `malformed Java reports problems on stderr and exits nonzero`() {
        val file = temp.resolve("Broken.java")
        file.writeText("class Broken { void f( ) }")
        val result = runCli("vcg", file.toString())
        assertNotEquals(0, result.exitCode, "stdout=${result.stdout}\nstderr=${result.stderr}")
        assertTrue(result.stderr.isNotBlank(), "expected diagnostics on stderr")
        assertFalse(result.stderr.contains("Exception in thread"), result.stderr)
        assertFalse(result.stdout.contains("conditions") || result.stderr.contains("conditions"), "partial AST was processed: ${result.stdout}")
    }

    @Test
    fun `missing input exits nonzero`() {
        val result = runCli("vcg")
        assertNotEquals(0, result.exitCode, "stdout=${result.stdout}\nstderr=${result.stderr}")
        val stat = runCli("stat")
        assertNotEquals(0, stat.exitCode, "stdout=${stat.stdout}\nstderr=${stat.stderr}")
    }
}
