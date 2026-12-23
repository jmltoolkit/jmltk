/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.ArrayCreationLevel
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.ArrayCreationExpr
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.expr.SwitchExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.expr.JmlBinaryInfixExpr
import com.github.javaparser.ast.jml.expr.JmlLetExpr
import com.github.javaparser.ast.jml.expr.JmlMatchArm
import com.github.javaparser.ast.jml.expr.JmlMatchExpr
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import com.github.javaparser.ast.jml.expr.JmlWildcardPattern
import com.github.javaparser.ast.stmt.SwitchEntry
import com.github.javaparser.ast.type.PrimitiveType
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Solver-free coverage tests for [WDVisitorExpr]: every expression node kind must
 * produce a non-null well-definedness formula without throwing.
 */
internal class WDVisitorExprTest {
    private val parser = JavaParser(
        ParserConfiguration().apply {
            languageLevel = ParserConfiguration.LanguageLevel.JAVA_21
        }
    )

    private fun parse(expr: String): Expression {
        val parsed = parser.parseJmlExpression<Expression>(expr)
        assertTrue(parsed.isSuccessful, "$expr: ${parsed.problems}")
        return parsed.result.orElseThrow()
    }

    private fun run(
        expr: Expression,
        useInt: Boolean = false
    ): Triple<SExpr, SmtQuery, WDVisitorExpr> {
        val query = SmtQuery()
        val translator = if (useInt) {
            io.github.jmltoolkit.smt.IntArithmeticTranslator(query)
        } else {
            BitVectorArithmeticTranslator(query)
        }
        val visitor = WDVisitorExpr(query, translator)
        val term = expr.accept(visitor, null)
        return Triple(term, query, visitor)
    }

    private fun eval(expr: Expression): Pair<SExpr, SmtQuery> {
        val (term, query, _) = run(expr)
        return term to query
    }

    private fun wd(expr: String): Pair<SExpr, SmtQuery> = eval(parse(expr))

    private fun divisionByZero(): Expression =
        BinaryExpr(IntegerLiteralExpr("1"), IntegerLiteralExpr("0"), BinaryExpr.Operator.DIVIDE)

    @Test
    fun literalsAndClassExpressionsAreWellDefined() {
        val expressions = listOf(
            "true",
            "false",
            "null",
            "\"text\"",
            "String.class",
            "1L",
            "'c'",
            "1.0",
            "42"
        )
        for (text in expressions) {
            val (term, _) = wd(text)
            assertEquals(SmtTermFactory.makeTrue(), term, "WD of literal $text")
        }
        val (boolean, _) = eval(BooleanLiteralExpr(true))
        assertEquals(SmtTermFactory.makeTrue(), boolean)
    }

    @Test
    fun comparisonAndNullExpressionsDoNotThrow() {
        for (text in listOf("x == null", "this.x > 0", "s.equals(\"a\")", "x / 2L")) {
            val (term, _) = wd(text)
            assertTrue(term.toString().isNotEmpty(), "no term for $text")
        }
        val (division, _) = wd("x / 2L")
        assertTrue(division.symbolCount("not") >= 1, "division must check non-zero divisor: $division")
    }

    @Test
    fun conditionalChecksConditionAndBothBranches() {
        val (term, _) = wd("c ? 1 / 0 : 2 / 0")
        assertTrue(term.symbolCount("not") >= 2, "both branches must be checked: $term")
    }

    @Test
    fun objectCreationChecksScopeAndArguments() {
        val (term, _) = wd("new Foo(1 / 0)")
        assertTrue(term.symbolCount("not") >= 1, "constructor argument must be checked: $term")
    }

    @Test
    fun arrayCreationChecksDimensionsAndOptionalInitializer() {
        val (withDimension, _) = wd("new int[1 / 0]")
        assertTrue(withDimension.symbolCount("not") >= 1, "dimension must be checked: $withDimension")

        val (withInitializer, _) = wd("new int[] {1 / 0}")
        assertTrue(withInitializer.symbolCount("not") >= 1, "initializer must be checked: $withInitializer")

        val withoutInitializer = ArrayCreationExpr(
            PrimitiveType.intType(),
            NodeList(ArrayCreationLevel(IntegerLiteralExpr("3"))),
            null
        )
        val (term, _) = eval(withoutInitializer)
        assertEquals(SmtTermFactory.makeTrue(), term)
    }

    @Test
    fun switchExpressionChecksSelectorAndEntries() {
        val selector = divisionByZero()
        val entry = SwitchEntry(
            NodeList(),
            SwitchEntry.Type.EXPRESSION,
            NodeList(com.github.javaparser.ast.stmt.ExpressionStmt(divisionByZero()))
        )
        val (term, _) = eval(SwitchExpr(selector, NodeList(entry)))
        assertTrue(term.symbolCount("not") >= 2, "selector and entry must be checked: $term")

        val parsedTerm = wd("switch (x) { case 1 -> 1 / 0; default -> 2 / 0; }").first
        assertTrue(parsedTerm.symbolCount("not") >= 2, "parsed switch entries must be checked: $parsedTerm")
    }

    @Test
    fun multiCompareChecksAllOperands() {
        val expr = JmlMultiCompareExpr(
            NodeList(divisionByZero(), IntegerLiteralExpr("2"), divisionByZero()),
            JmlMultiCompareExpr.Operators(
                listOf(BinaryExpr.Operator.LESS, BinaryExpr.Operator.LESS)
            )
        )
        val (term, _) = eval(expr)
        assertTrue(term.symbolCount("not") >= 2, "all operands must be checked: $term")
    }

    @Test
    fun binaryInfixChecksBothOperands() {
        val expr = JmlBinaryInfixExpr(divisionByZero(), divisionByZero(), SimpleName("==>"))
        val (term, _) = eval(expr)
        assertTrue(term.symbolCount("not") >= 2, "both operands must be checked: $term")
    }

    @Test
    fun matchChecksSelectorAndArmBodies() {
        val expr = JmlMatchExpr(
            divisionByZero(),
            NodeList(JmlMatchArm(JmlWildcardPattern(), divisionByZero()))
        )
        val (term, _) = eval(expr)
        assertTrue(term.symbolCount("not") >= 2, "selector and arm body must be checked: $term")
    }

    @Test
    fun letChecksInitializersAndBody() {
        val let = JmlLetExpr(
            VariableDeclarationExpr(
                VariableDeclarator(
                    PrimitiveType.intType(),
                    "x",
                    divisionByZero()
                )
            ),
            BinaryExpr(NameExpr("x"), IntegerLiteralExpr("0"), BinaryExpr.Operator.GREATER)
        )
        val (term, _) = eval(let)
        assertFalse(term == SmtTermFactory.makeTrue(), "\\let initializer 1/0 is not well-defined: $term")
        assertTrue(term.symbolCount("not") >= 1, "division by zero in initializer must be checked: $term")

        val (parsed, _) = wd("(\\let int x = 1 / 0; x > 0)")
        assertFalse(parsed == SmtTermFactory.makeTrue(), "parsed \\let initializer must be checked: $parsed")
    }

    @Test
    fun variableDeclarationChecksInitializers() {
        val expr = VariableDeclarationExpr(
            VariableDeclarator(PrimitiveType.intType(), "x", divisionByZero())
        )
        val (term, _) = eval(expr)
        assertTrue(term.symbolCount("not") >= 1, "initializer must be checked: $term")
    }

    @Test
    fun elementDomainQuantifierRequiresNonNullDomain() {
        val (arrayDomain, _) = wd("(\\forall int e : ary; e > 0)")
        assertFalse(arrayDomain == SmtTermFactory.makeTrue(), "array domain must carry a non-null obligation: $arrayDomain")
        assertTrue(
            arrayDomain.allAtoms().any { atom -> atom.value.startsWith("null") },
            "non-null obligation must compare the domain against null: $arrayDomain"
        )

        val (rangeDomain, _) = wd("(\\forall int i : 0..n; i > 0)")
        assertEquals(SmtTermFactory.makeTrue(), rangeDomain)
    }

    @Test
    fun quantifiedValueTranslationUsesBoundVariables() {
        val (forallTerm, forallQuery, forallVisitor) =
            run(parse("(\\forall int i; i != 0; 10 / i > 0)"))
        assertTrue(forallVisitor.unsupportedFeatures.isEmpty(), forallVisitor.unsupportedFeatures.toString())
        assertFalse(
            forallQuery.toString().contains("(declare-const i "),
            "bound variable must not be declared as a free constant: $forallQuery"
        )
        assertTrue(forallTerm.allAtoms().any { it.value == "i" }, "binder/value must reference i: $forallTerm")

        val (chooseTerm, chooseQuery, chooseVisitor) =
            run(parse("(\\choose int i; true; i > 0)"))
        assertTrue(chooseVisitor.unsupportedFeatures.isEmpty(), chooseVisitor.unsupportedFeatures.toString())
        assertFalse(
            chooseQuery.toString().contains("(declare-const i "),
            "choose variable must not be declared as a free constant: $chooseQuery"
        )
        assertTrue(chooseTerm.allAtoms().any { it.value == "exists" }, "choose needs an exists term: $chooseTerm")
        assertTrue(chooseTerm.allAtoms().any { it.value == "i" }, "choose body must reference i: $chooseTerm")
    }

    @Test
    fun quantifierBinderTypesUseTranslatorSorts() {
        val (arrayTerm, _) = eval(parse("(\\forall int[] a; true; true)"))
        assertEquals(
            "(Array (_ BitVec 32) (_ BitVec 32))",
            arrayTerm.findBinderSort("a")?.toString(),
            "bounded array binder must use the active bit-vector index sort: $arrayTerm"
        )

        val (intArrayTerm, _) = run(parse("(\\forall int[] a; true; true)"), useInt = true).let { it.first to it.second }
        assertEquals(
            "(Array Int Int)",
            intArrayTerm.findBinderSort("a")?.toString(),
            "unbounded array binder must use Int sorts: $intArrayTerm"
        )

        val (refTerm, refQuery) = eval(parse("(\\forall String s; true; true)"))
        assertEquals("U", refTerm.findBinderSort("s")?.toString(), "reference binder uses the object sort: $refTerm")
        assertTrue(
            refQuery.toString().contains("(declare-sort U 0)"),
            "object sort must be declared for reference binders: $refQuery"
        )
    }

    @Test
    fun methodCallInTranslatedValueIsStructuredUnsupported() {
        val (_, _, filterVisitor) = run(parse("(\\forall int i; x.equals(y) != 0; true)"))
        assertTrue(
            filterVisitor.unsupportedFeatures.any { it.contains("equals") },
            "unsupported method call must be reported as a diagnostic: ${filterVisitor.unsupportedFeatures}"
        )

        val (_, _, forallVisitor) = run(parse("(\\forall int i; true; foo())"))
        assertTrue(
            forallVisitor.unsupportedFeatures.isEmpty(),
            "\\forall must not translate the body value: ${forallVisitor.unsupportedFeatures}"
        )

        val (chooseTerm, _, chooseVisitor) = run(parse("(\\choose int i; true; foo())"))
        assertTrue(
            chooseVisitor.unsupportedFeatures.any { it.contains("foo") },
            "\\choose must translate its body value and report unsupported calls: ${chooseVisitor.unsupportedFeatures}"
        )
        assertTrue(chooseTerm.toString().isNotEmpty())
    }

    @Test
    fun implicationLoweringDoesNotMutateInputAst() {
        val parsed = parse("a ==> b") as BinaryExpr
        val left = parsed.left
        val right = parsed.right
        assertTrue(left.parentNode.orElse(null) === parsed)
        assertTrue(right.parentNode.orElse(null) === parsed)

        eval(parsed)

        assertTrue(parsed.left === left, "left operand was replaced")
        assertTrue(parsed.right === right, "right operand was replaced")
        assertTrue(left.parentNode.orElse(null) === parsed, "left operand was reparented")
        assertTrue(right.parentNode.orElse(null) === parsed, "right operand was reparented")
    }

    private fun SExpr.allAtoms(): List<SAtom> = when (this) {
        is SAtom -> listOf(this)
        is SList -> elements.flatMap { it.allAtoms() }
        else -> emptyList()
    }

    private fun SExpr.symbolCount(symbol: String): Int = allAtoms().count { it.value == symbol }

    private fun SExpr.findBinderSort(name: String): SExpr? {
        if (this !is SList) return null
        if (elements.size == 2 && (elements[0] as? SAtom)?.value == name) return elements[1]
        for (element in elements) {
            element.findBinderSort(name)?.let { return it }
        }
        return null
    }
}
