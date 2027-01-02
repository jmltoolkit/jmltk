/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A type argument S matched against a formal {@code ? extends B} means S <: B, so the type variables of B must be
 * inferred from S, e.g. {@code T = String} for a {@code Supplier<Mono<String>>} passed to
 * {@code Supplier<? extends Mono<? extends T>>}.
 */
class Issue4831Test extends AbstractSymbolResolutionTest {

    private static final String MONO = "import java.util.function.*;\n"
            + "class Example {\n"
            + "    static abstract class Mono<T> {\n"
            + "        static <T> Mono<T> defer(Supplier<? extends Mono<? extends T>> supplier) { return null; }\n"
            + "        static <T> Mono<T> just(T value) { return null; }\n"
            + "        void consume(Consumer<? super T> consumer) {}\n"
            + "    }\n";

    private static final String MAPS = "import java.util.*;\n"
            + "class Example {\n"
            + "    static class Sub<X> extends HashMap<String, X> {}\n"
            + "    static class Swap<A, B> extends HashMap<B, A> {}\n"
            + "    static <K, V> V valueOfAny(List<? extends Map<K, V>> maps) { return null; }\n"
            + "    static <K, V> V value(Map<K, V> map) { return null; }\n";

    private static MethodCallExpr call(String code, String name) {
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_8)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        CompilationUnit cu =
                new JavaParser(configuration).parse(code).getResult().get();
        return cu.findFirst(MethodCallExpr.class, call -> call.getNameAsString().equals(name))
                .get();
    }

    @Test
    void lambdaChainedOnACallInferredFromALambda() {
        MethodCallExpr length = call(
                MONO + "    void test() {\n"
                        + "        Mono.defer(() -> (Mono<String>) null).consume(s -> s.length());\n"
                        + "    }\n"
                        + "}",
                "length");

        assertEquals("int", length.calculateResolvedType().describe());
        assertEquals("java.lang.String.length()", length.resolve().getQualifiedSignature());
    }

    @Test
    void typeInferredFromABlockLambda() {
        MethodCallExpr defer = call(
                MONO + "    void test() {\n"
                        + "        Mono.defer(() -> { return Mono.just(\"a\"); }).consume(s -> s.length());\n"
                        + "    }\n"
                        + "}",
                "defer");

        assertEquals(
                "Example.Mono<java.lang.String>", defer.calculateResolvedType().describe());
    }

    @Test
    void typeInferredFromASupplierVariable() {
        MethodCallExpr defer = call(
                MONO + "    void test(Supplier<Mono<String>> supplier) {\n"
                        + "        Mono.defer(supplier);\n"
                        + "    }\n"
                        + "}",
                "defer");

        assertEquals(
                "Example.Mono<java.lang.String>", defer.calculateResolvedType().describe());
    }

    @Test
    void arrayTypeInferredFromALambda() {
        MethodCallExpr defer = call(
                MONO + "    void test() {\n" + "        Mono.defer(() -> (Mono<String[]>) null);\n" + "    }\n" + "}",
                "defer");

        assertEquals(
                "Example.Mono<java.lang.String[]>",
                defer.calculateResolvedType().describe());
    }

    @Test
    void typeInferredFromASubtypeWithFewerTypeParameters() {
        MethodCallExpr value = call(
                MAPS + "    void test(List<Sub<Integer>> maps) { Example.valueOfAny(maps); }\n" + "}", "valueOfAny");

        assertEquals("java.lang.Integer", value.calculateResolvedType().describe());
    }

    @Test
    void typeInferredFromASubtypeWithReorderedTypeParameters() {
        MethodCallExpr value = call(
                MAPS + "    void test(List<Swap<Integer, String>> maps) { Example.valueOfAny(maps); }\n" + "}",
                "valueOfAny");

        assertEquals("java.lang.Integer", value.calculateResolvedType().describe());
    }

    @Test
    void invariantTypeInferredFromASubtypeWithFewerTypeParameters() {
        // type arguments used to be matched by position, which overflowed Sub<X>'s single type argument
        MethodCallExpr value = call(MAPS + "    void test(Sub<Integer> map) { Example.value(map); }\n" + "}", "value");

        assertEquals("java.lang.Integer", value.calculateResolvedType().describe());
    }
}
