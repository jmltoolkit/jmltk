/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Paths
import java.util.Locale

class ProcessTreeTest {
    @Test
    fun `terminating a process tree kills descendants too`() {
        val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val parent = ProcessBuilder(java, "-cp", classpath, SpawnChildMain::class.java.name)
            .redirectErrorStream(true)
            .start()
        val childPid = try {
            // The child JVM may print banners to stdout before our line (for
            // example "Picked up JAVA_TOOL_OPTIONS: ..." on CircleCI), so scan
            // for the marker instead of trusting the first line.
            val reader = parent.inputStream.bufferedReader()
            generateSequence { reader.readLine() }
                .map { it.substringAfter(PID_PREFIX, "").trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.toLong()
                ?: throw AssertionError("child process never reported its pid")
        } catch (e: Throwable) {
            parent.destroyForcibly()
            throw e
        }
        val child = ProcessHandle.of(childPid).orElseThrow()
        assertTrue(child.isAlive, "child process $childPid should be running before termination")

        terminateProcessTree(parent)

        assertFalse(parent.isAlive, "parent process should be terminated")
        assertFalse(child.isAlive, "descendant process $childPid should be terminated")
    }
}

const val PID_PREFIX = "SPAWNED_PID "

object SpawnChildMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val windows = System.getProperty("os.name", "").lowercase(Locale.ROOT).contains("win")
        val command = if (windows) {
            listOf("ping", "-n", "31", "127.0.0.1")
        } else {
            listOf("sleep", "30")
        }
        val child = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        println(PID_PREFIX + child.pid())
        System.out.flush()
        child.waitFor()
    }
}
