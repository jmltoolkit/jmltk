/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.stmt.SwitchEntry;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.resolution.declarations.ResolvedEnumConstantDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.symbolsolver.resolution.AbstractResolutionTest;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Symbol resolution of local enum declarations (<a href="https://github.com/javaparser/javaparser/issues/3990">#3990</a>).
 */
class Issue3990Test extends AbstractResolutionTest {

    private static final String CODE = "class X {\n"
            + "  void m() {\n"
            + "    enum E { A, B; int v(){ return 1; } }\n"
            + "    E e = E.A;\n"
            + "    int x = e.v();\n"
            + "    String s = E.A.name();\n"
            + "    switch (e) { case A: break; default: break; }\n"
            + "  }\n"
            + "}\n";

    private final CompilationUnit cu = parse();

    @Test
    void localEnumTypeResolvesToQualifiedName() {
        ClassOrInterfaceType type = cu.findFirst(
                        ClassOrInterfaceType.class, t -> t.getNameAsString().equals("E"))
                .get();

        assertEquals("X.E", type.resolve().asReferenceType().getQualifiedName());
    }

    @Test
    void localEnumConstantAccessResolvesToConstant() {
        FieldAccessExpr access = cu.findFirst(FieldAccessExpr.class).get();

        ResolvedValueDeclaration constant = access.resolve();

        assertEquals("A", constant.getName());
        assertEquals("X.E", constant.getType().describe());
    }

    @Test
    void methodDeclaredOnLocalEnumResolves() {
        MethodCallExpr call = cu.findFirst(
                        MethodCallExpr.class, c -> c.getNameAsString().equals("v"))
                .get();

        assertEquals("X.E.v()", call.resolve().getQualifiedSignature());
    }

    @Test
    void methodInheritedFromEnumResolvesOnLocalEnumConstant() {
        MethodCallExpr call = cu.findFirst(
                        MethodCallExpr.class, c -> c.getNameAsString().equals("name"))
                .get();

        assertEquals("java.lang.Enum.name()", call.resolve().getQualifiedSignature());
    }

    @Test
    void switchCaseLabelResolvesToLocalEnumConstant() {
        SwitchEntry entry = cu.findFirst(SwitchEntry.class).get();

        ResolvedEnumConstantDeclaration constant =
                entry.getLabels().get(0).asNameExpr().resolve().asEnumConstant();

        assertEquals("A", constant.getName());
        assertEquals("X.E", constant.getType().describe());
    }

    private CompilationUnit parse() {
        ParserConfiguration config = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_16)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        return new JavaParser(config).parse(CODE).getResult().get();
    }
}
