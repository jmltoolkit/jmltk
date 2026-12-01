/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.expr.Expression
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JmlMatchSmtTest {
    @Test
    fun lowersMatchThroughTheConfiguredHandler() {
        val expr: Expression =
            StaticJavaParser.parseJmlExpression(
                "\\match xs { case nil() => 0; case cons(h, t) => 1; }"
            )
        val q = SmtQuery()
        val tr =
            JmlExpr2Smt(
                q,
                IntArithmeticTranslator(q),
                datatypeHandler = { call ->
                    if (call.nameAsString == "nil") SmtTermFactory.symbol("nil") else null
                },
                matchHandler = { SmtTermFactory.symbol("handled_match") },
            )
        val term = expr.accept(tr, null)
        assertTrue(term.toString().contains("handled_match"))
    }
}
