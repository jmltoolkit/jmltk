/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertTrue
import java.nio.file.Path
import java.util.concurrent.TimeUnit

internal val testJvmExports = listOf(
    "--add-exports",
    "jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
    "--add-exports",
    "jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED",
    "--add-exports",
    "jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED",
    "--add-exports",
    "jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED",
    "--add-exports",
    "jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED",
)

internal data class CliRun(val exitCode: Int, val stdout: String, val stderr: String)

internal fun runCliProcess(vararg args: String, timeoutSeconds: Long = 120): CliRun {
    val javaHome = System.getProperty("java.home") ?: error("java.home not set")
    val java = Path.of(javaHome, "bin", "java").toString()
    val classpath = System.getProperty("java.class.path") ?: error("java.class.path not set")
    val process = ProcessBuilder(
        listOf(java, "-cp", classpath, "--enable-native-access=ALL-UNNAMED") + testJvmExports +
            listOf("io.github.jmltoolkit.cli.MainKt") + args
    ).start()
    val stdout = StringBuilder()
    val stderr = StringBuilder()
    val outReader = Thread { process.inputStream.bufferedReader().forEachLine { stdout.append(it).append('\n') } }
    val errReader = Thread { process.errorStream.bufferedReader().forEachLine { stderr.append(it).append('\n') } }
    outReader.start()
    errReader.start()
    val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
    if (!finished) process.destroyForcibly()
    outReader.join(5_000)
    errReader.join(5_000)
    assertTrue(finished, "CLI timed out after ${timeoutSeconds}s: ${args.joinToString(" ")}")
    return CliRun(process.exitValue(), stdout.toString(), stderr.toString())
}
