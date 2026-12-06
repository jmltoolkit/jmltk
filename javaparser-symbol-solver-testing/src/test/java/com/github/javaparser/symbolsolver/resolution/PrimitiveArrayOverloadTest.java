/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Overload resolution for arguments of primitive array type. An array of primitive type is
 * assignable only to an array of the same primitive type (JLS 5.2). The overloads of
 * {@code java.util.Arrays.copyOf} are such a case.
 */
class PrimitiveArrayOverloadTest {

    private static MethodCallExpr call(String source, String callee) {
        ParserConfiguration config =
                new ParserConfiguration().setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        CompilationUnit cu = new JavaParser(config).parse(source).getResult().orElseThrow();
        return cu.findFirst(MethodCallExpr.class, c -> c.getNameAsString().equals(callee))
                .orElseThrow();
    }

    @Test
    void overloadWithSameElementTypeIsChosen() {
        String source = "class A {\n"
                + "    static int[] copy(int[] a) { return a; }\n"
                + "    static long[] copy(long[] a) { return a; }\n"
                + "    static float[] copy(float[] a) { return a; }\n"
                + "    static double[] copy(double[] a) { return a; }\n"
                + "    void m(int[] i, long[] l) { copy(i); use(copy(l)); }\n"
                + "    void use(long[] a) { }\n"
                + "}";
        assertEquals("copy(int[])", call(source, "copy").resolve().getSignature());
        assertEquals(
                "copy(long[])",
                call(source, "use").getArgument(0).asMethodCallExpr().resolve().getSignature());
    }

    @Test
    void elementTypeIsNotWidened() {
        String source =
                "class A {\n" + "    static void take(long[] a) { }\n" + "    void m(int[] i) { take(i); }\n" + "}";
        assertThrows(UnsolvedSymbolException.class, () -> call(source, "take").resolve());
    }

    @Test
    void variadicElementsAreWidened() {
        String one =
                "class A {\n" + "    static void take(double... a) { }\n" + "    void m(int i) { take(i); }\n" + "}";
        String two = "class A {\n"
                + "    static void take(double... a) { }\n"
                + "    void m(int i) { take(i, 2L); }\n"
                + "}";
        assertEquals("take(double...)", call(one, "take").resolve().getSignature());
        assertEquals("take(double...)", call(two, "take").resolve().getSignature());
    }

    @Test
    void variadicArrayArgumentIsPassedAsArray() {
        String source =
                "class A {\n" + "    static void take(int... a) { }\n" + "    void m(int[] i) { take(i); }\n" + "}";
        assertEquals("take(int...)", call(source, "take").resolve().getSignature());
    }

    @Test
    void variadicArrayArgumentIsNotWidened() {
        String source =
                "class A {\n" + "    static void take(double... a) { }\n" + "    void m(int[] i) { take(i); }\n" + "}";
        assertThrows(UnsolvedSymbolException.class, () -> call(source, "take").resolve());
    }

    @Test
    void copyOfOverloadsForPrimitiveArrays() {
        // KeY issue 4070: Arrays.copyOf(int[], int) must not be confused with the
        // copyOf overloads for wide primitive arrays.
        String source = "import java.util.Arrays;\n"
                + "class A {\n"
                + "    void m(int[] ints, double[] doubles, int n) {\n"
                + "        int[] a = Arrays.copyOf(ints, n);\n"
                + "        double[] b = Arrays.copyOf(doubles, n);\n"
                + "    }\n"
                + "}";
        ParserConfiguration config =
                new ParserConfiguration().setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        CompilationUnit cu = new JavaParser(config).parse(source).getResult().orElseThrow();
        List<MethodCallExpr> calls =
                cu.findAll(MethodCallExpr.class, c -> c.getNameAsString().equals("copyOf"));
        assertEquals(2, calls.size());
        assertEquals("copyOf(int[], int)", calls.get(0).resolve().getSignature());
        assertEquals("copyOf(double[], int)", calls.get(1).resolve().getSignature());
    }

    @Test
    void everyVariadicElementIsChecked() {
        String source = "class A {\n"
                + "    static void take(double... a) { }\n"
                + "    void m(String s) { take(s, 2); }\n"
                + "}";
        assertThrows(UnsolvedSymbolException.class, () -> call(source, "take").resolve());
    }
}
