/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.printer.DefaultPrettyPrinter
import com.google.common.truth.Truth
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayOutputStream
import java.net.URI
import javax.tools.DiagnosticCollector
import javax.tools.FileObject
import javax.tools.ForwardingJavaFileManager
import javax.tools.JavaFileManager
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.StandardJavaFileManager
import javax.tools.ToolProvider

/**
 * @author Alexander Weigl
 * @version 1 (11.10.22)
 */
internal class Jml2JavaTranslatorTest {
    @Test
    fun lowerBoundFromMultiCompare() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 0 <= x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("0")
    }

    @Test
    fun strictLowerBoundAddsOne() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 5 < x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("5 + 1")
    }

    @Test
    fun strictLowerBoundOfBinaryExpressionAddsOne() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 2+1 < x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("2 + 1 + 1")
    }

    @Test
    fun strictLowerBoundOfBinaryExpressionForDifferentVariable() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int y; 2+1 < y < a.length; y%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "y")
        Truth.assertThat(bound.toString()).isEqualTo("2 + 1 + 1")
    }

    @Test
    fun strictLowerBoundFromConjunctionAddsOne() {
        val n1: JmlQuantifiedExpr =
            com.github.javaparser.StaticJavaParser.parseJmlExpression("(\\forall int x; 0 < x && x < a.length; x%2==0)")
        val bound = Jml2JavaTranslator.findLowerBound(n1, "x")
        Truth.assertThat(bound.toString()).isEqualTo("0 + 1")
    }

    @Test
    fun inclusiveLowerBoundFromConjunction() {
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
        Truth.assertThat(out).contains("int high_1 = n;")
        Truth.assertThat(out).contains("while (i < high_1 && result_0)")
        Truth.assertThat(out).contains("result_0 = result_0 && (a[i] > 0);")
        Truth.assertThat(out).contains("i++;")
        Truth.assertThat(out).doesNotContain("if (pred_2)")
        Truth.assertThat(out).endsWith("} result_0")
    }

    @Test
    fun classicForallFalsePredicateMakesResultFalse() {
        val out = translate("(\\forall int i; 0 <= i < n; false)")
        Truth.assertThat(out).contains("boolean result_0 = true;")
        Truth.assertThat(out).contains("result_0 = result_0 && (false);")
        Truth.assertThat(out).contains("while (i < high_1 && result_0)")
    }

    @Test
    fun classicExistsOverRange() {
        val out = translate("(\\exists int i; 0 <= i < n; a[i] == 42)")
        Truth.assertThat(out).contains("boolean result_0 = false;")
        Truth.assertThat(out).contains("while (i < high_1 && !result_0)")
        Truth.assertThat(out).contains("result_0 = result_0 || (a[i] == 42);")
        Truth.assertThat(out).contains("i++;")
        Truth.assertThat(out).endsWith("} result_0")
    }

    @Test
    fun elementAndRangeExists() {
        val element = translate("(\\exists int e : a; e > 0)")
        Truth.assertThat(element).contains("boolean result_0 = false;")
        Truth.assertThat(element).contains("for (int e : a)")
        Truth.assertThat(element).contains("result_0 = result_0 || (e > 0);")
        Truth.assertThat(element).endsWith("} result_0")

        val range = translate("(\\exists int i : 0..n; a[i] > 0)")
        Truth.assertThat(range).contains("boolean result_0 = false;")
        Truth.assertThat(range).contains("int high_1 = n;")
        Truth.assertThat(range).contains("for (int i = 0; i < high_1; i++)")
        Truth.assertThat(range).contains("result_0 = result_0 || (a[i] > 0);")
        Truth.assertThat(range).endsWith("} result_0")
    }

    @Test
    fun classicSumAndCountIncrementLoopVariable() {
        val sum = translate("(\\sum int x; 0 <= x && x < n; x * x)")
        Truth.assertThat(sum).contains("int high_1 = n;")
        Truth.assertThat(sum).contains("sum_0 += x * x; x++;")

        val count = translate("(\\num_of int x; 0 <= x < n; x % 2 == 0)")
        Truth.assertThat(count).contains("int high_1 = n;")
        Truth.assertThat(count).contains("if (x % 2 == 0) ++num_0; x++;")
    }

    @Test
    fun accumulatorTypesFollowBoundVariableAndCompile() {
        val product = translateParsed("(\\product double e : a; e + 1)")
        val productBlock = product.first.toString()
        Truth.assertThat(productBlock).containsMatch("double prod_\\d+ = 1\\.0;")
        assertCompiles(
            "public class Generated { public static double test(double[] a) { " +
                "${statementsOf(product.first)} return ${product.second}; } }"
        )
        val longSum = translateParsed("(\\sum long e : a; e)")
        Truth.assertThat(longSum.first.toString()).containsMatch("long sum_\\d+ = 0L;")
        assertCompiles(
            "public class Generated { public static long test(long[] a) { " +
                "${statementsOf(longSum.first)} return ${longSum.second}; } }"
        )
        val doubleSum = translateParsed("(\\sum double e : a; e)")
        Truth.assertThat(doubleSum.first.toString()).containsMatch("double sum_\\d+ = 0\\.0;")
        assertCompiles(
            "public class Generated { public static double test(double[] a) { " +
                "${statementsOf(doubleSum.first)} return ${doubleSum.second}; } }"
        )
    }

    @Test
    fun elementAccumulateTranslatesJmlFilters() {
        val implication = translateParsed("(\\sum int e : a; e != 0 ==> e > 0; e)")
        val implicationSource =
            "public class Generated { public static int test(int[] a) { " +
                "${statementsOf(implication.first)} return ${implication.second}; } }"
        assertCompiles(implicationSource)
        val implicationClass = compileAndLoad(implicationSource, "Generated")
        val implicationMethod =
            implicationClass.getMethod("test", IntArray::class.java)
        Truth.assertThat(implicationMethod.invoke(null, intArrayOf(1, -1, 0, 2))).isEqualTo(3)

        val nested = translateParsed("(\\sum int e : a; (\\forall int j : b; j != e); e)")
        val nestedSource =
            "public class Generated { public static int test(int[] a, int[] b) { " +
                "${statementsOf(nested.first)} return ${nested.second}; } }"
        assertCompiles(nestedSource)
        val nestedClass = compileAndLoad(nestedSource, "Generated")
        val nestedMethod =
            nestedClass.getMethod("test", IntArray::class.java, IntArray::class.java)
        Truth.assertThat(
            nestedMethod.invoke(null, intArrayOf(1, 2), intArrayOf(1))
        ).isEqualTo(2)
    }

    @Test
    fun boundExtractionPreservesResidualRangeConjuncts() {
        val (block, result) = translateParsed(
            "(\\forall int i; 0 <= i && i < n && m > 0; true)"
        )
        val source =
            "public class Generated { public static boolean test(int n, int m) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod(
            "test", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType
        )
        Truth.assertThat(method.invoke(null, 3, -1)).isEqualTo(true)
        Truth.assertThat(method.invoke(null, 3, 1)).isEqualTo(true)

        val pointwise = translateParsed(
            "(\\forall int i; 0 <= i && i < n && i != 2; a[i] > 0)"
        )
        val pointwiseSource =
            "public class Generated { public static boolean test(int n, int[] a) { " +
                "${statementsOf(pointwise.first)} return ${pointwise.second}; } }"
        assertCompiles(pointwiseSource)
        val pointwiseClass = compileAndLoad(pointwiseSource, "Generated")
        val pointwiseMethod = pointwiseClass.getMethod(
            "test", Int::class.javaPrimitiveType, IntArray::class.java
        )
        Truth.assertThat(pointwiseMethod.invoke(null, 3, intArrayOf(1, 1, 0))).isEqualTo(true)
        Truth.assertThat(pointwiseMethod.invoke(null, 3, intArrayOf(1, 0, 0))).isEqualTo(false)
    }

    @Test
    fun boundChoiceIgnoresPredicateAndRejectsMalformedShape() {
        val n = StaticJavaParser.parseJmlExpression(
            "(\\forall int i; 0 <= i && i < n; m <= i)"
        ) as JmlQuantifiedExpr
        Truth.assertThat(Jml2JavaTranslator.findLowerBound(n, "i").toString()).isEqualTo("0")
        Truth.assertThat(Jml2JavaTranslator().findUpperBound(n, "i").toString()).isEqualTo("n")
        assertUnsupported("(\\forall int x; x > 0; x < n; true)")
        val (block, result) = translateParsed("(\\forall int i; 0 <= i && i < n; m <= i)")
        assertCompiles(
            "public class Generated { public static boolean test(int n, int m) { " +
                "${statementsOf(block)} return $result; } }"
        )
    }

    @Test
    @Timeout(10)
    fun inclusiveUpperBoundDoesNotOverflow() {
        val (block, result) = translateParsed(
            "(\\forall int i; 2147483646 <= i <= n; true)"
        )
        Truth.assertThat(block.toString()).contains("break;")
        val source =
            "public class Generated { public static boolean test(int n) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", Int::class.javaPrimitiveType)
        Truth.assertThat(method.invoke(null, Int.MAX_VALUE)).isEqualTo(true)
    }

    @Test
    fun conditionalPromotesMixedBranchTypesWithJmlPrelude() {
        val (block, result) = translateParsed("cond ? (\\let int x = 1; x) : 2.5")
        val source =
            "public class Generated { public static double test(boolean cond) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", Boolean::class.javaPrimitiveType)
        Truth.assertThat(method.invoke(null, true)).isEqualTo(1.0)
        Truth.assertThat(method.invoke(null, false)).isEqualTo(2.5)
    }

    @Test
    fun qualifiedStaticMethodReceiverWithJmlArgumentCompiles() {
        val math = translateParsed("java.lang.Math.max((\\sum int e : a; e), 1)")
        val mathSource =
            "public class Generated { public static int test(int[] a) { " +
                "${statementsOf(math.first)} return ${math.second}; } }"
        assertCompiles(mathSource)
        val mathClass = compileAndLoad(mathSource, "Generated")
        val mathMethod = mathClass.getMethod("test", IntArray::class.java)
        Truth.assertThat(mathMethod.invoke(null, intArrayOf(5))).isEqualTo(5)

        val nested = translateParsed("Outer.Inner.m((\\sum int e : a; e), 1)")
        val nestedSource =
            "public class Generated { " +
                "static class Outer { static class Inner { static int m(int x, int y) { " +
                "return Math.max(x, y); } } } " +
                "public static int test(int[] a) { " +
                "${statementsOf(nested.first)} return ${nested.second}; } }"
        assertCompiles(nestedSource)
        val nestedClass = compileAndLoad(nestedSource, "Generated")
        val nestedMethod = nestedClass.getMethod("test", IntArray::class.java)
        Truth.assertThat(nestedMethod.invoke(null, intArrayOf(6))).isEqualTo(6)
    }

    @Test
    fun nestedArrayInitializerWithJmlElementCompiles() {
        val (block, result) = translateParsed("new int[][] {{1, 2}, {(\\sum int e : a; e)}}")
        val source =
            "public class Generated { public static int test(int[] a) { " +
                "${statementsOf(block)} int[][] value = $result; return value[1][0]; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", IntArray::class.java)
        Truth.assertThat(method.invoke(null, intArrayOf(3))).isEqualTo(3)
    }

    @Test
    fun nonCapturableOperandsWithLaterJmlPreludesCompile() {
        val lambda = translateParsed("foo((x) -> x + 1, (\\sum int e : a; e))")
        val lambdaSource =
            "public class Generated { " +
                "interface F { int apply(int x); } " +
                "static int foo(F f, int v) { return f.apply(v); } " +
                "public static int test(int[] a) { " +
                "${statementsOf(lambda.first)} return ${lambda.second}; } }"
        assertCompiles(lambdaSource)
        val lambdaClass = compileAndLoad(lambdaSource, "Generated")
        val lambdaMethod = lambdaClass.getMethod("test", IntArray::class.java)
        Truth.assertThat(lambdaMethod.invoke(null, intArrayOf(4))).isEqualTo(5)

        val methodRef = translateParsed("bar(String::valueOf, (\\sum int e : a; e))")
        val methodRefSource =
            "public class Generated { " +
                "static String bar(java.util.function.Function<Integer, String> f, int v) { " +
                "return f.apply(v); } " +
                "public static String test(int[] a) { " +
                "${statementsOf(methodRef.first)} return ${methodRef.second}; } }"
        assertCompiles(methodRefSource)
        val methodRefClass = compileAndLoad(methodRefSource, "Generated")
        val methodRefMethod = methodRefClass.getMethod("test", IntArray::class.java)
        Truth.assertThat(methodRefMethod.invoke(null, intArrayOf(7))).isEqualTo("7")
    }

    @Test
    fun evaluationOrderPreservedWhenLaterOperandHasJmlPreludes() {
        val methodCall = translateParsed("getObj().m((\\sum int e : getB(); e))")
        val arrayAccess = translateParsed("getArr()[(\\sum int e : getB(); e)]")
        val assignment = translateParsed("a[idx()] = (\\sum int e : getB(); e)")
        val constructor = translateParsed(
            "(new Box(tag(), (\\sum int e : getB(); e))).m(0)"
        )
        val source = """
            public class Generated {
                static StringBuilder log = new StringBuilder();
                static int idx() { log.append("idx"); return 0; }
                static int[] getArr() { log.append("arr"); return new int[] { 10, 20 }; }
                static int[] getB() { log.append("domain"); return new int[] { 1 }; }
                static Box getObj() { log.append("recv"); return new Box(); }
                static int tag() { log.append("first"); return 5; }
                static class Box {
                    int m(int x) { log.append("m"); return x; }
                    Box() {}
                    Box(int a, int b) { log.append("ctor"); }
                }
                public static String testMethodCall() {
                    log.setLength(0); ${statementsOf(methodCall.first)}
                    final var testResult = (${methodCall.second});
                    return log.toString() + ":" + testResult;
                }
                public static String testArrayAccess() {
                    log.setLength(0); ${statementsOf(arrayAccess.first)}
                    final var testResult = (${arrayAccess.second});
                    return log.toString() + ":" + testResult;
                }
                public static String testAssignment(int[] a) {
                    log.setLength(0); ${statementsOf(assignment.first)}
                    final var testResult = (${assignment.second});
                    return log.toString() + ":" + testResult;
                }
                public static String testConstructor() {
                    log.setLength(0); ${statementsOf(constructor.first)}
                    final var testResult = (${constructor.second});
                    return log.toString() + ":" + testResult;
                }
            }
        """.trimIndent()
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        Truth.assertThat(clazz.getMethod("testMethodCall").invoke(null))
            .isEqualTo("recvdomainm:1")
        Truth.assertThat(clazz.getMethod("testArrayAccess").invoke(null))
            .isEqualTo("arrdomain:20")
        Truth.assertThat(
            clazz.getMethod("testAssignment", IntArray::class.java)
                .invoke(null, intArrayOf(0, 1))
        ).isEqualTo("idxdomain:1")
        Truth.assertThat(clazz.getMethod("testConstructor").invoke(null))
            .isEqualTo("firstdomainctorm:0")
    }

    @Test
    fun parenthesizedRangeDomainIsUnwrappedAndUpperBoundHoisted() {
        val (block, result) = translateParsed("(\\num_of int i : (0..n); a[i] > 0)")
        Truth.assertThat(block.toString()).containsMatch("int high_\\d+ = n;")
        val source =
            "public class Generated { public static int test(int n, int[] a) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", Int::class.javaPrimitiveType, IntArray::class.java)
        Truth.assertThat(method.invoke(null, 3, intArrayOf(1, -1, 2))).isEqualTo(2)
    }

    @Test
    fun letTranslatesJmlInitializer() {
        val (block, result) = translateParsed("(\\let int x = (\\sum int e : a; e); x * 2)")
        val source =
            "public class Generated { public static int test(int[] a) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", IntArray::class.java)
        Truth.assertThat(method.invoke(null, intArrayOf(1, 2, 3))).isEqualTo(12)
    }

    @Test
    fun jmlInsideArrayDimensionIsTranslated() {
        val (block, result) = translateParsed("new int[(\\sum int e : a; e)]")
        val source =
            "public class Generated { public static int[] test(int[] a) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
    }

    @Test
    fun rangeOperatorOutsideDomainIsRejected() {
        val failure = assertUnsupported("1..n")
        Truth.assertThat(failure.message).contains("range")
    }

    @Test
    fun implicitAllowsLetWithJmlInitializer() {
        val (block, result) = translateParsed(
            "(\\forall int e : a; (\\let int y = e + 1; y > 0); e > 0)"
        )
        val source =
            "public class Generated { public static boolean test(int[] a) { " +
                "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
    }

    @Test
    fun implicationGuardsQuantifierPreludeForNullCheck() {
        val (block, result) = translateParsed(
            "a != null ==> (\\forall int i : 0..a.length; a[i] > 0)"
        )
        val source = "public class Generated { public static boolean test(int[] a) { " +
            "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", IntArray::class.java)
        Truth.assertThat(method.invoke(null, null as IntArray?)).isEqualTo(true)
        Truth.assertThat(method.invoke(null, intArrayOf(1, 2))).isEqualTo(true)
        Truth.assertThat(method.invoke(null, intArrayOf(1, -2))).isEqualTo(false)
    }

    @Test
    fun conditionalGuardsLetPreludeAndPreservesLaziness() {
        val (block, result) = translateParsed(
            "cond ? (\\let int x = Integer.parseInt(\"bad\"); x) : 0"
        )
        val source = "public class Generated { public static int test(boolean cond) { " +
            "${statementsOf(block)} return $result; } }"
        assertCompiles(source)
        val clazz = compileAndLoad(source, "Generated")
        val method = clazz.getMethod("test", Boolean::class.javaPrimitiveType)
        Truth.assertThat(method.invoke(null, false)).isEqualTo(0)
        val failure = assertThrows<java.lang.reflect.InvocationTargetException> {
            method.invoke(null, true)
        }
        Truth.assertThat(failure.cause).isInstanceOf(NumberFormatException::class.java)
    }

    @Test
    fun translateRejectsNullExpression() {
        assertThrows<IllegalArgumentException> { Jml2JavaFacade.translate(null) }
        assertThrows<IllegalArgumentException> { Jml2JavaFacade.containsJmlExpression(null) }
    }

    @Test
    fun unboundedQuantifierReportsUnsupportedWithRange() {
        val failure = assertUnsupported("(\\forall int x; x > 0)")
        Truth.assertThat(failure.message).contains("range")
    }

    @Test
    fun missingUpperBoundQuantifierReportsUnsupportedWithRange() {
        val failure = assertUnsupported("(\\forall int x; x > 2; x > 5 * z)")
        Truth.assertThat(failure.message).contains("upper bound")
    }

    @Test
    fun nonNumericClassicQuantifierReportsUnsupported() {
        val failure = assertUnsupported("(\\forall String s; 0 <= s && s < n; true)")
        Truth.assertThat(failure.message).contains("non-numeric")
    }

    @Test
    fun multiVariableClassicQuantifierReportsUnsupported() {
        val failure = assertUnsupported("(\\forall int x, y; 0 <= x && x < n; x < y)")
        Truth.assertThat(failure.message).contains("Multi-variable")
    }

    @Test
    fun unsupportedBinderReportsUnsupported() {
        val failure = assertUnsupported("(\\min int x; 0 <= x && x < n; x)")
        Truth.assertThat(failure.message).contains("binder")
    }

    @Test
    fun unsupportedOperatorReportsUnsupported() {
        val failure = assertUnsupported("a <: b")
        Truth.assertThat(failure.message).contains("operator")
    }

    @Test
    fun findBoundFailureReportsUnsupportedWithRange() {
        val n = StaticJavaParser.parseJmlExpression("(\\forall int x; true)") as JmlQuantifiedExpr
        val failure = assertThrows<UnsupportedJmlException> { Jml2JavaTranslator.findBound(n) }
        Truth.assertThat(failure.message).containsMatch("\\d+:\\d+-\\d+:\\d+")
    }

    @Test
    fun failureLeavesCallerBlockUnchanged() {
        val translator = Jml2JavaTranslator()
        val block = BlockStmt()
        block.addAndGetStatement(NameExpr("keep"))
        val before = block.toString()
        val bad: Expression = StaticJavaParser.parseJmlExpression(
            "(\\forall int x; 0 <= x && x < n; (\\min int y; 0 <= y && y < n; y) > 0)"
        )
        assertThrows<UnsupportedJmlException> { translator.accept(bad, block) }
        Truth.assertThat(block.toString()).isEqualTo(before)
    }

    private fun assertUnsupported(expr: String): UnsupportedJmlException {
        val parsed: Expression = StaticJavaParser.parseJmlExpression(expr)
        val failure = assertThrows<UnsupportedJmlException> { Jml2JavaFacade.translate(parsed) }
        Truth.assertThat(failure.message).containsMatch("\\d+:\\d+-\\d+:\\d+")
        return failure
    }

    @Test
    fun nestedQuantifiersUseUniqueDeclarationsAndCompile() {
        val (block, result) = translateParsed(
            "(\\forall int x : a; (\\exists int x : a; x > 0))"
        )
        assertUniqueDeclarations(block)
        assertCompiles(
            "class Generated { boolean test(int[] a) { ${statementsOf(block)} return $result; } }"
        )
    }

    @Test
    fun sequentialAcceptCallsShareNameScopeAndCompile() {
        val translator = Jml2JavaTranslator()
        val block = BlockStmt()
        val first = translator.accept(
            StaticJavaParser.parseJmlExpression("(\\sum int x; 0 <= x && x < n; x)"),
            block
        )
        val second = translator.accept(
            StaticJavaParser.parseJmlExpression("(\\sum int x; 0 <= x && x < n; x + 1)"),
            block
        )
        assertUniqueDeclarations(block)
        assertCompiles(
            "class Generated { int test(int n) { ${statementsOf(block)} return $first + $second; } }"
        )
    }

    @Test
    fun binderNamedLikeGeneratedPrefixDoesNotCollide() {
        val (block, result) = translateParsed("(\\forall int result_0 : a; result_0 > 0)")
        assertUniqueDeclarations(block)
        assertCompiles(
            "class Generated { boolean test(int[] a) { ${statementsOf(block)} return $result; } }"
        )
    }

    private fun statementsOf(block: BlockStmt): String =
        block.statements.joinToString("\n") { it.toString() }

    private fun assertUniqueDeclarations(block: BlockStmt) {
        val names = block.findAll(VariableDeclarator::class.java).map { it.nameAsString }
        Truth.assertWithMessage("Duplicate declarations: $names").that(names)
            .containsNoDuplicates()
    }

    private fun assertCompiles(source: String) {
        compileToBytes(source)
    }

    private fun compileAndLoad(source: String, className: String): Class<*> {
        val classes = compileToBytes(source)
        val loader = object : ClassLoader(Jml2JavaTranslatorTest::class.java.classLoader) {
            override fun findClass(name: String): Class<*> {
                val bytes = classes[name]?.toByteArray() ?: throw ClassNotFoundException(name)
                return defineClass(name, bytes, 0, bytes.size)
            }
        }
        return loader.loadClass(className)
    }

    private fun compileToBytes(source: String): Map<String, ByteArrayOutputStream> {
        val compiler = requireNotNull(ToolProvider.getSystemJavaCompiler()) {
            "JDK compiler is required for this test"
        }
        val standard = compiler.getStandardFileManager(null, null, null)
        val classes = mutableMapOf<String, ByteArrayOutputStream>()
        val manager = object : ForwardingJavaFileManager<StandardJavaFileManager>(standard) {
            override fun getJavaFileForOutput(
                location: JavaFileManager.Location?,
                className: String?,
                kind: JavaFileObject.Kind?,
                sibling: FileObject?
            ): JavaFileObject {
                requireNotNull(className)
                requireNotNull(kind)
                val bytes = ByteArrayOutputStream()
                classes[className] = bytes
                return object : SimpleJavaFileObject(
                    URI.create("string:///" + className.replace('.', '/') + kind.extension),
                    kind
                ) {
                    override fun openOutputStream() = bytes
                }
            }
        }
        val sourceFile = object : SimpleJavaFileObject(
            URI.create("string:///Generated.java"),
            JavaFileObject.Kind.SOURCE
        ) {
            override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = source
        }
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        manager.use {
            val success = compiler.getTask(
                null, it, diagnostics, listOf("-proc:none"), null, listOf(sourceFile)
            ).call()
            val messages = diagnostics.diagnostics.joinToString("\n") { it.toString() }
            Truth.assertWithMessage("Compilation failed: %s\n%s", messages, source)
                .that(success).isTrue()
        }
        return classes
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
        val (block, result) = translateParsed("ary[(\\sum int e : a; e)]")
        Truth.assertThat(result.toString()).matches("_gen_\\d+\\[sum_0]")
        Truth.assertThat(block.toString()).contains("= ary;")
    }

    @Test
    fun translationDoesNotMutateInputAst() {
        val input: Expression = StaticJavaParser.parseJmlExpression(
            "(\\forall int x; 0 <= x && x < n; x > 0)"
        )
        val parent = com.github.javaparser.ast.CompilationUnit()
        input.setParentNode(parent)
        val before = input.toString()
        val actual = Jml2JavaFacade.translate(input)
        Truth.assertThat(input.toString()).isEqualTo(before)
        Truth.assertThat(input.parentNode.orElse(null)).isSameInstanceAs(parent)
        Truth.assertThat(actual.a.parentNode.orElse(null)).isNull()
        Truth.assertThat(actual.b.parentNode.orElse(null)).isNull()
        val inputNodes = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<com.github.javaparser.ast.Node, Boolean>()
        )
        input.walk { inputNodes.add(it) }
        val outputNodes = mutableListOf<com.github.javaparser.ast.Node>()
        actual.a.walk { outputNodes.add(it) }
        actual.b.walk { outputNodes.add(it) }
        Truth.assertThat(outputNodes.filter { it in inputNodes }).isEmpty()
    }

    @Test
    fun classicQuantifiersEvaluateSemantically() {
        val forall = translateParsed("(\\forall int i; 0 <= i && i < n; a[i] > 0)")
        val forallSource = "public class Generated { public static boolean test(int n, int[] a) { " +
            "${statementsOf(forall.first)} return ${forall.second}; } }"
        val forallClass = compileAndLoad(forallSource, "Generated")
        val forallMethod = forallClass.getMethod(
            "test", Int::class.javaPrimitiveType, IntArray::class.java
        )
        Truth.assertThat(forallMethod.invoke(null, 2, intArrayOf(1, 2))).isEqualTo(true)
        Truth.assertThat(forallMethod.invoke(null, 2, intArrayOf(1, 0))).isEqualTo(false)

        val exists = translateParsed("(\\exists int i; 0 <= i && i < n; a[i] == -1)")
        val existsSource = "public class Generated { public static boolean test(int n, int[] a) { " +
            "${statementsOf(exists.first)} return ${exists.second}; } }"
        val existsClass = compileAndLoad(existsSource, "Generated")
        val existsMethod = existsClass.getMethod(
            "test", Int::class.javaPrimitiveType, IntArray::class.java
        )
        Truth.assertThat(existsMethod.invoke(null, 2, intArrayOf(1, -1))).isEqualTo(true)
        Truth.assertThat(existsMethod.invoke(null, 2, intArrayOf(1, 2))).isEqualTo(false)

        val sum = translateParsed("(\\sum int i; 0 <= i && i < n; i)")
        val sumSource = "public class Generated { public static int test(int n) { " +
            "${statementsOf(sum.first)} return ${sum.second}; } }"
        val sumClass = compileAndLoad(sumSource, "Generated")
        val sumMethod = sumClass.getMethod("test", Int::class.javaPrimitiveType)
        Truth.assertThat(sumMethod.invoke(null, 4)).isEqualTo(6)

        val count = translateParsed("(\\num_of int i; 0 <= i <= n; i % 2 == 0)")
        val countSource = "public class Generated { public static int test(int n) { " +
            "${statementsOf(count.first)} return ${count.second}; } }"
        val countClass = compileAndLoad(countSource, "Generated")
        val countMethod = countClass.getMethod("test", Int::class.javaPrimitiveType)
        Truth.assertThat(countMethod.invoke(null, 3)).isEqualTo(2)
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
        val result = actual.b
        val source = "class T { Object m() { ${statementsOf(actual.a)} return $result; } }"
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
        val source = "class T { Object m() { ${statementsOf(actual.a)} return ${actual.b}; } }"
        StaticJavaParser.parse(source)
        val dpp = DefaultPrettyPrinter()
        val sblock = dpp.print(actual.a)
        val sexpr = dpp.print(actual.b)
        return "$sblock $sexpr".replace("\\s+".toRegex(), " ").trim { it <= ' ' }
    }
}
