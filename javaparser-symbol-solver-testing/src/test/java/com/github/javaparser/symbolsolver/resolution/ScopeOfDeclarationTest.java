/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that a simple name denotes a declaration only in the scope of this declaration (JLS 6.3). Every test solves the
 * names {@code x} of a method body. The enclosing class declares a field {@code x} of type {@code int[]}, and every
 * other declaration of {@code x} in a test has another type. The type of a name therefore identifies its declaration.
 */
class ScopeOfDeclarationTest {

    /** A loop with a break does not introduce a pattern variable, even if a finally clause keeps the break from exiting. */
    @Test
    void patternVariableOfLoopWithBreak() {
        assertTypes("while (!(o instanceof Integer x)) { break; } use(x);", "int[]");
        assertTypes("while (!(o instanceof Integer x)) { try { break; } finally { return; } } use(x);", "int[]");
        assertTypes("while (!(o instanceof Integer x)) { while (true) { break; } break; } use(x);", "int[]");
        assertTypes("while (!(o instanceof Integer x)) { while (b) { break; } } use(x);", "java.lang.Integer");
    }

    /** An if statement introduces a pattern variable if its statement cannot complete normally (6.3.2.2, 14.22). */
    @Test
    void patternVariableAndNormalCompletion() {
        for (String statement : new String[] {
            "while (true) { }",
            "while ((true)) { }",
            "for (;;) { }",
            "for (; true; ) { }",
            "do { } while (true);",
            "do { return; } while (b);",
            "while (true) { Runnable r = () -> { while (b) { break; } }; }",
            "switch (c) { case E e -> { return; } }",
            "while (true) { try { break; } finally { return; } }",
            "while (true) { try { use(o); } catch (RuntimeException e) { break; } finally { return; } }",
            "l: { try { try { break l; } finally { use(o); } } finally { return; } }",
            "do { try { continue; } finally { return; } } while (b);"
        }) {
            assertTypes("if (!(o instanceof Integer x)) { " + statement + " } use(x);", "java.lang.Integer");
        }
        assertTypes(
                "if (!(o instanceof Integer x)) { switch (c) { case null -> { return; } case x -> { return; } } } use(x);",
                "Test.E",
                "java.lang.Integer");
        for (String statement : new String[] {
            "while (true) { if (b) { break; } }",
            "l: while (true) { while (true) { break l; } }",
            "do { continue; } while (b);",
            "do { if (b) { continue; } return; } while (b);",
            "switch (k) { case 0 -> { return; } }",
            "while (true) { try { break; } finally { use(o); } }",
            "while (true) { try { use(o); } finally { break; } }",
            "try { while (true) { break; } } finally { use(o); }"
        }) {
            assertTypes("if (!(o instanceof Integer x)) { " + statement + " } use(x);", "int[]");
        }
    }

    /** A JML annotation behind a statement does not change the names of the Java program. */
    @Test
    void annotationBehindReturn() {
        assertTypes("if (!(o instanceof Integer x)) { return;\n//@ unreachable;\n } use(x);", "java.lang.Integer");
    }

    /**
     * Solves the names {@code x} of a method body and compares the types of their declarations.
     *
     * @param body the statements of the method
     * @param expected the types of the declarations in the order of the names in the source
     */
    private static void assertTypes(String body, String... expected) {
        List<NameExpr> names = names(body);
        assertEquals(
                Arrays.asList(expected),
                names.stream().map(name -> name.resolve().getType().describe()).collect(Collectors.toList()),
                body);
        assertEquals(
                Arrays.asList(expected),
                names.stream()
                        .map(name -> name.calculateResolvedType().describe())
                        .collect(Collectors.toList()),
                body);
    }

    /** Returns the names {@code x} of a method body in the order of the source. */
    private static List<NameExpr> names(String body) {
        return parse(body).findAll(NameExpr.class).stream()
                .filter(name -> name.getNameAsString().equals("x"))
                .sorted(Comparator.comparing(name -> name.getBegin().get()))
                .collect(Collectors.toList());
    }

    private static CompilationUnit parse(String body) {
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        configuration.setProcessJml(true);
        ParseResult<CompilationUnit> result = new JavaParser(configuration)
                .parse("import java.io.*;\n"
                        + "class Test {\n"
                        + "  enum E { x }\n"
                        + "  @java.lang.annotation.Target({java.lang.annotation.ElementType.TYPE_USE}) @interface A { String value(); }\n"
                        + "  class Inner { Inner(Object o) { } }\n"
                        + "  int[] x;\n"
                        + "  void use(Object o) { }\n"
                        + "  Test self(Object o) { return this; }\n"
                        + "  Reader open(Object o) { return null; }\n"
                        + "  void method(Object o, E c, int k, boolean b) {\n" + body + "\n}\n"
                        + "}");
        assertTrue(result.isSuccessful(), () -> result.getProblems().toString());
        return result.getResult().get();
    }
}
