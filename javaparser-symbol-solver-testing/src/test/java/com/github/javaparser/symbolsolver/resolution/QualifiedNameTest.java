/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.resolution.Resolvable;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.MemoryTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests which declaration a qualified name denotes (JLS 6.5.2, 6.5.6.2). The declaration that an expression denotes has
 * type {@code long}, and every other declaration with the same name has another type.
 */
class QualifiedNameTest {
    /** The class name in front of this denotes the enclosing class, not an anonymous subclass of this class (15.8.4). */
    @Test
    void fieldOfEnclosingClass() {
        assertDenotesLong(
                "A.this.f",
                "class A { private long f; A m() { return new A() { public int f; void n() { use(%s); } }; } void use(Object o) { } }");
    }

    /**
     * Compares the type of the declaration that an expression denotes, and the type of the expression.
     *
     * @param expression a name, a field access or a method call
     * @param program the compilation unit with a call of the method use for the expression
     * @param library further compilation units
     */
    private static void assertDenotesLong(String expression, String program, String... library) {
        Expression argument = parse(program.formatted(expression), library)
                .findFirst(MethodCallExpr.class, call -> call.getNameAsString().equals("use"))
                .get()
                .getArgument(0);
        Resolvable<?> name = (Resolvable<?>) argument;
        assertEquals(
                "long",
                (argument.isMethodCallExpr()
                                ? ((ResolvedMethodDeclaration) name.resolve()).getReturnType()
                                : ((ResolvedValueDeclaration) name.resolve()).getType())
                        .describe(),
                expression);
        assertEquals("long", argument.calculateResolvedType().describe(), expression);
    }

    private static CompilationUnit parse(String program, String... library) {
        MemoryTypeSolver types = new MemoryTypeSolver();
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                        new JavaSymbolSolver(new CombinedTypeSolver(new ReflectionTypeSolver(false), types)));
        configuration.setProcessJml(true);
        for (String unit : library) {
            parse(unit, configuration, types);
        }
        return parse(program, configuration, types);
    }

    private static CompilationUnit parse(String program, ParserConfiguration configuration, MemoryTypeSolver types) {
        ParseResult<CompilationUnit> result = new JavaParser(configuration).parse(program);
        assertTrue(result.isSuccessful(), () -> result.getProblems().toString());
        CompilationUnit unit = result.getResult().get();
        for (TypeDeclaration<?> type : unit.findAll(TypeDeclaration.class)) {
            type.getFullyQualifiedName().ifPresent(name -> types.addDeclaration(name, type.resolve()));
        }
        return unit;
    }
}
