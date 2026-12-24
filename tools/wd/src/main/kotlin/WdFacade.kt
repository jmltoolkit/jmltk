/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.expr.Expression
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.IntArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.solver.Solver
import io.github.jmltoolkit.smt.solver.SolverAnswer
import java.io.IOException

/**
 * Configuration for [WdFacade.check].
 *
 * Example:
 * ```
 * val options = WdOptions(timeoutMillis = 5_000L)
 * val result = WdFacade.check("x / 2", options)
 * ```
 *
 * @property parserConfiguration parser configuration used when checking a
 *   string expression; `null` uses the default JML expression parser. Inject a
 *   configuration with a symbol resolver to resolve fields/arrays.
 * @property timeoutMillis per-query solver deadline in milliseconds (`0` uses
 *   the solver's configured default)
 * @property solver the SMT solver runner; inject a stub for tests
 * @property useIntArithmetic use the UNBOUNDED mathematical-integer encoding
 *   instead of the default BOUNDED bit-vector encoding
 */
data class WdOptions(
    val parserConfiguration: ParserConfiguration? = null,
    val timeoutMillis: Long = 0L,
    val solver: Solver = Solver(),
    val useIntArithmetic: Boolean = false
)

/**
 * Facade to inspect the *well-definedness* of JML/Java expressions.
 *
 * Example:
 * ```
 * val result = WdFacade.check("x / 2")
 * if (result.wellDefinedness == WellDefinedness.WELL_DEFINED) {
 *     // no undefined operation
 * }
 * ```
 *
 * The facade translates the expression's WD obligations through [WDVisitorExpr]
 * and asks SMT to refute them. Solver errors, timeouts, missing Z3, parse
 * failures and unsupported constructs are reported as
 * [WellDefinedness.UNKNOWN] with diagnostics; they never masquerade as
 * [WellDefinedness.NOT_WELL_DEFINED]. The boolean [isWellDefined] convenience
 * throws [WdCheckException] for [WellDefinedness.UNKNOWN].
 *
 * @author Alexander Weigl
 * @version 1 (28.01.24)
 */
object WdFacade {
    /**
     * Checks the JML expression [expr] and returns its three-state result.
     */
    @JvmOverloads
    fun check(expr: String, options: WdOptions = WdOptions()): WdResult {
        val config = options.parserConfiguration ?: ParserConfiguration().apply {
            setProcessJml(false)
        }
        return check(JavaParser(config), expr, options)
    }

    /**
     * Parses [expr] with [parser] and checks its well-definedness. Parse errors
     * return [WellDefinedness.UNKNOWN] with the parser problems as diagnostics.
     */
    @JvmOverloads
    fun check(parser: JavaParser, expr: String, options: WdOptions = WdOptions()): WdResult {
        val parsed = parser.parseJmlExpression<Expression>(expr)
        if (!parsed.isSuccessful || parsed.result.isEmpty) {
            val problems = parsed.problems.map { problem -> problem.toString() }
            val diagnostics = if (problems.isEmpty()) {
                listOf("Failed to parse JML expression: $expr")
            } else {
                problems
            }
            return WdResult.unknown(diagnostics)
        }
        return check(parsed.result.get(), options)
    }

    /**
     * Checks an already parsed [expression].
     */
    @JvmOverloads
    fun check(expression: Expression, options: WdOptions = WdOptions()): WdResult {
        val query = SmtQuery()
        val translator: ArithmeticTranslator = if (options.useIntArithmetic) {
            IntArithmeticTranslator(query)
        } else {
            BitVectorArithmeticTranslator(query)
        }
        val visitor = WDVisitorExpr(query, translator)
        val wd = try {
            expression.accept(visitor, null)
        } catch (e: RuntimeException) {
            val reason = e.message ?: e.javaClass.name
            return WdResult.unknown("Failed to translate expression: $reason")
        }
        if (visitor.unsupportedFeatures.isNotEmpty()) {
            return WdResult.unknown(visitor.unsupportedFeatures)
        }
        if (wd == SmtTermFactory.makeTrue()) {
            return WdResult.wellDefined()
        }
        if (wd == SmtTermFactory.makeFalse()) {
            return WdResult.notWellDefined()
        }
        query.addAssert(SmtTermFactory.not(wd))
        query.checkSat()
        val answer = try {
            options.solver.run(query, null, { false }, options.timeoutMillis)
        } catch (e: IOException) {
            val reason = e.message ?: e.javaClass.name
            return WdResult.unknown("Solver error: $reason")
        } catch (e: RuntimeException) {
            val reason = e.message ?: e.javaClass.name
            return WdResult.unknown("Solver error: $reason")
        }
        return interpretAnswer(answer)
    }

    /**
     * Boolean convenience wrapper over [check]: returns `true` for
     * [WellDefinedness.WELL_DEFINED] and `false` for
     * [WellDefinedness.NOT_WELL_DEFINED].
     *
     * @throws WdCheckException when the result is [WellDefinedness.UNKNOWN]
     */
    @JvmOverloads
    fun isWellDefined(expr: String, options: WdOptions = WdOptions()): Boolean =
        requireBoolean(check(expr, options))

    /**
     * Boolean convenience wrapper over [check].
     *
     * @throws WdCheckException when the result is [WellDefinedness.UNKNOWN]
     */
    @JvmOverloads
    fun isWellDefined(parser: JavaParser, expr: String, options: WdOptions = WdOptions()): Boolean =
        requireBoolean(check(parser, expr, options))

    /**
     * Boolean convenience wrapper over [check].
     *
     * @throws WdCheckException when the result is [WellDefinedness.UNKNOWN]
     */
    @JvmOverloads
    fun isWellDefined(expression: Expression, options: WdOptions = WdOptions()): Boolean =
        requireBoolean(check(expression, options))

    /**
     * Legacy boolean spelling kept for callers of the original API. Prefer
     * [check] or [isWellDefined]; a solver error throws [WdCheckException].
     */
    @Deprecated("Use check(expr) for a structured result or isWellDefined(expr).")
    fun isWelldefined(expr: String): Boolean = isWellDefined(expr)

    /**
     * Legacy boolean spelling kept for callers of the original API. Prefer
     * [check] or [isWellDefined]; a solver error throws [WdCheckException].
     */
    @Deprecated("Use check(parser, expr) for a structured result or isWellDefined(parser, expr).")
    fun isWelldefined(parser: JavaParser, expr: String): Boolean = isWellDefined(parser, expr)

    private fun requireBoolean(result: WdResult): Boolean = when (result.wellDefinedness) {
        WellDefinedness.WELL_DEFINED -> true

        WellDefinedness.NOT_WELL_DEFINED -> false

        WellDefinedness.UNKNOWN -> {
            val diagnostics = result.diagnostics.joinToString("; ")
            val message = if (diagnostics.isEmpty()) {
                "Well-definedness check is unknown"
            } else {
                "Well-definedness check is unknown: $diagnostics"
            }
            throw WdCheckException(message, result)
        }
    }

    private fun interpretAnswer(answer: SolverAnswer): WdResult {
        val errors = answer.consumeErrors()
        if (errors.isNotEmpty()) {
            return WdResult.unknown(errors.map { message -> "Solver error: $message" })
        }
        if (answer.status != SolverAnswer.Status.COMPLETE) {
            val diagnostics = buildList {
                add("Solver run did not complete: ${answer.status}")
                if (answer.stderr.isNotBlank()) add("Solver stderr: ${answer.stderr.trim()}")
            }
            return WdResult.unknown(diagnostics)
        }
        return when {
            answer.isSymbol("unsat") -> WdResult.wellDefined()

            answer.isSymbol("sat") -> WdResult.notWellDefined()

            answer.isSymbol("unknown") -> {
                val diagnostics = buildList {
                    add("Solver returned unknown")
                    if (answer.stderr.isNotBlank()) add("Solver stderr: ${answer.stderr.trim()}")
                }
                WdResult.unknown(diagnostics)
            }

            else -> {
                val actual = try {
                    answer.peek().toString()
                } catch (e: IllegalStateException) {
                    "<no answer>"
                }
                val diagnostics = buildList {
                    add("Unexpected solver answer: $actual (status=${answer.status})")
                    if (answer.stderr.isNotBlank()) add("Solver stderr: ${answer.stderr.trim()}")
                }
                WdResult.unknown(diagnostics)
            }
        }
    }
}
