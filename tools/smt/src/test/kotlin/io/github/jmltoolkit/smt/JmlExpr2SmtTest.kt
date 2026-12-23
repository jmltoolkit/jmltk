/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlSetComprehensionExpr
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.smt.solver.Solver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JmlExpr2SmtTest {
    private val parser: JavaParser
    private val parent: Node

    init {
        val config = ParserConfiguration()
        config.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
        config.setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        parser = JavaParser(config)
        val result = parser.parse(javaClass.classLoader.getResourceAsStream("Test.java"))
        assertTrue(result.isSuccessful, "Error during parsing: ${result.problems}")
        parent = result.result.get().getType(0)
    }

    private fun expr(input: String): Expression {
        val result = parser.parseJmlExpression<Expression>(input)
        assertTrue(result.isSuccessful, "Error during parsing: $input: ${result.problems}")
        val expression = result.result.get()
        expression.setParentNode(parent)
        return expression
    }

    private fun translate(input: String, useInt: Boolean): Pair<SExpr, SmtQuery> {
        val query = SmtQuery()
        val term = SMTFacade.toSmt(expr(input), query, useInt)
        return term to query
    }

    private fun assertSolverAccepts(query: SmtQuery) {
        if (!Z3.z3Installed()) return
        query.checkSat()
        val answer = Solver().run(query)
        assertEquals(emptyList<String>(), answer.consumeErrors(), query.toString())
    }

    @Test
    fun emptyArrayInitializerEmitsValidBooleanAssertions() {
        val (term, query) = translate("new int[] {}", true)
        val text = query.toString()
        assertTrue(text.contains("(declare-const anon_array_1 (Array Int Int))"), text)
        assertTrue(text.contains("(declare-fun int\$length ((Array Int Int)) Int)"), text)
        assertTrue(text.contains("(assert (= (int\$length anon_array_1) 0))"), text)
        assertFalse(text.contains("(assert (store"), text)
        assertEquals("anon_array_1", term.toString())
        assertSolverAccepts(query)
    }

    @Test
    fun nonEmptyArrayInitializerAssertsSelectsAndLength() {
        val (term, query) = translate("new int[] {1, 2}", true)
        val text = query.toString()
        assertTrue(text.contains("(assert (= (int\$length anon_array_1) 2))"), text)
        assertTrue(text.contains("(assert (= (select anon_array_1 0) 1))"), text)
        assertTrue(text.contains("(assert (= (select anon_array_1 1) 2))"), text)
        assertFalse(text.contains("(assert (store"), text)
        assertEquals("anon_array_1", term.toString())
        assertSolverAccepts(query)

        val (_, boundedQuery) = translate("new int[] {1, 2}", false)
        val boundedText = boundedQuery.toString()
        assertTrue(boundedText.contains("(declare-const anon_array_1 (Array (_ BitVec 32) (_ BitVec 32)))"), boundedText)
        assertTrue(boundedText.contains("(select anon_array_1 ((_ int2bv 32) 0))"), boundedText)
        assertSolverAccepts(boundedQuery)
    }

    @Test
    fun arrayAccessPromotesByteIndexInBoundedMode() {
        val (term, query) = translate("ary[(byte) 1]", false)
        assertEquals(SmtType.getBitVec(32), term.smtType)
        val text = term.toString()
        assertTrue(text.startsWith("(select ary"), text)
        assertTrue(text.contains("extract 7 0"), text)
        assertTrue(text.contains("sign_extend 24"), text)
        assertTrue(query.toString().contains("(declare-const ary (Array (_ BitVec 32) (_ BitVec 32)))"))
    }

    @Test
    fun instanceofIsFalseForNullAndStaticallyIncompatibleTypes() {
        val (nullCase, _) = translate("null instanceof String", true)
        assertEquals("false", nullCase.toString())
        assertEquals(SmtType.BOOL, nullCase.smtType)

        val (incompatible, _) = translate("words instanceof String", true)
        assertEquals("false", incompatible.toString())

        val compatible = expr("a instanceof String")
        val error = assertThrows(UnsupportedFeatureException::class.java) {
            SMTFacade.toSmt(compatible, SmtQuery(), true)
        }
        assertTrue(error.message!!.contains("instanceof"), error.message)
    }

    @Test
    fun castAndFloatingPointLiteralsTranslate() {
        val (charCast, _) = translate("(char) 200", false)
        assertEquals(SmtType.getBitVec(16), charCast.smtType)
        assertEquals(ResolvedPrimitiveType.CHAR, charCast.javaType)
        assertTrue(charCast.toString().contains("extract 15 0"), charCast.toString())

        val (byteCast, _) = translate("(byte) 300", true)
        assertEquals(ResolvedPrimitiveType.BYTE, byteCast.javaType)
        assertEquals(
            "(ite (>= (mod 300 256) 128) (- (mod 300 256) 256) (mod 300 256))",
            byteCast.toString()
        )

        val (doubleLiteral, _) = translate("0.5", true)
        assertEquals(SmtType.FP64, doubleLiteral.smtType)
        assertTrue(doubleLiteral.toString().startsWith("(fp #b0 #b01111111110 #b000"), doubleLiteral.toString())

        val (floatLiteral, _) = translate("0.5f", true)
        assertEquals(SmtType.FP32, floatLiteral.smtType)
        assertTrue(floatLiteral.toString().startsWith("(fp #b0 #b01111110 #b000"), floatLiteral.toString())
    }

    @Test
    fun methodCallReportsUnsupportedNodeText() {
        val error = assertThrows(UnsupportedFeatureException::class.java) {
            translate("a.toString()", true)
        }
        assertTrue(error.message!!.contains("a.toString()"), error.message)
    }

    @Test
    fun nestedUnsupportedExpressionsThrowUnsupportedFeatureException() {
        val binding = VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), "i")
        val comprehension = JmlSetComprehensionExpr(binding, BooleanLiteralExpr(true))
        val nestedComprehension = BinaryExpr(IntegerLiteralExpr("1"), comprehension, BinaryExpr.Operator.PLUS)
        val comprehensionError = assertThrows(UnsupportedFeatureException::class.java) {
            SMTFacade.toSmt(nestedComprehension, SmtQuery(), true)
        }
        assertTrue(comprehensionError.message!!.contains(comprehension.toString()), comprehensionError.message)

        val declaration = VariableDeclarationExpr(
            VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), "x", IntegerLiteralExpr("1"))
        )
        val nestedDeclaration = BinaryExpr(IntegerLiteralExpr("1"), declaration, BinaryExpr.Operator.PLUS)
        val declarationError = assertThrows(UnsupportedFeatureException::class.java) {
            SMTFacade.toSmt(nestedDeclaration, SmtQuery(), true)
        }
        assertTrue(declarationError.message!!.contains(declaration.toString()), declarationError.message)
    }

    @Test
    fun quantifiedTranslationDoesNotReparentOriginalOperands() {
        for (input in listOf(
            "(\\forall int i; i >= 0; i < 10)",
            "(\\exists int i; i >= 0; i < 10)"
        )) {
            val quantifier = expr(input) as JmlQuantifiedExpr
            val children = quantifier.expressions.toList()
            assertEquals(2, children.size, input)
            children.forEach { child ->
                assertTrue(child.parentNode.orElse(null) === quantifier, "$input child was not parented to quantifier")
            }

            val query = SmtQuery()
            SMTFacade.toSmt(quantifier, query, true)

            val after = quantifier.expressions.toList()
            assertEquals(children, after, "$input operands were replaced")
            after.forEachIndexed { index, child ->
                assertTrue(
                    child.parentNode.orElse(null) === quantifier,
                    "$input child $index was reparented by translation"
                )
            }
        }
    }

    @Test
    fun unsupportedExpressionNeverReturnsNull() {
        val error = assertThrows(UnsupportedFeatureException::class.java) {
            translate("a = b", true)
        }
        assertTrue(error.message!!.contains("a = b"), error.message)
    }
}
