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

    /** The verdict symbols a condition's answer can be; Z3 also emits `(error …)` forms. */
    private val VERDICTS = setOf("sat", "unsat", "unknown")

    /**
     * Runs [result.query] with the per-instance budget; fails naming the fixture,
     * the budget and the answered/condition counts when the stream is truncated.
     * Only verdict forms count as answers: Z3 interleaves `(error …)` warnings with
     * the verdicts, and counting those would hide a truncated verdict stream.
     * [solver] is injectable so the truncation failure can be tested with a stub.
     */
    fun runQuery(result: VcgResult, solver: Solver = solver()): SolverAnswer {
        val timeout = perInstanceMillis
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
}
