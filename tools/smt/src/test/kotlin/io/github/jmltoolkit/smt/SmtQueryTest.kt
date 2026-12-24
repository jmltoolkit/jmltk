/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.smt.solver.SExprParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmtQueryTest {
    private val parser: JavaParser
    private val parent: Node

    init {
        val config = ParserConfiguration()
        config.setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        parser = JavaParser(config)
        val result = parser.parse(javaClass.classLoader.getResourceAsStream("Test.java"))
        assertTrue(result.isSuccessful, "Error during parsing")
        parent = result.result.get().getType(0)
    }

    private fun parseExpr(input: String): Expression {
        val result = parser.parseJmlExpression<Expression>(input)
        assertTrue(result.isSuccessful, "Error during parsing: $input: ${result.problems}")
        val expr = result.result.get()
        expr.setParentNode(parent)
        return expr
    }

    @Test
    fun pushPopRemovesThePushedFrameAndRejectsUnderflow() {
        val q = SmtQuery()
        q.push()
        q.pop()
        assertThrows(IllegalStateException::class.java) { q.pop() }
        // the root frame is still intact after matched push/pop pairs
        q.declareConst("x", SmtType.INT)
        assertEquals(
            "(push)\n(pop)\n(declare-const x Int)\n",
            q.toString()
        )
    }

    @Test
    fun poppedDeclarationsAreNoLongerActive() {
        val q = SmtQuery()
        q.push()
        assertTrue(q.declareConst("inner", SmtType.INT))
        q.pop()
        // the declaration disappeared with its frame, so it can be declared again
        assertTrue(q.declareConst("inner", SmtType.INT))
    }

    @Test
    fun declareConstRejectsDuplicatesAndConflicts() {
        val q = SmtQuery()
        assertTrue(q.declareConst("x", SmtType.INT))
        assertFalse(q.declareConst("x", SmtType.INT))
        assertThrows(IllegalArgumentException::class.java) { q.declareConst("x", SmtType.BOOL) }
        assertEquals(1, q.toString().lines().count { it.startsWith("(declare-const x") })
    }

    @Test
    fun declareFunEmitsTracksAndDeduplicatesSignatures() {
        val q = SmtQuery()
        assertTrue(q.declareFun("f", listOf(SmtType.INT), SmtType.BOOL))
        assertFalse(q.declareFun("f", listOf(SmtType.INT), SmtType.BOOL))
        assertThrows(IllegalArgumentException::class.java) {
            q.declareFun("f", listOf(SmtType.BOOL), SmtType.BOOL)
        }
        assertThrows(IllegalArgumentException::class.java) {
            q.declareConst("f", SmtType.INT)
        }
        assertEquals(
            "(declare-fun f (Int) Bool)\n",
            q.toString()
        )
    }

    @Test
    fun addCommandTracksRawDeclarations() {
        val q = SmtQuery()
        q.addCommand(SExprParser.parse("(declare-const raw Int)")!!)
        assertFalse(q.declareConst("raw", SmtType.INT))
        assertThrows(IllegalArgumentException::class.java) { q.declareConst("raw", SmtType.BOOL) }

        q.addCommand(SExprParser.parse("(declare-fun g (Int) Bool)")!!)
        assertFalse(q.declareFun("g", listOf(SmtType.INT), SmtType.BOOL))
        assertEquals(1, q.toString().lines().count { it == "(declare-const raw Int)" })
        assertEquals(1, q.toString().lines().count { it == "(declare-fun g (Int) Bool)" })
    }

    @Test
    fun freshNamesAreQueryScoped() {
        val first = SmtQuery()
        assertEquals("anon_array_1", first.freshName("anon_array_"))
        assertEquals("anon_array_2", first.freshName("anon_array_"))
        assertEquals("__RAND_1", first.freshName("__RAND_"))
        assertEquals("anon_array_1", SmtQuery().freshName("anon_array_"))
    }

    @Test
    fun twoTranslationsIntoTheSameQueryUseDistinctNames() {
        val q = SmtQuery()
        SMTFacade.toSmt(parseExpr("new int[3]"), q, true)
        SMTFacade.toSmt(parseExpr("new int[3]"), q, true)
        val text = q.toString()
        assertTrue(text.contains("(declare-const anon_array_1"), text)
        assertTrue(text.contains("(declare-const anon_array_2"), text)
    }

    @Test
    fun translatorRandomVariablesAlsoUseQueryScopedNames() {
        val q = SmtQuery()
        val translator = IntArithmeticTranslator(q)
        val a = translator.makeIntVar()
        val b = translator.makeIntVar()
        assertTrue(a.toString() != b.toString(), "$a and $b must differ")
        assertTrue(q.toString().contains("(declare-const __RAND_1"), q.toString())
        assertTrue(q.toString().contains("(declare-const __RAND_2"), q.toString())
    }

    @Test
    fun fieldAccessDeclaresUninterpretedFunctionsOnce() {
        val q = SmtQuery()
        val expr = parseExpr("this.self.self.ary[0] == 1")
        SMTFacade.toSmt(expr, q, true)
        SMTFacade.toSmt(expr, q, true)
        val text = q.toString()
        assertTrue(text.contains("(declare-fun self (U) U)"), text)
        assertTrue(text.contains("(declare-fun ary (U) (Array Int Int))"), text)
        assertEquals(1, text.lines().count { it == "(declare-fun self (U) U)" })
    }

    @Test
    fun arrayLengthDeclaresTheMatchingUninterpretedFunction() {
        val unbounded = SmtQuery()
        SMTFacade.toSmt(
            parseExpr("(\\forall int i; 0<=i<ary.length; ary[i] == i)"),
            unbounded,
            true
        )
        assertTrue(
            unbounded.toString().contains("(declare-fun int\$length ((Array Int Int)) Int)"),
            unbounded.toString()
        )

        val bounded = SmtQuery()
        SMTFacade.toSmt(
            parseExpr("(\\forall int i; 0<=i<ary.length; ary[i] == i)"),
            bounded,
            false
        )
        assertTrue(
            bounded.toString().contains(
                "(declare-fun bv\$length ((Array (_ BitVec 32) (_ BitVec 32))) (_ BitVec 32))"
            ),
            bounded.toString()
        )
    }
}
