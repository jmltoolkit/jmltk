/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.JavaParser
import com.github.javaparser.ast.expr.Expression
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.wd.WDVisitorExpr
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class WDVisitorRegressionTest {
    private fun wd(expr: String): String {
        val parser = JavaParser()
        val parsed = parser.parseJmlExpression<Expression>(expr)
        assertTrue(parsed.isSuccessful, parsed.problems.toString())
        val query = SmtQuery()
        val translator = BitVectorArithmeticTranslator(query)
        val visitor = WDVisitorExpr(query, translator)
        return parsed.result.orElseThrow().accept(visitor, null).toString()
    }

    @Test
    fun quantifierBindsVariablesAndChecksBodyWellDefinedness() {
        val result = wd("(\\forall int i; true; 10 / 0 > 0)")
        assertTrue(result.contains("(i (_ BitVec 32))"), result)
        assertFalse(result.contains("forall ()"), result)
        // the division by zero in the body must be checked, not just the filter
        assertTrue(result.contains("int2bv"), result)
    }

    @Test
    fun quantifierBindsAllVariables() {
        val result = wd("(\\forall int i, j; true; i < j)")
        assertTrue(result.contains("(i (_ BitVec 32))"), result)
        assertTrue(result.contains("(j (_ BitVec 32))"), result)
        assertFalse(result.contains("forall ()"), result)
    }

    @Test
    fun chooseQuantifierRespectsFilterAndBody() {
        val result = wd("(\\choose int i; true; 10 / 0 > 0)")
        assertTrue(result.contains("(i (_ BitVec 32))"), result)
        assertTrue(result.contains("exists ("), result)
        // the body well-definedness must be checked in addition to the filter
        assertTrue(result.contains("int2bv"), result)
    }

    @Test
    fun methodCallIncludesScopeWellDefinedness() {
        val scopeWd = wd("10 / 0")
        val result = wd("(10 / 0).foo()")
        assertTrue(result.contains(scopeWd), "$result should contain $scopeWd")
    }

    @Test
    fun methodCallIncludesArgumentWellDefinedness() {
        val argWd = wd("20 / 0")
        val result = wd("x.foo(20 / 0)")
        assertTrue(result.contains(argWd), "$result should contain $argWd")
    }
}
