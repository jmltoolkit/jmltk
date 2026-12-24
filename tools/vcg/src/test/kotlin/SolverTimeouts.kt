/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.solver.Solver
import io.github.jmltoolkit.smt.solver.SolverAnswer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Per-instance solver budget shared by the VCG tests.
 *
 * Every Z3-backed test instance runs its query with [perInstanceMillis] (60 s by
 * default; override with `-Dvcg.solverTimeoutMillis=<ms>` on the test JVM, e.g. on a
 * slow CI runner). When the solver stream is truncated the test fails naming the
 * fixture, the budget and how many conditions were answered, instead of surfacing an
 * out-of-bounds read from [SolverAnswer].
 */
internal object SolverTimeouts {
    const val PROPERTY = "vcg.solverTimeoutMillis"
    const val DEFAULT_MILLIS = 60_000L

    val perInstanceMillis: Long
        get() = System.getProperty(PROPERTY)?.toLongOrNull()?.takeIf { it > 0 } ?: DEFAULT_MILLIS

    fun solver(): Solver = Solver(perInstanceMillis)

    /** The verdict symbols a condition's answer can be; `(error …)` forms are not verdicts. */
    private val VERDICTS = setOf("sat", "unsat", "unknown")

    /**
     * Runs [result.query] with the per-instance budget; fails naming the fixture,
     * the budget and the answered/condition counts when the stream is truncated.
     * Only verdict forms count as answers (error forms are rejected separately by
     * [assertNoSolverErrors]); [solver] is injectable so the truncation failure can
     * be tested with a stub.
     */
    fun runQuery(
        result: VcgResult,
        solver: Solver = solver(),
        timeoutMillis: Long = perInstanceMillis,
    ): SolverAnswer {
        val timeout = timeoutMillis
        val answered = AtomicInteger()
        val started = System.nanoTime()
        val answer = solver.run(
            result.query,
            onForm = { form -> if (form is SAtom && form.value in VERDICTS) answered.incrementAndGet() },
            isCancelled = { false },
            timeoutMillis = timeout,
        )
        val elapsed = (System.nanoTime() - started) / 1_000_000
        if (answered.get() < result.conditions.size) {
            val label = result.conditions.firstOrNull()?.id?.substringBeforeLast('#') ?: "?"
            throw AssertionError(
                "VCG instance `$label`: solver returned ${answered.get()} of ${result.conditions.size} " +
                    "answers within $timeout ms (elapsed $elapsed ms); " +
                    "raise -D$PROPERTY=... if it needs more time"
            )
        }
        return answer
    }

    /**
     * Consumes any `(error ...)` forms at the current answer position and fails the
     * test with the solver message and the offending query. Test helpers must call
     * this before reading every verdict: a leaked error means the query is
     * ill-sorted or semantically invalid and its verdict cannot be trusted.
     */
    fun assertNoSolverErrors(answer: SolverAnswer, result: VcgResult, context: String = "") {
        val errors = try {
            answer.consumeErrors()
        } catch (e: Exception) {
            listOf("malformed solver answer: ${e.message}")
        }
        if (errors.isNotEmpty()) {
            val label = result.conditions.firstOrNull()?.id?.substringBeforeLast('#') ?: "?"
            throw AssertionError(
                "VCG instance `$label`${if (context.isEmpty()) "" else " ($context)"}: " +
                    "solver reported ${errors.size} error(s): ${errors.joinToString("; ")}" +
                    "\n${result.query}"
            )
        }
    }

    /**
     * Checks [result] with the real solver and returns the per-condition statuses,
     * asserting that the solver reports no errors. This is the shared status helper
     * for semantic tests; [timeoutMillis] is the per-instance solver budget.
     */
    fun checkedStatuses(
        result: VcgResult,
        timeoutMillis: Long = perInstanceMillis,
    ): Map<String, VcgResult.Status> {
        val answer = runQuery(result, Solver(timeoutMillis), timeoutMillis)
        val map = LinkedHashMap<String, VcgResult.Status>()
        for (vc in result.conditions) {
            assertNoSolverErrors(answer, result)
            val verdict = when {
                answer.isSymbol("unsat") -> VcgResult.Status.PROVEN
                answer.isSymbol("sat") -> VcgResult.Status.FAILED
                else -> VcgResult.Status.UNKNOWN
            }
            map[vc.id] = verdict
            answer.consume()
        }
        assertNoSolverErrors(answer, result)
        return map
    }

    /**
     * Like [checkedStatuses], but a truncated answer stream (timeout/cancellation)
     * leaves the unanswered conditions as [VcgResult.Status.UNKNOWN] instead of
     * failing: used only by explicitly documented UNKNOWN-allowance negative checks
     * (see [VcgResult.checkProgressive]). Solver `(error ...)` forms still fail.
     */
    fun checkedStatusesPartial(
        result: VcgResult,
        timeoutMillis: Long = perInstanceMillis,
    ): Map<String, VcgResult.Status> {
        val answer = try {
            Solver(timeoutMillis).run(
                result.query,
                onForm = null,
                isCancelled = { false },
                timeoutMillis = timeoutMillis,
            )
        } catch (e: java.io.IOException) {
            // the process failure must surface, not look like a counterexample/UNKNOWN
            throw AssertionError("solver process failed: ${e.message}", e)
        }
        val map = LinkedHashMap<String, VcgResult.Status>()
        for (vc in result.conditions) {
            assertNoSolverErrors(answer, result)
            val verdict = when {
                answer.isSymbol("unsat") -> VcgResult.Status.PROVEN
                answer.isSymbol("sat") -> VcgResult.Status.FAILED
                else -> VcgResult.Status.UNKNOWN
            }
            map[vc.id] = verdict
            answer.consume()
        }
        assertNoSolverErrors(answer, result)
        return map
    }
}
