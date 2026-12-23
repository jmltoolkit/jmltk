/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths

/** Thrown when an input file or stdin cannot be read. */
class InputException(message: String) : RuntimeException(message)

/**
 * Reads code from files and stdin (`-`), rejecting an interactive call with no input.
 *
 * ```kotlin
 * InputReader(stdin = { "class A {}" }, terminal = { false }).read(emptyList())
 * ```
 */
class InputReader(
    private val stdin: () -> String = { System.`in`.reader(Charsets.UTF_8).readText() },
    private val terminal: () -> Boolean = { isStdinTerminal() },
) {
    fun read(files: List<File>): List<String> {
        if (files.isEmpty()) {
            if (terminal()) throw InputException("No input files and stdin is a terminal")
            return listOf(readStdin())
        }

        var stdinRead = false
        return files.map { file ->
            if (file.path == "-") {
                if (stdinRead) throw InputException("stdin given more than once")
                stdinRead = true
                readStdin()
            } else {
                try {
                    file.readText(Charsets.UTF_8)
                } catch (e: IOException) {
                    throw InputException("Cannot read ${file.path}: ${e.message}")
                }
            }
        }
    }

    private fun readStdin(): String =
        try {
            stdin()
        } catch (e: IOException) {
            throw InputException("Cannot read stdin: ${e.message}")
        }
}

/**
 * Detects whether stdin is a terminal even when stdout is redirected. `System.console()` becomes
 * `null` if stdout is not a TTY, so probe the stdin descriptor directly on Linux and fall back to
 * `test -t 0` elsewhere. On Windows the `/proc` probe is unavailable, so when `System.console()`
 * is also `null` (stdout redirected) only the shell probe remains; if no `sh` is available that
 * probe fails closed and stdin is treated as non-interactive.
 */
internal fun isStdinTerminal(): Boolean {
    if (System.console() != null) return true
    try {
        val fd0 = Paths.get("/proc/self/fd/0")
        if (Files.isSymbolicLink(fd0)) {
            val target = Files.readSymbolicLink(fd0).toString()
            return target.startsWith("/dev/pts/") || target.startsWith("/dev/tty")
        }
    } catch (_: Exception) {
        // Fall through to the portable probe below.
    }
    return try {
        val process =
            ProcessBuilder("sh", "-c", "test -t 0")
                .redirectInput(ProcessBuilder.Redirect.INHERIT)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        process.waitFor() == 0
    } catch (_: Exception) {
        false
    }
}
