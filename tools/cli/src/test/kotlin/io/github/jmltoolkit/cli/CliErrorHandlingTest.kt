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
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CliErrorHandlingTest {
    @TempDir
    lateinit var temp: Path

    private class Result(val exitCode: Int, val stdout: String, val stderr: String)

    private fun runCli(vararg args: String): Result {
        val javaHome = System.getProperty("java.home") ?: error("java.home not set")
        val java = Path.of(javaHome, "bin", "java").toString()
        val classpath = System.getProperty("java.class.path") ?: error("java.class.path not set")
        val process = ProcessBuilder(
            listOf(java, "-cp", classpath, "--enable-native-access=ALL-UNNAMED", "io.github.jmltoolkit.cli.MainKt") + args
        ).start()
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val outReader = Thread { process.inputStream.bufferedReader().forEachLine { stdout.append(it).append('\n') } }
        val errReader = Thread { process.errorStream.bufferedReader().forEachLine { stderr.append(it).append('\n') } }
        outReader.start()
        errReader.start()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "CLI timed out")
        outReader.join(5_000)
        errReader.join(5_000)
        return Result(process.exitValue(), stdout.toString(), stderr.toString())
    }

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
