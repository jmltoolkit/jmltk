/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.JavaParser
import com.github.javaparser.ast.expr.Expression
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class WDVisitorRegressionTest {
    private fun eval(expr: String): Pair<SExpr, SmtQuery> {
        val parser = JavaParser()
        val parsed = parser.parseJmlExpression<Expression>(expr)
        assertTrue(parsed.isSuccessful, "$expr: ${parsed.problems}")
        val query = SmtQuery()
        val translator = BitVectorArithmeticTranslator(query)
        val visitor = WDVisitorExpr(query, translator)
        val term = parsed.result.orElseThrow().accept(visitor, null)
        assertTrue(visitor.unsupportedFeatures.isEmpty(), visitor.unsupportedFeatures.toString())
        return term to query
    }

    private fun wd(expr: String): SExpr = eval(expr).first

    private fun assertIsTrue(term: SExpr, message: String = "") {
        assertTrue(
            term.structuralEquals(SmtTermFactory.makeTrue()),
            if (message.isEmpty()) "expected true but got $term" else "$message: $term"
        )
    }

    private fun assertIsFalse(term: SExpr, message: String = "") {
        assertTrue(
            term.structuralEquals(SmtTermFactory.makeFalse()),
            if (message.isEmpty()) "expected false but got $term" else "$message: $term"
        )
    }

    private fun hasNullObligation(term: SExpr): Boolean =
        term.allAtoms().any { it.value.startsWith("null") }

    private fun assertBinderIsBitVector(term: SExpr, name: String) {
        val sort = term.findBinderSort(name)
        assertTrue(sort != null, "missing binder $name in $term")
        assertTrue(
            sort!!.structuralEquals(SmtTermFactory.type(SmtType.BV32)),
            "binder $name must have BV32 sort but got $sort"
        )
    }

    @Test
    fun fieldAccessRequiresNonNullReceiverButThisIsNonNull() {
        val fieldTerm = wd("o.f")
        assertFalse(fieldTerm.structuralEquals(SmtTermFactory.makeTrue()), "field receiver needs obligation: $fieldTerm")
        assertTrue(hasNullObligation(fieldTerm), "field receiver must be compared against null: $fieldTerm")
        assertIsTrue(wd("this.f"))
    }

    @Test
    fun methodCallRequiresNonNullReceiver() {
        val callTerm = wd("o.foo()")
        assertFalse(callTerm.structuralEquals(SmtTermFactory.makeTrue()), "method receiver needs obligation: $callTerm")
        assertTrue(hasNullObligation(callTerm), "method receiver must be compared against null: $callTerm")
        assertIsTrue(wd("this.foo()"))
    }

    @Test
    fun arrayAccessChecksNullAndBounds() {
        val term = wd("a[i]")
        val atoms = term.allAtoms().map { it.value }
        assertTrue(atoms.any { it.startsWith("null") }, "array must be checked non-null: $term")
        assertTrue(atoms.any { it == "bv\$length" }, "array length must be checked: $term")
        assertTrue(atoms.any { it == "bvsle" }, "lower bound 0 <= i must be checked: $term")
        assertTrue(atoms.any { it == "bvslt" }, "upper bound i < a.length must be checked: $term")
    }

    @Test
    fun oldAndFreshValidateArityAndLabels() {
        assertIsFalse(wd("\\old()"))
        assertIsFalse(wd("\\fresh()"))
        assertIsFalse(wd("\\old(x, 42)"))
        assertIsFalse(wd("\\fresh(x, 1, 2)"))

        val freshTerm = wd("\\fresh(x)")
        assertFalse(freshTerm.structuralEquals(SmtTermFactory.makeTrue()), "\\fresh(x) needs non-null: $freshTerm")
        assertTrue(hasNullObligation(freshTerm), "\\fresh(x) must compare x against null: $freshTerm")

        val freshWithLabel = wd("\\fresh(x, label)")
        assertFalse(freshWithLabel.structuralEquals(SmtTermFactory.makeFalse()))
        assertTrue(hasNullObligation(freshWithLabel), freshWithLabel.toString())

        assertIsTrue(wd("\\old(x, label)"))
    }

    @Test
    fun quantifierBindsVariablesAndChecksBodyWellDefinedness() {
        val result = wd("(\\forall int i; true; 10 / 0 > 0)")
        assertBinderIsBitVector(result, "i")
        assertFalse(result.hasEmptyBinder(), "quantifier must carry its binders: $result")
        // the division by zero in the body must be checked, not just the filter
        assertTrue(result.symbolCount("not") >= 1, "body division must produce an obligation: $result")
        assertTrue(result.allAtoms().any { it.value == "int2bv" }, result.toString())
    }

    @Test
    fun quantifierBindsAllVariables() {
        val result = wd("(\\forall int i, j; true; i < j)")
        assertBinderIsBitVector(result, "i")
        assertBinderIsBitVector(result, "j")
        assertFalse(result.hasEmptyBinder(), "quantifier must carry all binders: $result")
    }

    @Test
    fun chooseQuantifierRespectsFilterAndBody() {
        val result = wd("(\\choose int i; true; 10 / 0 > 0)")
        assertBinderIsBitVector(result, "i")
        assertTrue(result.allAtoms().any { it.value == "exists" }, "choose needs an exists quantifier: $result")
        // the body well-definedness must be checked in addition to the filter
        assertTrue(result.symbolCount("not") >= 1, "body division must produce an obligation: $result")
    }

    @Test
    fun methodCallIncludesScopeWellDefinedness() {
        val scopeWd = wd("10 / 0")
        val result = wd("(10 / 0).foo()")
        assertTrue(result.containsSubterm(scopeWd), "$result should contain $scopeWd")
    }

    @Test
    fun methodCallIncludesArgumentWellDefinedness() {
        val argWd = wd("20 / 0")
        val result = wd("x.foo(20 / 0)")
        assertTrue(result.containsSubterm(argWd), "$result should contain $argWd")
    }

    private fun SExpr.allAtoms(): List<SAtom> = when (this) {
        is SAtom -> listOf(this)
        is SList -> elements.flatMap { it.allAtoms() }
        else -> emptyList()
    }

    private fun SExpr.symbolCount(symbol: String): Int = allAtoms().count { it.value == symbol }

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

    private fun SExpr.findBinderSort(name: String): SExpr? {
        if (this !is SList) return null
        if (elements.size == 2 && (elements[0] as? SAtom)?.value == name) return elements[1]
        for (element in elements) {
            element.findBinderSort(name)?.let { return it }
        }
        return null
    }

    private fun SExpr.hasEmptyBinder(): Boolean {
        if (this !is SList) return false
        val head = (elements.firstOrNull() as? SAtom)?.value
        if ((head == "forall" || head == "exists") && elements.size >= 2) {
            val binders = elements[1] as? SList
            if (binders != null && binders.elements.isEmpty()) return true
        }
        return elements.any { it.hasEmptyBinder() }
    }
}
