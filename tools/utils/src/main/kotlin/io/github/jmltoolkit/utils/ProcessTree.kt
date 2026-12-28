/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import java.util.concurrent.TimeUnit

/**
 * Terminates a process tree started by [ProcessBuilder], including descendants that the
 * parent spawned (for example a child JVM spawning `z3` on Windows).
 *
 * The descendants are snapshotted and killed before the parent because Java's
 * [Process.destroyForcibly] terminates only the direct process; once the parent exits its
 * children are reparented and can no longer be found through [Process.descendants].
 * Waiting a bounded time for the tree to disappear avoids leaving zombie or still-running
 * solver processes behind between tests.
 *
 * Example:
 * ```kotlin
 * val process = ProcessBuilder("jmltk", "vcg", "Example.java").start()
 * terminateProcessTree(process)
 * ```
 */
fun terminateProcessTree(process: Process, waitMillis: Long = 5_000L) {
    val descendants = runCatching { process.descendants().toList() }.getOrDefault(emptyList())
    for (descendant in descendants.asReversed()) {
        try {
            descendant.destroyForcibly()
        } catch (_: Throwable) {
            // already gone or not ours to kill
        }
    }
    try {
        process.destroyForcibly()
    } catch (_: Throwable) {
        // already gone
    }

    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis.coerceAtLeast(0))
    while ((process.isAlive || descendants.any { it.isAlive }) && System.nanoTime() < deadline) {
        try {
            Thread.sleep(10)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            break
        }
    }
}
