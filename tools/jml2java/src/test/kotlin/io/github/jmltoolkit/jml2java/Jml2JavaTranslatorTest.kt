/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.printer.DefaultPrettyPrinter
import com.google.common.truth.Truth
import org.junit.jupiter.api.Test

/**
 * @author Alexander Weigl
 * @version 1 (11.10.22)
 */
internal class Jml2JavaTranslatorTest {
    @Test
    fun test() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 0 <= x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("0")
    }

    @Test
    fun test2() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 5 < x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("5 + 1")
    }

    @Test
    fun test3() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 2+1 < x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("2 + 1 + 1")
    }

    @Test
    fun test6() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int y; 2+1 < y < a.length; y%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "y")
        Truth.assertThat(bound.toString()).isEqualTo("2 + 1 + 1")
    }

    @Test
    fun test4() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 0 < x && x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("0 + 1")
    }

    @Test
    fun test5() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 0 <= x && x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("0")
    }

    @Test
    fun testUpperBoundFromMultiCompare() {
        val strict = com.github.javaparser.StaticJavaParser.parseJmlExpression(
            "(\\forall int i; 0 <= i < n; i < n)"
        ) as JmlQuantifiedExpr
        val translator = Jml2JavaTranslator()
        Truth.assertThat(translator.findUpperBound(strict, "i").toString()).isEqualTo("n")

        val inclusive = com.github.javaparser.StaticJavaParser.parseJmlExpression(
            "(\\forall int i; 0 <= i <= n; i < n)"
        ) as JmlQuantifiedExpr
        Truth.assertThat(translator.findUpperBound(inclusive, "i").toString()).isEqualTo("n + 1")
    }

    @Test
    fun classicForallOverRange() {
        val out = translate("(\\forall int i; 0 <= i < n; a[i] > 0)")
        Truth.assertThat(out).contains("int high_1; { high_1 = n; }")
        Truth.assertThat(out).contains("while (i < high_1 && result_0)")
        Truth.assertThat(out).contains("result_0 = result_0 && pred_2;")
        Truth.assertThat(out).contains("i++;")
        Truth.assertThat(out).doesNotContain("if (pred_2)")
        Truth.assertThat(out).endsWith("} result_0")
    }

    @Test
    fun classicForallFalsePredicateMakesResultFalse() {
        val out = translate("(\\forall int i; 0 <= i < n; false)")
        Truth.assertThat(out).contains("boolean result_0 = true;")
        Truth.assertThat(out).contains("result_0 = result_0 && pred_2;")
        Truth.assertThat(out).contains("while (i < high_1 && result_0)")
        Truth.assertThat(out).doesNotContain("if (pred_2)")
    }

    @Test
    fun classicExistsOverRange() {
        val out = translate("(\\exists int i; 0 <= i < n; a[i] == 42)")
        Truth.assertThat(out).contains("boolean result_0 = false;")
        Truth.assertThat(out).contains("while (i < high_1 && !result_0)")
        Truth.assertThat(out).contains("result_0 = result_0 || pred_2;")
        Truth.assertThat(out).contains("i++;")
        Truth.assertThat(out).endsWith("} result_0")
    }

    @Test
    fun elementAndRangeExists() {
        val element = translate("(\\exists int e : a; e > 0)")
        Truth.assertThat(element).contains("boolean result_0 = false;")
        Truth.assertThat(element).contains("for (int e : a)")
        Truth.assertThat(element).contains("result_0 = result_0 || pred_1;")
        Truth.assertThat(element).endsWith("} result_0")

        val range = translate("(\\exists int i : 0..n; a[i] > 0)")
        Truth.assertThat(range).contains("boolean result_0 = false;")
        Truth.assertThat(range).contains("for (int i = 0; i < n; i++)")
        Truth.assertThat(range).contains("result_0 = result_0 || pred_1;")
        Truth.assertThat(range).endsWith("} result_0")
    }

    @Test
    fun classicSumAndCountIncrementLoopVariable() {
        val sum = translate("(\\sum int x; 0 <= x && x < n; x * x)")
        Truth.assertThat(sum).contains("int high_1; { high_1 = n; }")
        Truth.assertThat(sum).contains("sum_0 += x * x; x++;")

        val count = translate("(\\num_of int x; 0 <= x < n; x % 2 == 0)")
        Truth.assertThat(count).contains("int high_1; { high_1 = n; }")
        Truth.assertThat(count).contains("pred_2 = x % 2 == 0;")
        Truth.assertThat(count).contains("if (pred_2) ++num_0; x++;")
    }

    @Test
    fun preservesUnaryNotAroundQuantifier() {
        val (block, result) = translateParsed("!(\\forall int e : a; e > 0)")
        Truth.assertThat(result.toString()).isEqualTo("!result_0")
        Truth.assertThat(DefaultPrettyPrinter().print(block)).contains("boolean result_0 = true;")
    }

    @Test
    fun preservesMethodCallArgumentWrappingQuantifier() {
        val (block, result) = translateParsed("foo((\\sum int e : a; e))")
        Truth.assertThat(result.toString()).isEqualTo("foo(sum_0)")
        Truth.assertThat(DefaultPrettyPrinter().print(block)).contains("int sum_0 = 0;")
    }

    @Test
    fun preservesFieldAccessOnQuantifier() {
        val (_, result) = translateParsed("(\\sum int e : a; e).field")
        Truth.assertThat(result.toString()).isEqualTo("sum_0.field")
    }

    @Test
    fun preservesCastAroundQuantifier() {
        val (_, result) = translateParsed("(long) (\\sum int e : a; e)")
        Truth.assertThat(result.toString()).isEqualTo("(long) sum_0")
    }

    @Test
    fun preservesConditionalWithQuantifiedCondition() {
        val (block, result) = translateParsed("(\\sum int e : a; e) > 0 ? x : y")
        Truth.assertThat(result.toString()).isEqualTo("sum_0 > 0 ? x : y")
        Truth.assertThat(DefaultPrettyPrinter().print(block)).contains("sum_0")
    }

    @Test
    fun preservesArrayAccessIndexQuantifier() {
        val (_, result) = translateParsed("ary[(\\sum int e : a; e)]")
        Truth.assertThat(result.toString()).isEqualTo("ary[sum_0]")
    }

    @Test
    fun translatesMultiCompareExpressionToConjunction() {
        val (block, result) = translateParsed("a < b < c")
        Truth.assertThat(result.toString()).isEqualTo("a < b && b < c")
        Truth.assertThat(block.statements).isEmpty()
    }

    @Test
    fun preservesEnclosedExpression() {
        val (_, result) = translateParsed("((\\sum int e : a; e))")
        Truth.assertThat(result.toString()).isEqualTo("(sum_0)")
    }

    private fun translateParsed(expr: String): Pair<com.github.javaparser.ast.stmt.BlockStmt, Expression> {
        val e: Expression = com.github.javaparser.StaticJavaParser.parseJmlExpression(expr)
        val actual = Jml2JavaFacade.translate(e)
        val result = requireNotNull(actual.b)
        val source = "class T { Object m() { ${actual.a} return $result; } }"
        try {
            com.github.javaparser.StaticJavaParser.parse(source)
        } catch (e: Exception) {
            error("Generated Java did not parse:\n$source\n$e")
        }
        return Pair(actual.a, result)
    }

    private fun translate(expr: String): String {
        val e: Expression = com.github.javaparser.StaticJavaParser.parseJmlExpression(expr)
        val actual = Jml2JavaFacade.translate(e)
        val dpp = DefaultPrettyPrinter()
        val sblock = dpp.print(actual.a)
        val sexpr = dpp.print(actual.b)
        return "$sblock $sexpr".replace("\\s+".toRegex(), " ").trim { it <= ' ' }
    }
}
