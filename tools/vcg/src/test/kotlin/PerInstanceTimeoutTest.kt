/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.solver.AppendableTo
import io.github.jmltoolkit.smt.solver.SExprParser
import io.github.jmltoolkit.smt.solver.Solver
import io.github.jmltoolkit.smt.solver.SolverAnswer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Per-instance solver timeout plumbing: [VcgResult.check]/[VcgResult.failedConditions]
 * and [VcgFacade] forward the budget to [Solver.run], and a truncated answer stream
 * maps unreached conditions to [VcgResult.Status.UNKNOWN]. Driven by a stub solver, so
 * Z3 is not needed.
 */
class PerInstanceTimeoutTest {

    /** Records the timeout passed to [Solver.run] and answers with canned forms. */
    private class CapturingSolver(private val answers: List<SExpr>) : Solver() {
        val captured = ArrayList<Long>()

        override fun run(
            query: AppendableTo,
            onForm: ((SExpr) -> Unit)?,
            isCancelled: () -> Boolean,
            timeoutMillis: Long,
        ): SolverAnswer {
            captured += timeoutMillis
            answers.forEach { onForm?.invoke(it) }
            return SolverAnswer(answers)
        }
    }

    private fun result(kinds: List<String>): VcgResult =
        VcgResult(
            SmtQuery(),
            kinds.mapIndexed { i, kind ->
                VerificationCondition(
                    "t#m()#$kind-$i@1:1",
                    kind,
                    SmtTermFactory.makeTrue(),
                    null,
                    kind,
                )
            },
        )

    private fun unsat(): SExpr = SExprParser.parse("unsat")!!

    @Test
    fun checkForwardsThePerInstanceTimeout() {
        val solver = CapturingSolver(listOf(unsat()))
        val res = result(listOf("assert"))
        res.check(solver, timeoutMillis = 1234L)
        assertEquals(listOf(1234L), solver.captured, "timeoutMillis must reach Solver.run")

        val defaultSolver = CapturingSolver(listOf(unsat()))
        result(listOf("assert")).check(defaultSolver)
        assertEquals(listOf(0L), defaultSolver.captured, "the default timeout is 0 (solver default)")
    }

    @Test
    fun failedConditionsForwardsThePerInstanceTimeout() {
        val solver = CapturingSolver(listOf(unsat()))
        result(listOf("assert")).failedConditions(solver, timeoutMillis = 99L)
        assertEquals(listOf(99L), solver.captured, "timeoutMillis must reach Solver.run")
    }

    @Test
    fun facadeForwardsItsPerInstanceTimeout() {
        val solver = CapturingSolver(listOf(unsat()))
        VcgFacade(solver = { solver }, timeoutMillis = 4321L).check(result(listOf("assert")))
        assertEquals(listOf(4321L), solver.captured, "VcgFacade.timeoutMillis must reach Solver.run")

        val defaultSolver = CapturingSolver(listOf(unsat()))
        VcgFacade(solver = { defaultSolver }).check(result(listOf("assert")))
        assertEquals(listOf(0L), defaultSolver.captured, "a facade without a timeout forwards 0")
    }

    @Test
    fun aTruncatedAnswerStreamMapsUnreachedConditionsToUnknown() {
        val solver = CapturingSolver(listOf(unsat()))
        val res = result(listOf("a", "b", "c"))
        val statuses = res.check(solver, timeoutMillis = 1000L)
        assertEquals(VcgResult.Status.PROVEN, statuses[res.conditions[0].id])
        assertEquals(VcgResult.Status.UNKNOWN, statuses[res.conditions[1].id])
        assertEquals(VcgResult.Status.UNKNOWN, statuses[res.conditions[2].id])
    }

    @Test
    fun aTruncatedStreamNamesTheFixtureBudgetAndCounts() {
        val error = org.junit.jupiter.api.Assertions.assertThrows(AssertionError::class.java) {
            SolverTimeouts.runQuery(
                result(listOf("a", "b", "c")),
                CapturingSolver(listOf(unsat())),
            )
        }
        val message = error.message!!
        assertTrue(message.contains("VCG instance `t#m()`"), message)
        assertTrue(message.contains("1 of 3"), message)
        assertTrue(message.contains("vcg.solverTimeoutMillis"), message)
    }

    @Test
    fun errorFormsDoNotCountAsAnsweredConditions() {
        val errorForm = SExprParser.parse("(error \"boom\")")!!
        val solver = CapturingSolver(listOf(errorForm, errorForm, unsat()))
        val error = org.junit.jupiter.api.Assertions.assertThrows(AssertionError::class.java) {
            SolverTimeouts.runQuery(result(listOf("a", "b", "c")), solver)
        }
        assertTrue(error.message!!.contains("1 of 3"), error.message)
    }

    @Test
    fun memoizationKeysOnSolverAndTimeout() {
        val first = CapturingSolver(listOf(unsat()))
        val res = result(listOf("assert"))
        val memoized = res.check(first, timeoutMillis = 1234L)
        assertEquals(memoized, res.check(first, timeoutMillis = 1234L))
        assertEquals(listOf(1234L), first.captured, "same solver and timeout must reuse the memoized result")
        val otherTimeout = res.check(first, timeoutMillis = 999L)
        assertEquals(listOf(1234L, 999L), first.captured, "a different timeout must re-run the solver")
        assertEquals(memoized, otherTimeout)
        val other = CapturingSolver(listOf(unsat()))
        res.check(other, timeoutMillis = 1234L)
        assertEquals(listOf(1234L), other.captured, "a different solver must run")
    }
}
