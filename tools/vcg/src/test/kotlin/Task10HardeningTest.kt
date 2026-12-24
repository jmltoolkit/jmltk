/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.Z3
import io.github.jmltoolkit.smt.solver.SExprParser
import io.github.jmltoolkit.smt.solver.SolverAnswer
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test

/** Regression tests for the Task 10 test-hardening helpers. */
class Task10HardeningTest {
    @Test
    fun `solver error helper rejects a deliberately malformed query`() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val query = SmtQuery()
        query.push()
        query.addAssert(
            SmtTermFactory.equality(SmtTermFactory.makeInt("1"), SmtTermFactory.makeBoolean(true))
        )
        query.checkSat()
        query.pop()
        val result = VcgResult(
            query,
            listOf(
                VerificationCondition(
                    "T#m()#bad-1@1:1",
                    "malformed sort test",
                    SmtTermFactory.makeTrue(),
                    null,
                    "assert",
                )
            ),
        )
        // A malformed query makes the solver answer with an `(error ...)` form; the
        // helper must reject it with the error message and query, not ignore it.
        val answer = SolverAnswer(listOf(SExprParser.parse("(error \"invalid sort: Int vs Bool\")")!!))
        val ex = assertThrows(AssertionError::class.java) {
            SolverTimeouts.assertNoSolverErrors(answer, result, "malformed query")
        }
        assertTrue(ex.message!!.contains("solver reported"), ex.message)
        assertTrue(ex.message!!.contains("malformed query"), ex.message)
        assertTrue(ex.message!!.contains("(assert (= 1 true))"), ex.message)
    }
}
