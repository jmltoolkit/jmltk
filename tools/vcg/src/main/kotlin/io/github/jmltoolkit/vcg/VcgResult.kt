/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.Range
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.solver.Solver
import java.io.IOException

/**
 * A single verification condition. The obligation is negated and asserted with a
 * `:named` attribute; the solver must answer *unsat* for the condition to hold.
 *
 * @param kind machine-readable category of the condition (e.g. `postcondition`,
 *   `assert`, `loop-invariant-preserved`, `divbyzero`).
 * @param range source location the condition is associated with (may be null
 *   for conditions without an obvious source anchor, e.g. clausal requirements).
 */
data class VerificationCondition(
    val id: String,
    val description: String,
    val obligation: SExpr,
    val range: Range? = null,
    val kind: String = "check",
)

/**
 * Result of the verification condition generation.
 *
 * @property query the SMT query: declarations, assumptions and one
 * `push / assert(!(!obligation) :named vN) / check-sat / pop` block per condition
 * (`vN` is a positional, SMT-safe name; the human-readable condition id lives on
 * [VerificationCondition.id] and never reaches the solver).
 * @property conditions the emitted verification conditions in emission order.
 */
data class VcgResult(
    val query: SmtQuery,
    val conditions: List<VerificationCondition>,
) {
    /** The status of a single verification condition after checking. */
    enum class Status { PROVEN, FAILED, UNKNOWN }

    /**
     * Memoized per-condition status map produced by [check], together with the
     * solver instance and timeout that produced it. Only complete runs without
     * [Status.UNKNOWN] are memoized, and a different solver or timeout re-runs the
     * solver instead of reusing an unrelated answer. Written under a benign race.
     */
    private data class Memo(val solver: Solver, val timeoutMillis: Long, val statuses: Map<String, Status>)

    @Volatile
    private var memo: Memo? = null

    /**
     * Runs the solver against [query] and determines the status of each condition:
     * [PROVEN] when the solver answers `unsat`, [FAILED] when `sat`, otherwise [UNKNOWN].
     *
     * A complete result (no [Status.UNKNOWN]) is memoized for the same [solver]
     * instance and [timeoutMillis]; a different solver or timeout, or a run with any
     * [Status.UNKNOWN] (timeout, cancellation, missing answer or solver error), runs
     * the solver again. A solver error response `(error ...)` is attached to the
     * condition whose verdict it precedes and forces that condition to [UNKNOWN];
     * it can never be reported as [PROVEN] or shift the remaining answers onto the
     * wrong condition. Solver process failures ([IOException], including
     * `SolverExecutionException`) yield [UNKNOWN] for every condition.
     *
     * @param timeoutMillis per-instance solver budget in milliseconds for this run
     *   (`0` = the solver's [Solver] default, 60 s). When it elapses, conditions not
     *   answered yet are reported as [UNKNOWN].
     */
    fun check(solver: Solver = Solver(), timeoutMillis: Long = 0): Map<String, Status> {
        val cached = memo
        if (cached != null && cached.solver === solver && cached.timeoutMillis == timeoutMillis) {
            return cached.statuses
        }
        val computed = runCheck(solver, onCondition = null, isCancelled = { false }, timeoutMillis = timeoutMillis)
        if (computed.values.none { it == Status.UNKNOWN }) {
            memo = Memo(solver, timeoutMillis, computed)
        }
        return computed
    }

    /**
     * Like [check], but reports per-condition progress and supports cancellation.
     *
     * [onCondition] is invoked while the solver runs (with a `null` status, once per
     * answer received) and again after all answers are mapped (with the actual status).
     * The convention is `onCondition(alreadyDone, total, status)`.
     *
     * When [isCancelled] turns `true` (checked by a watchdog in the solver) the solver
     * process is terminated; conditions answered so far keep their status, the rest are
     * reported as [UNKNOWN] and the outcome is *not* memoized. [timeoutMillis] (0 = the
     * solver's configured default) aborts the run the same way, so a stuck solver can
     * never block the caller forever and maps to [UNKNOWN] rather than an exception.
     */
    fun checkProgressive(
        onCondition: (index: Int, total: Int, status: Status?) -> Unit,
        solver: Solver = Solver(),
        isCancelled: () -> Boolean = { false },
        timeoutMillis: Long = 0,
    ): Map<String, Status> = runCheck(solver, onCondition, isCancelled, timeoutMillis)

    private fun allUnknown(): Map<String, Status> =
        LinkedHashMap<String, Status>().also { m -> conditions.forEach { m[it.id] = Status.UNKNOWN } }

    private fun runCheck(
        solver: Solver,
        onCondition: ((Int, Int, Status?) -> Unit)?,
        isCancelled: () -> Boolean,
        timeoutMillis: Long,
    ): Map<String, Status> {
        val total = conditions.size
        var seen = 0
        val answer = try {
            solver.run(
                query,
                onForm = { seen++; onCondition?.invoke(seen.coerceAtMost(total), total, null) },
                isCancelled = isCancelled,
                timeoutMillis = timeoutMillis,
            )
        } catch (e: IOException) {
            // a crashed/unstartable solver process cannot prove anything
            return allUnknown()
        }
        val map = LinkedHashMap<String, Status>()
        var done = 0
        var allUnknown = false
        for ((index, vc) in conditions.withIndex()) {
            if (allUnknown) {
                map[vc.id] = Status.UNKNOWN
                onCondition?.invoke(++done, total, Status.UNKNOWN)
                continue
            }
            val errors = try {
                answer.consumeErrors()
            } catch (e: Exception) {
                allUnknown = true
                emptyList()
            }
            if (errors.isNotEmpty() && index == 0) {
                // An error before the first verdict may come from a setup command that
                // affects the whole query; conservatively make every condition UNKNOWN.
                allUnknown = true
            }
            val verdict = if (allUnknown) {
                Status.UNKNOWN
            } else {
                try {
                    when {
                        answer.isSymbol("unsat") -> Status.PROVEN
                        answer.isSymbol("sat") -> Status.FAILED
                        else -> Status.UNKNOWN
                    }
                } catch (e: Exception) {
                    Status.UNKNOWN
                }
            }
            // Errors preceding this condition's verdict belong to this condition:
            // never report PROVEN/FAILED for a condition whose block produced an error.
            val mapped = if (allUnknown || errors.isNotEmpty()) Status.UNKNOWN else verdict
            map[vc.id] = mapped
            try {
                answer.consume()
            } catch (e: Exception) {
                // ignore: the missing-answer case is already UNKNOWN
            }
            onCondition?.invoke(++done, total, mapped)
        }
        if (!allUnknown) {
            val trailing = try {
                answer.consumeErrors()
            } catch (e: Exception) {
                listOf("(malformed error)")
            }
            if (trailing.isNotEmpty()) {
                // A trailing error invalidates the run: no condition may be reported
                // PROVEN when the solver answered with an error somewhere.
                for (key in map.keys.toList()) {
                    map[key] = Status.UNKNOWN
                }
            }
        }
        return map
    }

    /**
     * Returns the conditions with status [Status.FAILED]; reuses the [check] cache.
     *
     * @param timeoutMillis per-instance solver budget, see [check] (`0` = solver default).
     */
    fun failedConditions(solver: Solver = Solver(), timeoutMillis: Long = 0): List<VerificationCondition> {
        val status = check(solver, timeoutMillis)
        return conditions.filter { status[it.id] == Status.FAILED }
    }

    override fun toString(): String = query.toString()
}
