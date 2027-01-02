/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import io.github.jmltoolkit.smt.solver.*
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * @author Alexander Weigl
 * @version 1 (08.08.22)
 */
@Timeout(value = 60, threadMode = ThreadMode.SEPARATE_THREAD)
class SolverTest {

    /**
     * A "solver" that never finishes on its own, on every OS.
     *
     * `sleep` does not exist on Windows. The Windows stand-in must also be
     * *silent* and *never read stdin*: the Solver pipes the query into the
     * process' stdin and parses its stdout incrementally, so a chatty stub
     * (like `ping` printing headers and replies) makes the SMT parser throw
     * before the watchdog kills it. `cmd /c "timeout /t 30 /nobreak >nul"`
     * would be silent, but `timeout.exe` refuses to run when stdin is
     * redirected, so the process exits immediately and the run returns before
     * the deadline. `cmd /c "ping -n 31 127.0.0.1 >nul"` stays alive ~30 s,
     * writes nothing to stdout, and never touches stdin.
     */
    private fun neverFinishingProcess(): Process {
        val cmd =
            if (System.getProperty("os.name").lowercase().contains("win")) {
                listOf("cmd", "/c", "ping -n 31 127.0.0.1 >nul")
            } else {
                listOf("sleep", "30")
            }
        return ProcessBuilder(cmd).start()
    }

    @Test
    @Throws(IOException::class)
    fun startZ3Mini() {
        Assumptions.assumeTrue(Z3.z3Installed())
        val s = Solver()
        val result = s.run("(assert (= (* 2 3) 6)) (check-sat) (get-model) (exit)")
        result.expectSat().consume()
    }

    /**
     * The solver interleaves its answers with reading the query: when the unread
     * output fills the stdout pipe (64 KiB on Linux, often only 4 KiB on Windows —
     * a few dozen `(error "… unknown constant …")` lines) before the query is
     * written, the solver blocks on stdout and stops reading stdin. Writing the whole
     * query before draining stdout then deadlocks until the deadline. 4000 `echo`
     * commands put ~400 KB through each pipe, beyond any OS buffer.
     */
    @Test
    fun largeInterleavedOutputDoesNotDeadlock() {
        Assumptions.assumeTrue(Z3.z3Installed())
        val n = 4000
        val word = "a".repeat(100)
        val query = buildString {
            repeat(n) { append("(echo \"").append(word).append("\")\n") }
            append("(check-sat)\n")
        }
        val forms = java.util.concurrent.atomic.AtomicInteger()
        val start = System.nanoTime()
        Solver().run(
            AppendableTo { it.print(query) },
            onForm = { forms.incrementAndGet() },
            isCancelled = { false },
            timeoutMillis = 30_000
        )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
        val count = forms.get()
        assertTrue(count >= n + 1, "expected ${n + 1} answers, got $count after $elapsedMs ms")
        assertTrue(elapsedMs < 20_000, "solver run took $elapsedMs ms: stdin/stdout deadlock")
    }

    @Test
    fun cancellationDestroysTheSolverProcess() {
        // a "solver" that never finishes on its own
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = neverFinishingProcess()
        }
        val started = System.nanoTime()
        val answer = solver.run(
            { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
            onForm = null,
            isCancelled = { true },
            timeoutMillis = 0L,
        )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(elapsedMs < 5000, "cancelled run returned after ${elapsedMs}ms; watchdog did not kill the process")
        assertTrue(answer.toString().isBlank(), "no answer should be read from a cancelled run")
    }

    @Test
    fun timeoutKillsExactlyAtTheDeadline() {
        // a "solver" that never finishes on its own: only the deadline can unblock the run
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = neverFinishingProcess()
        }
        val started = System.nanoTime()
        val answer = solver.run(
            { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
            onForm = null,
            isCancelled = { false },
            timeoutMillis = 500L,
        )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(elapsedMs >= 400, "timed out run must not return before the deadline (${elapsedMs}ms)")
        assertTrue(elapsedMs < 5000, "timed out run returned after ${elapsedMs}ms; watchdog missed the deadline")
        assertTrue(answer.toString().isBlank(), "no answer should be read from a timed-out run")
    }

    /**
     * A stream that may emit [bytes] once (optionally waiting for [release]) and then
     * blocks forever, ignoring interrupts: it hands out the available chunk in one
     * `read(byte[], off, len)` call (as a pipe does) so an `InputStreamReader` does not
     * wait to fill its buffer.
     */
    private class ChunkStream(
        private val bytes: ByteArray,
        private val release: java.util.concurrent.CountDownLatch? = null,
    ) : InputStream() {
        private var pos = 0

        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n < 0) -1 else (one[0].toInt() and 0xff)
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= bytes.size) {
                while (true) {
                    try {
                        Thread.sleep(60_000)
                    } catch (e: InterruptedException) {
                        // ignore: the stream never closes
                    }
                }
            }
            if (release != null) {
                while (true) {
                    try {
                        release.await()
                        break
                    } catch (e: InterruptedException) {
                        // ignore
                    }
                }
            }
            val n = minOf(len, bytes.size - pos)
            System.arraycopy(bytes, pos, b, off, n)
            pos += n
            return n
        }
    }

    /**
     * A solver process that cannot be killed and never closes its stdout: `read()`
     * emits [initial] (if any) and then blocks forever (ignoring interrupts), and
     * `destroyForcibly()` has no effect. Models the platform failure mode where the
     * deadline kills the process but the caller thread stays blocked in the read.
     */
    private class StubProcess(
        private val initial: String = "",
        private val release: java.util.concurrent.CountDownLatch? = null,
    ) : Process() {
        private val bytes = initial.toByteArray()

        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()

        override fun getInputStream(): InputStream = ChunkStream(bytes, release)

        override fun getErrorStream(): InputStream = InputStream.nullInputStream()

        override fun waitFor(): Int {
            Thread.sleep(60_000)
            return 0
        }

        override fun exitValue(): Int = throw IllegalThreadStateException()

        override fun destroy() {}

        override fun destroyForcibly(): Process = this

        override fun isAlive(): Boolean = true
    }

    /** Runs [block] on a daemon thread and returns false when it did not finish in [joinMillis]. */
    private fun joined(joinMillis: Long, block: () -> Unit): Boolean {
        val worker = Thread(block)
        worker.isDaemon = true
        worker.start()
        worker.join(joinMillis)
        return !worker.isAlive
    }

    @Test
    fun deadlineBoundsRunEvenWhenTheStreamNeverCloses() {
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = StubProcess()
        }
        var answer: SolverAnswer? = null
        val started = System.nanoTime()
        val finished = joined(5_000) {
            answer = solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = null,
                isCancelled = { false },
                timeoutMillis = 300L,
            )
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(finished, "run() did not return by its deadline (${elapsedMs}ms)")
        assertTrue(elapsedMs >= 200, "timed out run must not return before the deadline (${elapsedMs}ms)")
        assertTrue(answer!!.toString().isBlank(), "no answer should be read from a timed-out run")
    }

    @Test
    fun zeroTimeoutUsesTheConfiguredDefault() {
        val solver = object : Solver(300L) {
            override fun startSmtSolver(): Process = StubProcess()
        }
        var answer: SolverAnswer? = null
        val started = System.nanoTime()
        val finished = joined(5_000) {
            answer = solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = null,
                isCancelled = { false },
                timeoutMillis = 0L,
            )
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(finished, "run() with timeoutMillis=0 did not use the configured default (${elapsedMs}ms)")
        assertTrue(elapsedMs >= 200, "a default-timed run must not return before the deadline (${elapsedMs}ms)")
        assertTrue(answer!!.toString().isBlank(), "no answer should be read from a timed-out run")
    }

    @Test
    fun timeoutReturnsTheAnswersParsedSoFar() {
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = StubProcess("unsat\n")
        }
        var answer: SolverAnswer? = null
        val started = System.nanoTime()
        val finished = joined(5_000) {
            answer = solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = null,
                isCancelled = { false },
                timeoutMillis = 300L,
            )
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(finished, "run() did not return by its deadline (${elapsedMs}ms)")
        assertTrue(answer!!.isSymbol("unsat"), "the answer parsed before the deadline must be returned: $answer")
    }

    @Test
    fun partialFormCutAtTheDeadlineDoesNotFail() {
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = StubProcess("(assert")
        }
        var answer: SolverAnswer? = null
        val finished = joined(5_000) {
            answer = solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = null,
                isCancelled = { false },
                timeoutMillis = 300L,
            )
        }
        assertTrue(finished, "run() did not return by its deadline")
        assertTrue(answer!!.toString().isBlank(), "an incomplete form must not surface as an answer: $answer")
    }

    @Test
    fun cancellationReturnsPromptlyForAStubbornProcess() {
        val solver = object : Solver(60_000L) {
            override fun startSmtSolver(): Process = StubProcess()
        }
        var answer: SolverAnswer? = null
        val started = System.nanoTime()
        val finished = joined(5_000) {
            answer = solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = null,
                isCancelled = { true },
                timeoutMillis = 0L,
            )
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(finished, "cancelled run returned after ${elapsedMs}ms; cancellation must not wait for the deadline")
        assertTrue(answer!!.toString().isBlank(), "no answer should be read from a cancelled run")
    }

    private class TrackingOutputStream : OutputStream() {
        @Volatile
        var closed: Boolean = false
        val bytes = ByteArrayOutputStream()

        override fun write(b: Int) {
            bytes.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            bytes.write(b, off, len)
        }

        override fun close() {
            closed = true
        }
    }

    private open class ScriptedProcess(
        stdoutBytes: ByteArray,
        private val error: InputStream = InputStream.nullInputStream(),
        private val exit: Int = 0,
    ) : Process() {
        val output = TrackingOutputStream()
        private val stdout = ByteArrayInputStream(stdoutBytes)

        @Volatile
        var destroyed: Boolean = false

        override fun getOutputStream(): OutputStream = output

        override fun getInputStream(): InputStream = stdout

        override fun getErrorStream(): InputStream = error

        override fun waitFor(): Int = exit

        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = true

        override fun exitValue(): Int = exit

        override fun destroy() {
            destroyed = true
        }

        override fun destroyForcibly(): Process {
            destroyed = true
            return this
        }

        override fun isAlive(): Boolean = false
    }

    private class NeverEndingTrackingProcess : Process() {
        val output = TrackingOutputStream()

        @Volatile
        var destroyed: Boolean = false
        private val stdinReader =
            object : InputStream() {
                override fun read(): Int {
                    while (true) {
                        try {
                            Thread.sleep(60_000)
                        } catch (e: InterruptedException) {
                            // ignore: the stream never closes
                        }
                    }
                }
            }

        override fun getOutputStream(): OutputStream = output

        override fun getInputStream(): InputStream = stdinReader

        override fun getErrorStream(): InputStream = InputStream.nullInputStream()

        override fun waitFor(): Int {
            Thread.sleep(60_000)
            return 0
        }

        override fun exitValue(): Int = throw IllegalThreadStateException()

        override fun destroy() {
            destroyed = true
        }

        override fun destroyForcibly(): Process {
            destroyed = true
            return this
        }

        override fun isAlive(): Boolean = !destroyed
    }

    @Test
    fun largeStderrIsDrainedAndCaptured() {
        val stderrOut = PipedOutputStream()
        val stderrIn = PipedInputStream(stderrOut, 4096)
        val marker = "STDERR_TAIL_MARKER"
        val stderrText = "x".repeat(200_000) + marker
        val stderrWriter = Thread {
            stderrOut.use { it.write(stderrText.toByteArray()) }
        }
        stderrWriter.isDaemon = true
        stderrWriter.start()
        val process = ScriptedProcess("sat\n".toByteArray(), stderrIn, 0)
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = process
        }
        val answer = solver.run(
            { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
            onForm = null,
            isCancelled = { false },
            timeoutMillis = 5_000L,
        )
        assertTrue(answer.isSymbol("sat"))
        assertTrue(answer.status == SolverAnswer.Status.COMPLETE, "${answer.status}")
        assertTrue(answer.stderr.contains(marker), "stderr must be drained and captured")
        stderrWriter.join(1_000)
        assertTrue(!stderrWriter.isAlive, "the stderr writer must not remain blocked")
    }

    @Test
    fun writerFailureIsPropagatedAndClosesStdin() {
        val process = ScriptedProcess(ByteArray(0), InputStream.nullInputStream(), 0)
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = process
        }
        val error = assertThrows(IOException::class.java) {
            solver.run(
                { _: java.io.PrintWriter -> throw IOException("boom writing query") },
                onForm = null,
                isCancelled = { false },
                timeoutMillis = 5_000L,
            )
        }
        assertTrue(error.message!!.contains("boom writing query"), error.message)
        assertTrue(process.output.closed, "stdin must be closed even when writing fails")
    }

    @Test
    fun timeoutAndCancellationHaveDistinctStatusAndDestroyTheProcess() {
        val timeoutProcess = NeverEndingTrackingProcess()
        val timeoutSolver = object : Solver(250L) {
            override fun startSmtSolver(): Process = timeoutProcess
        }
        val timedOut = timeoutSolver.run(
            { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
            onForm = null,
            isCancelled = { false },
            timeoutMillis = 0L,
        )
        assertTrue(timedOut.status == SolverAnswer.Status.TIMEOUT, "${timedOut.status}")
        assertTrue(timeoutProcess.destroyed, "timed-out process must be destroyed")

        val cancelProcess = NeverEndingTrackingProcess()
        val cancelSolver = object : Solver() {
            override fun startSmtSolver(): Process = cancelProcess
        }
        val cancelled = cancelSolver.run(
            { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
            onForm = null,
            isCancelled = { true },
            timeoutMillis = 0L,
        )
        assertTrue(cancelled.status == SolverAnswer.Status.CANCELLED, "${cancelled.status}")
        assertTrue(cancelProcess.destroyed, "cancelled process must be destroyed")
    }

    @Test
    fun nonZeroExitStatusIsReportedWithStderr() {
        val process = ScriptedProcess(ByteArray(0), ByteArrayInputStream("fatal solver crash\n".toByteArray()), 7)
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = process
        }
        val error = assertThrows(SolverExecutionException::class.java) {
            solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = null,
                isCancelled = { false },
                timeoutMillis = 5_000L,
            )
        }
        assertTrue(error.exitCode == 7, "${error.exitCode}")
        assertTrue(error.message!!.contains("7"), error.message)
        assertTrue(error.message!!.contains("fatal solver crash"), error.message)
    }

    @Test
    fun answerAccessorsAreSafeOnEmptyMalformedAndNonAtomAnswers() {
        val empty = SolverAnswer(emptyList())
        assertTrue(!empty.isSymbol("sat"))
        assertTrue(empty.consumeErrors().isEmpty())
        val emptyError = assertThrows(RuntimeException::class.java) { empty.expectSat() }
        assertTrue(emptyError.message!!.contains("sat"), emptyError.message)
        assertTrue(emptyError.message!!.contains("<no answer>"), emptyError.message)

        val compound = SExprParser.parse("(and true true)")!!
        val nonAtom = SolverAnswer(listOf(compound))
        assertTrue(!nonAtom.isSymbol("sat"))
        assertTrue(nonAtom.consumeErrors().isEmpty())
        val nonAtomError = assertThrows(RuntimeException::class.java) { nonAtom.expectSat() }
        assertTrue(nonAtomError.message!!.contains("sat"), nonAtomError.message)
        assertTrue(nonAtomError.message!!.contains("(and true true)"), nonAtomError.message)

        val errorAnswer = SolverAnswer(
            listOf(
                SExprParser.parse("(error \"boom\")")!!,
                SExprParser.parse("sat")!!
            )
        )
        assertTrue(errorAnswer.consumeErrors() == listOf("boom"))
        assertTrue(errorAnswer.isSymbol("sat"))

        val malformed = SolverAnswer(listOf(SExprParser.parse("(error)")!!))
        assertTrue(malformed.consumeErrors().isNotEmpty())
    }

    @Test
    fun z3InstalledIsConsistentUnderConcurrency() {
        val start = CountDownLatch(1)
        val done = CountDownLatch(8)
        val results = Collections.synchronizedSet(HashSet<Boolean>())
        repeat(8) {
            val thread = Thread {
                start.await()
                results.add(Z3.z3Installed())
                done.countDown()
            }
            thread.isDaemon = true
            thread.start()
        }
        start.countDown()
        assertTrue(done.await(10, TimeUnit.SECONDS))
        assertTrue(results.size == 1, "concurrent probes disagreed: $results")
    }

    @Test
    fun noCallbackFiresAfterRunReturns() {
        val release = java.util.concurrent.CountDownLatch(1)
        val process = StubProcess("unsat\n", release)
        val solver = object : Solver() {
            override fun startSmtSolver(): Process = process
        }
        val callbacks = java.util.concurrent.atomic.AtomicInteger()
        val finished = joined(5_000) {
            solver.run(
                { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
                onForm = { callbacks.incrementAndGet() },
                isCancelled = { false },
                timeoutMillis = 200L,
            )
        }
        assertTrue(finished, "run() did not return by its deadline")
        release.countDown()
        Thread.sleep(500)
        assertTrue(callbacks.get() == 0, "onForm must not fire after run() returned (fired ${callbacks.get()} times)")
    }
}
