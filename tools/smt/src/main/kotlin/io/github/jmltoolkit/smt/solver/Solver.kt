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
 * A running solver process terminated with a non-zero exit status (and not because
 * the run was cancelled or timed out).
 *
 * @property exitCode the solver process exit status (non-zero)
 * @property stderr the captured standard error output of the solver
 */
class SolverExecutionException(
    message: String,
    val exitCode: Int,
    val stderr: String,
) : IOException(message)

/**
 * Runs SMT queries through an external solver process (Z3 by default).
 *
 * Example:
 * ```
 * val solver = Solver()
 * val answer = solver.run("(assert (= 1 1)) (check-sat)")
 * answer.expectSat().consume()
 * ```
 *
 * @param defaultTimeoutMillis fallback deadline used by runs that do not pass an
 *   explicit timeout, so no invocation blocks on the solver forever (0 disables the
 *   fallback).
 *
 * @author Alexander Weigl
 * @version 1 (08.08.22)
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
     * [defaultTimeoutMillis] — is a **wall-clock bound on this call** and is passed
     * to the watchdog resolved (never as the raw `0` sentinel). The blocking part of
     * the run happens on daemon threads: one writing the query to the solver's stdin
     * (closing stdin in a `finally` block), one concurrently parsing stdout, and one
     * draining stderr so a stderr-heavy solver can never deadlock on a full pipe.
     * The calling thread waits for the reader at most until the deadline.
     *
     * A watchdog terminates the solver process tree when [isCancelled] becomes true
     * or the deadline elapses. When either event aborts the run, the returned
     * [SolverAnswer] carries the parsed answers so far and a non-[SolverAnswer.Status.COMPLETE]
     * status ([SolverAnswer.Status.TIMEOUT] or [SolverAnswer.Status.CANCELLED]);
     * otherwise its status is [SolverAnswer.Status.COMPLETE]. A solver process that
     * exits non-zero without cancellation/timeout raises [SolverExecutionException]
     * carrying the exit code and captured stderr; reader/writer failures are raised
     * with the captured stderr appended to the diagnostics.
     *
     * @param onForm invoked for every top-level S-expression the solver emits (usually
     *   one `sat`/`unsat`/`unknown` verdict per checked condition). Since the stream is
     *   parsed on the reader thread, `onForm` is invoked on that thread, before the
     *   parsed answer is readable through the returned [SolverAnswer]. No `onForm`
     *   invocation starts after `run` returns (an in-flight one finishes before the
     *   return, so a blocking `onForm` delays `run`'s return and is not interrupted by
     *   the deadline); the abandoned reader of an aborted run stops delivering callbacks.
     * @param isCancelled polled by the caller loop and the watchdog; must return promptly
     *   (a blocking callback delays cancellation/deadline observation while it runs).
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
        // Guards onForm delivery: once `run` returns, no callback may fire any more
        // (the abandoned reader may still be alive); an in-flight callback finishes
        // under the lock before `run` returns.
        val callbackLock = Any()
        val active = AtomicBoolean(true)
        val failure = AtomicReference<Throwable?>(null)
        val stderrBuffer = StringBuilder()
        val stderrLock = Any()

        val stderrThread = Thread({
            try {
                p.errorStream.bufferedReader().use { reader ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val n = reader.read(buffer)
                        if (n < 0) break
                        synchronized(stderrLock) { stderrBuffer.append(buffer, 0, n) }
                    }
                }
            } catch (t: Throwable) {
                // a killed process closes its streams: draining stops quietly
            }
        }, "smt-solver-stderr")
        stderrThread.isDaemon = true

        // The query is written on its own thread, concurrently with the reader below.
        // The solver answers while it reads (one verdict or `(error …)` line per
        // command); once its unread output fills the stdout pipe — only 4 KiB on
        // Windows, 64 KiB on Linux — it blocks writing and stops reading stdin, so a
        // single thread that writes the whole query before draining stdout deadlocks
        // until the deadline.
        val writer = Thread({
            val out = PrintWriter(p.outputStream)
            try {
                query.appendTo(out)
                out.flush()
                if (out.checkError()) {
                    throw IOException("Failed to write the query to the SMT solver's stdin")
                }
            } catch (t: Throwable) {
                if (!watchdog.triggered.get() && !isCancelled()) failure.compareAndSet(null, t)
            } finally {
                // Close stdin even when writing failed so a waiting solver sees EOF
                // instead of blocking forever.
                runCatching { p.outputStream.close() }
            }
        }, "smt-solver-writer")
        writer.isDaemon = true
        val reader = Thread({
            try {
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
                    synchronized(callbackLock) { if (active.get()) onForm?.invoke(sexpr) }
                    watchdog.onProgress()
                }
            } catch (t: Throwable) {
                // a killed process closes its streams: that is not a failure
                if (!watchdog.triggered.get() && !isCancelled()) failure.compareAndSet(null, t)
            }
        }, "smt-solver-reader")
        reader.isDaemon = true
        stderrThread.start()
        writer.start()
        reader.start()
        val deadlineNanos = if (deadlineMillis > 0) {
            System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis)
        } else {
            Long.MAX_VALUE
        }
        var abortStatus: SolverAnswer.Status? = null
        var exitCode: Int? = null
        try {
            // wait in short slices so cancellation does not have to wait for the
            // deadline when the process does not die / close its streams
            while (reader.isAlive) {
                if (isCancelled()) {
                    abortStatus = SolverAnswer.Status.CANCELLED
                    break
                }
                if (watchdog.triggered.get()) {
                    abortStatus = watchdog.status()
                    break
                }
                val sliceMs = if (deadlineNanos == Long.MAX_VALUE) {
                    CANCEL_POLL_MILLIS
                } else {
                    val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000
                    if (remainingMs <= 0) {
                        abortStatus = SolverAnswer.Status.TIMEOUT
                        break
                    }
                    minOf(remainingMs, CANCEL_POLL_MILLIS)
                }
                reader.join(sliceMs + 1)
            }
            if (abortStatus != null) {
                killTree(p)
                reader.join(200)
            } else {
                // The reader reached EOF on its own: collect the process exit status.
                val waitMillis = if (failure.get() != null) FAILED_EXIT_WAIT_MILLIS else EXIT_WAIT_MILLIS
                val finished = try {
                    p.waitFor(waitMillis, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    false
                } catch (e: Exception) {
                    false
                }
                if (finished) {
                    exitCode = runCatching { p.exitValue() }.getOrNull()
                } else if (isCancelled()) {
                    abortStatus = SolverAnswer.Status.CANCELLED
                } else if (watchdog.triggered.get()) {
                    abortStatus = watchdog.status()
                } else {
                    killTree(p)
                    failure.compareAndSet(null, IOException("SMT solver did not terminate after its stdout closed"))
                }
            }
        } finally {
            synchronized(callbackLock) { active.set(false) }
            watchdog.shutdown()
            killTree(p)
        }
        if (abortStatus == null && watchdog.triggered.get()) abortStatus = watchdog.status()
        if (abortStatus == null && isCancelled()) abortStatus = SolverAnswer.Status.CANCELLED

        try {
            writer.join(if (abortStatus == null) WRITER_JOIN_MILLIS else ABORTED_JOIN_MILLIS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        try {
            stderrThread.join(if (abortStatus == null) STDERR_JOIN_MILLIS else ABORTED_JOIN_MILLIS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        val stderr = synchronized(stderrLock) { stderrBuffer.toString() }
        val status = abortStatus ?: SolverAnswer.Status.COMPLETE
        if (status == SolverAnswer.Status.COMPLETE) {
            failure.get()?.let { throw failureWithDiagnostics(it, stderr) }
            if (exitCode != null && exitCode != 0) {
                val message = buildString {
                    append("SMT solver exited with non-zero exit code ")
                    append(exitCode)
                    if (stderr.isNotBlank()) {
                        append("\nSolver stderr:\n")
                        append(stderr.trim())
                    }
                }
                throw SolverExecutionException(message, exitCode, stderr)
            }
        }
        return SolverAnswer(
            synchronized(lock) { answers.toList() },
            status,
            if (status == SolverAnswer.Status.COMPLETE) exitCode else null,
            stderr
        )
    }

    private fun failureWithDiagnostics(t: Throwable, stderr: String): Throwable {
        val base = t.message ?: t.javaClass.name
        val full = if (stderr.isBlank()) base else "$base\nSolver stderr:\n${stderr.trim()}"
        return when (t) {
            is Error -> t
            is IOException -> IOException(full, t)
            is RuntimeException -> RuntimeException(full, t)
            else -> RuntimeException(full, t)
        }
    }

    private companion object {
        /** Wait-slice of the caller loop: bounds the cancellation latency. */
        const val CANCEL_POLL_MILLIS = 50L
        const val EXIT_WAIT_MILLIS = 2_000L
        const val FAILED_EXIT_WAIT_MILLIS = 200L
        const val WRITER_JOIN_MILLIS = 1_000L
        const val STDERR_JOIN_MILLIS = 2_000L
        const val ABORTED_JOIN_MILLIS = 200L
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
        private val deadlineMillis: Long,
    ) {
        /** Set once the watchdog terminated the process (cancellation or timeout). */
        val triggered = AtomicBoolean(false)

        private val triggerStatus = AtomicReference<SolverAnswer.Status?>(null)
        private val lock = ReentrantLock()
        private val stateChanged: Condition = lock.newCondition()
        private var stopRequested = false

        fun status(): SolverAnswer.Status = triggerStatus.get() ?: SolverAnswer.Status.TIMEOUT

        private val thread = Thread {
            val deadline = if (deadlineMillis > 0) {
                System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis)
            } else {
                Long.MAX_VALUE
            }
            lock.withLock {
                while (true) {
                    // the solver finished on its own, or the run is being torn down
                    if (!process.isAlive || stopRequested) return@Thread
                    val timedOut = System.nanoTime() >= deadline
                    val cancelled = isCancelled()
                    if (cancelled || timedOut) {
                        triggerStatus.compareAndSet(
                            null,
                            if (cancelled) SolverAnswer.Status.CANCELLED else SolverAnswer.Status.TIMEOUT
                        )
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
