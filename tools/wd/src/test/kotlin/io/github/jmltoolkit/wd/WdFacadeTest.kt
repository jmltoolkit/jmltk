/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import io.github.jmltoolkit.smt.Z3
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.solver.AppendableTo
import io.github.jmltoolkit.smt.solver.SExprParser
import io.github.jmltoolkit.smt.solver.Solver
import io.github.jmltoolkit.smt.solver.SolverAnswer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringReader
import java.io.StringWriter

internal class WdFacadeTest {
    private class FakeSolver(
        private val answer: SolverAnswer,
        private val failure: Throwable? = null
    ) : Solver() {
        var invocations: Int = 0
        var lastQuery: String? = null
        var lastTimeoutMillis: Long? = null

        override fun run(
            query: AppendableTo,
            onForm: ((SExpr) -> Unit)?,
            isCancelled: () -> Boolean,
            timeoutMillis: Long
        ): SolverAnswer {
            invocations++
            lastTimeoutMillis = timeoutMillis
            val writer = StringWriter()
            query.appendTo(PrintWriter(writer))
            lastQuery = writer.toString()
            failure?.let { throw it }
            return answer
        }
    }

    private fun answer(
        text: String,
        status: SolverAnswer.Status = SolverAnswer.Status.COMPLETE,
        stderr: String = ""
    ): SolverAnswer = SolverAnswer(SExprParser.parseAll(StringReader(text)), status, null, stderr)

    private fun check(expr: String, solver: Solver, timeoutMillis: Long = 0L): WdResult =
        WdFacade.check(expr, WdOptions(solver = solver, timeoutMillis = timeoutMillis))

    @Test
    fun constantTrueIsWellDefinedWithoutSolver() {
        val solver = FakeSolver(answer("sat"))
        val result = WdFacade.check("true", WdOptions(solver = solver))
        assertEquals(WellDefinedness.WELL_DEFINED, result.wellDefinedness)
        assertEquals(0, solver.invocations, "constant true must not invoke the solver")
    }

    @Test
    fun solverAnswersMapToThreeStateResult() {
        assertEquals(
            WellDefinedness.WELL_DEFINED,
            check("x / y", FakeSolver(answer("unsat"))).wellDefinedness
        )
        assertEquals(
            WellDefinedness.NOT_WELL_DEFINED,
            check("x / y", FakeSolver(answer("sat"))).wellDefinedness
        )

        val unknown = check("x / y", FakeSolver(answer("unknown")))
        assertEquals(WellDefinedness.UNKNOWN, unknown.wellDefinedness)
        assertTrue(unknown.diagnostics.any { it.contains("unknown", ignoreCase = true) }, unknown.diagnostics.toString())

        val empty = check("x / y", FakeSolver(answer("")))
        assertEquals(WellDefinedness.UNKNOWN, empty.wellDefinedness)
        assertTrue(empty.diagnostics.isNotEmpty())

        val error = check("x / y", FakeSolver(answer("(error \"boom\")")))
        assertEquals(WellDefinedness.UNKNOWN, error.wellDefinedness)
        assertTrue(error.diagnostics.any { it.contains("boom") }, error.diagnostics.toString())

        val timeout = check(
            "x / y",
            FakeSolver(answer("", status = SolverAnswer.Status.TIMEOUT))
        )
        assertEquals(WellDefinedness.UNKNOWN, timeout.wellDefinedness)
        assertTrue(timeout.diagnostics.any { it.contains("TIMEOUT") }, timeout.diagnostics.toString())

        val cancelled = check(
            "x / y",
            FakeSolver(answer("", status = SolverAnswer.Status.CANCELLED))
        )
        assertEquals(WellDefinedness.UNKNOWN, cancelled.wellDefinedness)
        assertTrue(cancelled.diagnostics.any { it.contains("CANCELLED") }, cancelled.diagnostics.toString())
    }

    @Test
    fun missingZ3ReturnsUnknownAndBooleanConvenienceThrows() {
        val missing = FakeSolver(
            answer(""),
            IOException("Cannot run program \"z3\": error=2, No such file or directory")
        )
        val result = check("x / 2", missing)
        assertEquals(WellDefinedness.UNKNOWN, result.wellDefinedness)
        assertTrue(result.diagnostics.any { it.contains("z3") }, result.diagnostics.toString())

        val thrown = assertThrows(WdCheckException::class.java) {
            WdFacade.isWellDefined("x / 2", WdOptions(solver = missing))
        }
        assertEquals(WellDefinedness.UNKNOWN, thrown.result.wellDefinedness)
        assertTrue(thrown.message!!.contains("z3"), thrown.message)
    }

    @Test
    fun variableDenominatorProducesSortCorrectQuery() {
        for (operator in listOf("/", "%")) {
            val solver = FakeSolver(answer("unsat"))
            val result = check("x $operator y", solver)
            assertEquals(WellDefinedness.WELL_DEFINED, result.wellDefinedness, result.diagnostics.toString())
            val query = solver.lastQuery!!
            assertTrue(query.contains("(declare-const y (_ BitVec 32))"), query)
            assertTrue(query.contains("((_ int2bv 32) 0)"), query)
            assertFalse(query.contains("(declare-const y Int)"), query)
        }

        val intSolver = FakeSolver(answer("unsat"))
        val intResult = WdFacade.check(
            "x / y",
            WdOptions(solver = intSolver, useIntArithmetic = true)
        )
        assertEquals(WellDefinedness.WELL_DEFINED, intResult.wellDefinedness)
        assertTrue(intSolver.lastQuery!!.contains("(declare-const y Int)"), intSolver.lastQuery)
    }

    @Test
    fun variableDenominatorIsRejectedSemanticallyWhenZ3Available() {
        if (!Z3.z3Installed()) return
        for (operator in listOf("/", "%")) {
            val result = WdFacade.check("x $operator y")
            assertEquals(WellDefinedness.NOT_WELL_DEFINED, result.wellDefinedness, result.diagnostics.toString())
            assertEquals(emptyList<String>(), result.diagnostics, result.diagnostics.toString())
        }
    }

    @Test
    fun timeoutIsForwardedToSolver() {
        val solver = FakeSolver(answer("unsat"))
        check("x / 2", solver, timeoutMillis = 1234L)
        assertEquals(1234L, solver.lastTimeoutMillis)
    }

    @Test
    fun unsupportedTranslatedValuesReturnUnknownWithoutSolver() {
        val solver = FakeSolver(answer("unsat"))
        val result = check("(\\forall int i; x.equals(y) != 0; true)", solver)
        assertEquals(WellDefinedness.UNKNOWN, result.wellDefinedness)
        assertTrue(result.diagnostics.any { it.contains("equals") }, result.diagnostics.toString())
        assertEquals(0, solver.invocations)
    }

    @Test
    fun parseFailureReturnsUnknownWithoutSolver() {
        val solver = FakeSolver(answer("unsat"))
        val result = check("this is not an expression ???", solver)
        assertEquals(WellDefinedness.UNKNOWN, result.wellDefinedness)
        assertTrue(result.diagnostics.isNotEmpty())
        assertEquals(0, solver.invocations)
    }

    @Test
    fun checkWritesNothingToStdout() {
        val original = System.out
        val captured = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(captured))
            WdFacade.check("true")
            check("x / y", FakeSolver(answer("unsat")))
        } finally {
            System.setOut(original)
        }
        assertEquals("", captured.toString())
    }

    @Test
    fun oldBooleanApiIsKeptForCompat() {
        assertEquals(true, WdFacade.isWelldefined("true"))
    }
}
