/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.solver

import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import java.io.PrintWriter
import java.io.StringWriter
import java.util.function.Consumer

/**
 * The answers parsed from one solver run, together with the run's completion
 * [status] and diagnostics.
 *
 * Example:
 * ```
 * val answer = Solver().run("(check-sat)")
 * answer.expectSat() // throws with the actual answer on mismatch
 * answer.consume()
 * ```
 *
 * Accessors are safe on empty or non-atom answers: [isSymbol] returns `false`,
 * [errorMessage] returns `null`, and [expectSymbol] reports both the expected
 * symbol and the actual answer.
 *
 * @param answers the parsed top-level S-expression answers in arrival order
 * @param status whether the run completed normally, timed out or was cancelled
 * @param exitCode the solver process exit code when the process terminated
 * @param stderr the captured solver standard error output (empty when none)
 *
 * @author Alexander Weigl
 * @version 1 (08.08.22)
 */
class SolverAnswer(
    private val answers: List<SExpr>,
    val status: Status = Status.COMPLETE,
    val exitCode: Int? = null,
    val stderr: String = "",
) {
    /** How a solver run ended. */
    enum class Status { COMPLETE, TIMEOUT, CANCELLED }

    private var currentPos = 0

    fun expectSat(): SolverAnswer = expectSymbol("sat")

    fun expectUnsat(): SolverAnswer = expectSymbol("unsat")

    fun expectUnknown(): SolverAnswer = expectSymbol("unknown")

    /**
     * Requires the next answer to be the atom [symbol].
     *
     * @throws IllegalStateException with expected and actual answer diagnostics
     */
    fun expectSymbol(symbol: String): SolverAnswer {
        val actual = answers.getOrNull(currentPos)
        if ((actual as? SAtom)?.value != symbol) {
            throw IllegalStateException(
                "Unexpected solver answer: expected '$symbol' but got " +
                    "${describe(actual)} at position $currentPos of ${answers.size} (status=$status)"
            )
        }
        return this
    }

    /** Returns whether the next answer is the atom [symbol]; safe on empty/non-atom answers. */
    fun isSymbol(symbol: String): Boolean {
        val actual = answers.getOrNull(currentPos) as? SAtom ?: return false
        return actual.value == symbol
    }

    /** The next answer, or throws [IllegalStateException] when the answer list is exhausted. */
    fun peek(): SExpr =
        answers.getOrNull(currentPos)
            ?: throw IllegalStateException(
                "No solver answer at position $currentPos of ${answers.size} (status=$status)"
            )

    fun consume() {
        currentPos++
    }

    /**
     * Consumes consecutive `(error "…")` answers and returns their messages.
     * Malformed `(error)` forms are reported as `(malformed error)` and consumed
     * instead of throwing.
     */
    fun consumeErrors(): List<String> {
        val seq: MutableList<String> = ArrayList()
        while (currentPos < answers.size) {
            val message = errorMessage ?: break
            seq.add(message)
            consume()
        }
        return seq
    }

    /**
     * The message of the next answer when it is an `(error "…")` form, or `null`
     * when the next answer is absent or not an error. Safe on non-atom answers.
     */
    val errorMessage: String?
        get() {
            val expr = answers.getOrNull(currentPos) ?: return null
            val list = expr as? SList ?: return null
            if (list.size == 0) return null
            val head = (list.get(0) as? SAtom)?.value ?: return null
            if (head != "error") return null
            if (list.size < 2) return "(malformed error)"
            val message = list.get(1)
            return if (message is SAtom) unquoteString(message.value) else message.toString()
        }

    private fun unquoteString(text: String): String =
        if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            text.substring(1, text.length - 1).replace("\"\"", "\"")
        } else {
            text
        }

    private fun describe(expr: SExpr?): String = expr?.toString() ?: "<no answer>"

    override fun toString(): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        answers.forEach(
            Consumer { a: SExpr ->
                a.appendTo(pw)
                pw.println()
            }
        )
        return sw.toString()
    }
}
