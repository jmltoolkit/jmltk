/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import java.util.concurrent.TimeUnit

/**
 * Environment probe for the Z3 binary.
 *
 * Example:
 * ```
 * if (Z3.z3Installed()) {
 *     // run solver-backed tests
 * }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (28.01.24)
 */
object Z3 {
    private const val PROBE_TIMEOUT_MILLIS = 5_000L
    private const val MAX_DRAINED_CHARS = 8 * 1024

    @Volatile
    private var z3Installed: Boolean? = null

    /**
     * Returns whether `z3` is available on `PATH`. The result is probed once with
     * a direct `z3 --version` process (draining its output and enforcing a timeout)
     * and cached in a thread-safe, volatile field.
     */
    fun z3Installed(): Boolean {
        z3Installed?.let { return it }
        synchronized(this) {
            z3Installed?.let { return it }
            val installed = probe()
            z3Installed = installed
            return installed
        }
    }

    private fun probe(): Boolean = try {
            // Invoke z3 directly (no `sh -c` wrapper): ProcessBuilder resolves the
            // executable against PATH on every platform.
            val process = ProcessBuilder("z3", "--version").redirectErrorStream(true).start()
            val drained = StringBuilder()
            val drainer = Thread({
                try {
                    process.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(4096)
                        while (true) {
                            val n = reader.read(buffer)
                            if (n < 0) break
                            synchronized(drained) {
                                val remaining = MAX_DRAINED_CHARS - drained.length
                                if (remaining > 0) drained.append(buffer, 0, minOf(n, remaining))
                            }
                        }
                    }
                } catch (t: Throwable) {
                    // stream closed after timeout/kill
                }
            }, "z3-installed-probe")
            drainer.isDaemon = true
            drainer.start()
            val finished = process.waitFor(PROBE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                false
            } else {
                drainer.join(500L)
                runCatching { process.exitValue() == 0 }.getOrDefault(false)
            }
        } catch (e: Exception) {
            false
        }
}
