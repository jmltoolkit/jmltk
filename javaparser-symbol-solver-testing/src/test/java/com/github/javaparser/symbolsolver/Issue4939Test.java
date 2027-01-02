/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JarTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The declarations of a record must be resolved with the type solver of the record, not with the symbol resolver
 * of its compilation unit, which may be missing.
 */
class Issue4939Test extends AbstractSymbolResolutionTest {

    /** Parses without any symbol resolver, as a facade user or a type solver does. */
    private static CompilationUnit parseWithoutSymbolResolver(String code) {
        return new JavaParser(new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17))
                .parse(code)
                .getResult()
                .get();
    }

    private static MethodCallExpr firstCall(CompilationUnit cu) {
        return cu.findFirst(MethodCallExpr.class).get();
    }

    private static JavaParserFacade facade() {
        return JavaParserFacade.get(new ReflectionTypeSolver());
    }

    @Test
    void recordAccessor() {
        CompilationUnit cu = parseWithoutSymbolResolver(
                "record Point(int x, int y) {}\n class Main { int m(Point p) { return p.x(); } }");

        assertEquals(
                "Point.x()",
                facade().solve(firstCall(cu)).getCorrespondingDeclaration().getQualifiedSignature());
    }

    @Test
    void recordAccessorWithOverload() {
        CompilationUnit cu = parseWithoutSymbolResolver(
                "record Point(int x, int y) { public int x(int scale) { return x * scale; } }\n"
                        + " class Main { int m(Point p) { return p.x(); } }");

        assertEquals(
                "Point.x()",
                facade().solve(firstCall(cu)).getCorrespondingDeclaration().getQualifiedSignature());
    }

    @Test
    void recordAccessorWithLibraryComponentType() {
        CompilationUnit cu = parseWithoutSymbolResolver("import java.util.List;\n"
                + "record Box(List<String> items) {}\n"
                + " class Main { void m(Box b) { b.items(); } }");

        assertEquals(
                "java.util.List<java.lang.String>",
                facade().getType(firstCall(cu)).describe());
    }

    @Test
    void varargsRecordComponentAccessorReturnsAnArray() {
        CompilationUnit cu =
                parseWithoutSymbolResolver("record R(int... xs) {}\n class Main { void m(R r) { r.xs(); } }");

        assertEquals("int[]", facade().getType(firstCall(cu)).describe());
    }

    @Test
    void explicitVarargsCanonicalConstructorIsNotDuplicated() {
        CompilationUnit cu = parseWithoutSymbolResolver("record R(int... xs) { R(int... xs) { this.xs = xs; } }");

        assertEquals(
                1,
                facade().getTypeDeclaration(
                                cu.findFirst(RecordDeclaration.class).get())
                        .getConstructors()
                        .size());
    }

    /** A record declared in a library is not a JavaParserRecordDeclaration and keeps working. */
    @Test
    void recordAccessorDeclaredInLibrary() throws IOException {
        TypeSolver typeSolver = new CombinedTypeSolver(
                new ReflectionTypeSolver(),
                new JarTypeSolver(adaptPath("src/test/resources/record_declarations/Box.jar")));
        CompilationUnit cu = new JavaParser(new ParserConfiguration()
                        .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
                        .setSymbolResolver(new JavaSymbolSolver(typeSolver)))
                .parse("class Main { Object m(box.Box<String> b) { return b.value(); } }")
                .getResult()
                .get();

        assertEquals("box.Box.value()", firstCall(cu).resolve().getQualifiedSignature());
    }
}
