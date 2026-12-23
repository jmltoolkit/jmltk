/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.JavaParser
import com.github.javaparser.ast.expr.Expression
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.wd.WDVisitorExpr
import org.junit.jupiter.api.Assertions.assertEquals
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

    private fun eval(expr: String): Pair<SExpr, SmtQuery> {
        val parser = JavaParser()
        val parsed = parser.parseJmlExpression<Expression>(expr)
        assertTrue(parsed.isSuccessful, "$expr: ${parsed.problems}")
        val query = SmtQuery()
        val translator = BitVectorArithmeticTranslator(query)
        val visitor = WDVisitorExpr(query, translator)
        return parsed.result.orElseThrow().accept(visitor, null) to query
    }

    private fun SExpr.allAtoms(): List<SAtom> = when (this) {
        is SAtom -> listOf(this)
        is SList -> elements.flatMap { it.allAtoms() }
        else -> emptyList()
    }

    @Test
    fun fieldAccessRequiresNonNullReceiverButThisIsNonNull() {
        val fieldTerm = eval("o.f").first
        assertFalse(fieldTerm.toString() == "true", "field receiver must carry a non-null obligation: $fieldTerm")
        assertTrue(
            fieldTerm.allAtoms().any { it.value.startsWith("null") },
            "field receiver must be compared against null: $fieldTerm"
        )
        assertEquals("true", eval("this.f").first.toString())
    }

    @Test
    fun methodCallRequiresNonNullReceiver() {
        val callTerm = eval("o.foo()").first
        assertFalse(callTerm.toString() == "true", "method receiver must carry a non-null obligation: $callTerm")
        assertTrue(
            callTerm.allAtoms().any { it.value.startsWith("null") },
            "method receiver must be compared against null: $callTerm"
        )
        assertEquals("true", eval("this.foo()").first.toString())
    }

    @Test
    fun arrayAccessChecksNullAndBounds() {
        val (term, _) = eval("a[i]")
        val atoms = term.allAtoms().map { it.value }
        assertTrue(atoms.any { it.startsWith("null") }, "array must be checked non-null: $term")
        assertTrue(atoms.any { it == "bv\$length" }, "array length must be checked: $term")
        assertTrue(atoms.any { it == "bvsle" }, "lower bound 0 <= i must be checked: $term")
        assertTrue(atoms.any { it == "bvslt" }, "upper bound i < a.length must be checked: $term")
    }

    @Test
    fun oldAndFreshValidateArityAndLabels() {
        assertEquals("false", eval("\\old()").first.toString())
        assertEquals("false", eval("\\fresh()").first.toString())
        assertEquals("false", eval("\\old(x, 42)").first.toString())
        assertEquals("false", eval("\\fresh(x, 1, 2)").first.toString())

        val freshTerm = eval("\\fresh(x)").first
        assertFalse(freshTerm.toString() == "true", "\\fresh(x) must require x non-null: $freshTerm")
        assertTrue(
            freshTerm.allAtoms().any { it.value.startsWith("null") },
            "\\fresh(x) must compare x against null: $freshTerm"
        )

        val freshWithLabel = eval("\\fresh(x, label)").first
        assertFalse(freshWithLabel.toString() == "false")
        assertTrue(freshWithLabel.allAtoms().any { it.value.startsWith("null") }, freshWithLabel.toString())

        assertEquals("true", eval("\\old(x, label)").first.toString())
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
