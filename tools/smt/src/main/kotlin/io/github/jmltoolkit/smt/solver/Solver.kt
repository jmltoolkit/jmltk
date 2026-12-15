/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.solver

import io.github.jmltoolkit.smt.model.SExpr
import java.io.IOException
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.PushbackReader
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.ForkJoinTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * @author Alexander Weigl
 * @version 1 (08.08.22)
 *
 * @param defaultTimeoutMillis fallback deadline used by runs that do not pass an
 *   explicit timeout, so no invocation blocks on the solver forever (0 disables the
 *   fallback).
 */
open class Solver(private val defaultTimeoutMillis: Long = 60_000L) {
    fun runAsync(input: String): ForkJoinTask<SolverAnswer> = ForkJoinPool.commonPool().submit<SolverAnswer> { run(input) }

    @Throws(IOException::class)
    open fun run(input: String): SolverAnswer = run { writer: PrintWriter -> writer.println(input) }

    @Throws(IOException::class)
    protected open fun startSmtSolver(): Process {
        // Invoke the z3 binary directly (no `sh -c` wrapper): ProcessBuilder
        // resolves it against PATH on every OS — `z3.exe` on Windows via the
        // PATH entry added by the CI's SMT setup, `z3` on Linux/macOS.
        return ProcessBuilder("z3", "-smt2", "-in").start()
    }

    @Throws(IOException::class)
    open fun run(query: AppendableTo): SolverAnswer =
        run(query, onForm = null, isCancelled = { false }, timeoutMillis = 0)

    /**
     * Runs [query] on the SMT solver and parses the answer stream incrementally.
     *
     * The deadline — [timeoutMillis] when positive, otherwise this solver's
     * [defaultTimeoutMillis] — is a **wall-clock bound on this call**: the blocking
     * part of the run (writing the query to the solver's stdin and parsing its stdout)
     * happens on a daemon reader thread, and the calling thread waits for it at most
     * until the deadline. A watchdog thread terminates the solver process tree when
     * [isCancelled] becomes true or the deadline elapses (woken on each parsed answer
     * rather than polling, so the deadline is hit exactly); if the process does not die
     * or its stream does not close, the call still returns at the deadline with the
     * answers parsed so far, leaving the daemon reader behind.
     *
     * @param onForm invoked for every top-level S-expression the solver emits (usually
     *   one `sat`/`unsat`/`unknown` verdict per checked condition). Since the stream is
     *   parsed on the reader thread, `onForm` is invoked on that thread, before the
     *   parsed answer is readable through the returned [SolverAnswer].
     * @param isCancelled polled by the watchdog; must return `true` to abort the run.
     * @param timeoutMillis hard deadline for the whole run (0 = use the configured default).
     */
    @Throws(IOException::class)
    open fun run(
        query: AppendableTo,
        onForm: ((SExpr) -> Unit)?,
        isCancelled: () -> Boolean,
        timeoutMillis: Long,
    ): SolverAnswer {
        val p = startSmtSolver()
        val deadlineMillis = if (timeoutMillis > 0) timeoutMillis else defaultTimeoutMillis
        val watchdog = Watchdog(p, isCancelled, deadlineMillis)
        watchdog.start()
        val answers = ArrayList<SExpr>(1024)
        val lock = Any()
        val failure = AtomicReference<Throwable?>(null)
        val reader = Thread({
            try {
                val out = PrintWriter(p.outputStream)
                query.appendTo(out)
                out.close()
                val input = PushbackReader(InputStreamReader(p.inputStream))
                while (true) {
                    val sexpr = try {
                        SExprParser.parse(input)
                    } catch (e: Exception) {
                        // a cancelled/timed-out run may cut the stream mid-form
                        if (watchdog.triggered.get() || isCancelled()) null else throw e
                    }
                    if (sexpr == null) break
                    synchronized(lock) { answers.add(sexpr) }
                    onForm?.invoke(sexpr)
                    watchdog.onProgress()
                }
            } catch (t: Throwable) {
                // a killed process closes its streams: that is not a failure
                if (!watchdog.triggered.get() && !isCancelled()) failure.set(t)
            }
        }, "smt-solver-reader")
        reader.isDaemon = true
        reader.start()
        var timedOut = false
        try {
            if (deadlineMillis > 0) reader.join(deadlineMillis) else reader.join()
            timedOut = reader.isAlive
            if (timedOut) {
                killTree(p)
                reader.join(200)
            }
        } finally {
            watchdog.shutdown()
            killTree(p)
        }
        if (!timedOut && !watchdog.triggered.get() && !isCancelled()) {
            failure.get()?.let { t ->
                when (t) {
                    is IOException -> throw t

                    is RuntimeException -> throw t

                    is Error -> throw t

                    else -> throw RuntimeException(t)
                }
            }
        }
        return SolverAnswer(synchronized(lock) { answers.toList() })
    }

    /**
     * A daemon monitoring the solver process. It kills the process when the caller
     * cancels the run or the deadline is reached — crucial because the main thread
     * may be blocked inside a read on the solver's output stream.
     *
     * The watchdog does not poll: it waits on a [Condition], signalled whenever the
     * solver makes progress (so a fresh cancellation is observed at the next answer)
     * and when [shutdown] is requested; the deadline is handled by the timed await
     * itself. `awaitNanos` releases the lock while waiting, so the run loop can signal
     * freely without contention.
     */
    private class Watchdog(
        private val process: Process,
        private val isCancelled: () -> Boolean,
        timeoutMillis: Long,
    ) {
        /** Set once the watchdog terminated the process (cancellation or timeout). */
        val triggered = AtomicBoolean(false)

        private val lock = ReentrantLock()
        private val stateChanged: Condition = lock.newCondition()
        private var stopRequested = false

        private val thread = Thread {
            val deadline = if (timeoutMillis > 0) {
                System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
            } else {
                Long.MAX_VALUE
            }
            lock.withLock {
                while (true) {
                    // the solver finished on its own, or the run is being torn down
                    if (!process.isAlive || stopRequested) return@Thread
                    if (isCancelled() || System.nanoTime() >= deadline) {
                        triggered.set(true)
                        killTree(process)
                        return@Thread
                    }
                    // event-driven wait: up to the deadline, or until a signal arrives
                    try {
                        stateChanged.awaitNanos(deadline - System.nanoTime())
                    } catch (e: InterruptedException) {
                        return@Thread // shutdown() interrupted us
                    }
                }
            }
        }

        /** Wakes the watchdog so it re-checks cancellation after solver progress. */
        fun onProgress() {
            lock.withLock { stateChanged.signal() }
        }

        fun start() {
            thread.isDaemon = true
            thread.start()
        }

        fun shutdown() {
            lock.withLock {
                stopRequested = true
                stateChanged.signal()
            }
            thread.interrupt()
        }
    }
}

/** Hard-kills the solver process. z3 is spawned directly (no shell wrapper), so it is the only process. */
private fun killTree(process: Process) {
    runCatching { process.descendants().forEach { runCatching { it.destroyForcibly() } } }
    runCatching { process.destroyForcibly() }
}
