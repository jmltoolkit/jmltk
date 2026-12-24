/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.Z3
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.smt.solver.AppendableTo
import io.github.jmltoolkit.smt.solver.SExprParser
import io.github.jmltoolkit.smt.solver.Solver
import io.github.jmltoolkit.smt.solver.SolverAnswer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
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

    private fun parseCommands(query: String): List<SExpr> =
        SExprParser.parseAll(StringReader(query))

    private fun List<SExpr>.declaredSort(name: String): SExpr? =
        firstNotNullOfOrNull { command ->
            if (command is SList &&
                command.elements.size == 3 &&
                (command.elements[0] as? SAtom)?.value == "declare-const" &&
                (command.elements[1] as? SAtom)?.value == name
            ) {
                command.elements[2]
            } else {
                null
            }
        }

    private fun SExpr.structuralEquals(other: SExpr): Boolean = when (this) {
        is SAtom -> other is SAtom && value == other.value

        is SList ->
            other is SList &&
            elements.size == other.elements.size &&
            elements.indices.all { index -> elements[index].structuralEquals(other.elements[index]) }

        else -> false
    }

    private fun SExpr.containsSubterm(target: SExpr): Boolean =
        structuralEquals(target) || (this is SList && elements.any { it.containsSubterm(target) })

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
            val commands = parseCommands(query)
            val ySort = commands.declaredSort("y")
            assertTrue(
                ySort != null && ySort.structuralEquals(SmtTermFactory.type(SmtType.BV32)),
                "y must be declared at BV32 in BOUNDED mode: $query"
            )
            assertTrue(
                commands.any { it.containsSubterm(SmtTermFactory.makeBitvector(32, 0L)) },
                "zero divisor comparison must use BV32 zero: $query"
            )
        }

        val intSolver = FakeSolver(answer("unsat"))
        val intResult = WdFacade.check(
            "x / y",
            WdOptions(solver = intSolver, useIntArithmetic = true)
        )
        assertEquals(WellDefinedness.WELL_DEFINED, intResult.wellDefinedness)
        val intQuery = intSolver.lastQuery!!
        val intCommands = parseCommands(intQuery)
        val intYSort = intCommands.declaredSort("y")
        assertTrue(
            intYSort != null && intYSort.structuralEquals(SmtTermFactory.type(SmtType.INT)),
            "y must be declared at Int in UNBOUNDED mode: $intQuery"
        )
        assertTrue(
            intCommands.any { it.containsSubterm(SmtTermFactory.makeInt("0")) },
            "zero divisor comparison must use Int zero: $intQuery"
        )
    }

    @Test
    fun variableDenominatorIsRejectedSemanticallyWhenZ3Available() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 is not installed")
        for (operator in listOf("/", "%")) {
            val result = WdFacade.check("x $operator y")
            assertEquals(WellDefinedness.NOT_WELL_DEFINED, result.wellDefinedness, result.diagnostics.toString())
            assertEquals(emptyList<String>(), result.diagnostics, result.diagnostics.toString())
        }
    }

    @Test
    fun shortCircuitAndConditionalGuardsAreWellDefinedWhenZ3Available() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 is not installed")
        for (expr in listOf(
            "x != 0 && 1 / x > 0",
            "x == 0 || 1 / x == 0",
            "x != 0 ==> 1 / x > 0",
            "x != 0 ? 1 / x : 0"
        )) {
            val result = WdFacade.check(expr)
            assertEquals(WellDefinedness.WELL_DEFINED, result.wellDefinedness, "$expr: ${result.diagnostics}")
        }
        val unguarded = WdFacade.check("1 / x > 0")
        assertEquals(
            WellDefinedness.NOT_WELL_DEFINED,
            unguarded.wellDefinedness,
            unguarded.diagnostics.toString()
        )
    }

    @Test
    fun implicationGuardsFieldAccessWhenZ3Available() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 is not installed")
        val config = ParserConfiguration().apply {
            languageLevel = ParserConfiguration.LanguageLevel.JAVA_21
            setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        }
        val parser = JavaParser(config)
        val unit = parser.parse("class Holder { int length; Holder a; }")
        assertTrue(unit.isSuccessful, unit.problems.toString())
        val holder = unit.result.get().getType(0)
        val parsedExpr = parser.parseJmlExpression<Expression>("a != null ==> a.length > 0")
        assertTrue(parsedExpr.isSuccessful, parsedExpr.problems.toString())
        val expr = parsedExpr.result.get()
        expr.setParentNode(holder)
        val result = WdFacade.check(expr)
        assertEquals(WellDefinedness.WELL_DEFINED, result.wellDefinedness, result.diagnostics.toString())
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
    fun objectSortIsDeclaredBeforeResolvedReferenceDeclarations() {
        val config = ParserConfiguration().apply {
            languageLevel = ParserConfiguration.LanguageLevel.JAVA_21
            setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        }
        val parser = JavaParser(config)
        val unit = parser.parse("class Holder { Object o; }")
        assertTrue(unit.isSuccessful, unit.problems.toString())
        val holder = unit.result.get().getType(0)
        val parsedExpr = parser.parseJmlExpression<Expression>("o.f")
        assertTrue(parsedExpr.isSuccessful, parsedExpr.problems.toString())
        val expr = parsedExpr.result.get()
        expr.setParentNode(holder)

        val solver = FakeSolver(answer("unsat"))
        val result = WdFacade.check(expr, WdOptions(solver = solver))
        assertEquals(WellDefinedness.WELL_DEFINED, result.wellDefinedness, result.diagnostics.toString())
        val query = solver.lastQuery!!
        val commands = parseCommands(query)
        val sortDeclarationIndex = commands.indexOfFirst { command ->
            command is SList &&
                command.elements.size == 3 &&
                (command.elements[0] as? SAtom)?.value == "declare-sort" &&
                (command.elements[1] as? SAtom)?.value == "U"
        }
        assertTrue(sortDeclarationIndex >= 0, "U must be declared: $query")
        val objectSort = SmtTermFactory.type(SmtType.JAVA_OBJECT)
        val oDeclarationIndex = commands.indexOfFirst { command ->
            command is SList &&
                command.elements.size == 3 &&
                (command.elements[0] as? SAtom)?.value == "declare-const" &&
                (command.elements[1] as? SAtom)?.value == "o"
        }
        assertTrue(oDeclarationIndex >= 0, "o must be declared: $query")
        val oSort = commands.declaredSort("o")
        assertTrue(
            oSort != null && oSort.structuralEquals(objectSort),
            "o must be declared at the object sort U: $query"
        )
        assertTrue(
            sortDeclarationIndex < oDeclarationIndex,
            "declare-sort U must precede declare-const o U: $query"
        )
    }

    @Test
    fun staticReceiverResolvedReferenceOrderingIsStable() {
        val config = ParserConfiguration().apply {
            languageLevel = ParserConfiguration.LanguageLevel.JAVA_21
            setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        }
        val parser = JavaParser(config)
        val unit = parser.parse("class Holder { int[] ary; }")
        assertTrue(unit.isSuccessful, unit.problems.toString())
        val holder = unit.result.get().getType(0)
        val parsedExpr = parser.parseJmlExpression<Expression>("(\\forall int e : ary; e > 0)")
        assertTrue(parsedExpr.isSuccessful, parsedExpr.problems.toString())
        val expr = parsedExpr.result.get()
        expr.setParentNode(holder)

        val solver = FakeSolver(answer("unsat"))
        val result = WdFacade.check(expr, WdOptions(solver = solver))
        assertEquals(WellDefinedness.WELL_DEFINED, result.wellDefinedness, result.diagnostics.toString())
        val query = solver.lastQuery!!
        val commands = parseCommands(query)
        assertTrue(commands.any { (it as? SList)?.elements?.firstOrNull().let { h -> (h as? SAtom)?.value } == "declare-sort" }, query)
        assertTrue(!query.contains("(declare-const e "), "resolver-backed element variable must be bound: $query")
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
    @Suppress("DEPRECATION")
    fun oldBooleanApiIsKeptForCompat() {
        assertEquals(true, WdFacade.isWelldefined("true"))
    }
}
