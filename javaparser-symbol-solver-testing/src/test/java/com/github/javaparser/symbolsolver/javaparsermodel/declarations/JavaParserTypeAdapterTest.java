/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.declarations;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedAnnotationDeclaration;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A type declaration is resolved with its own type solver, even when its compilation unit has no symbol resolver.
 */
class JavaParserTypeAdapterTest {

    private static CompilationUnit parseWithoutSymbolResolver(String code) {
        return new JavaParser(new ParserConfiguration()).parse(code).getResult().get();
    }

    private static JavaParserClassDeclaration declaration(ClassOrInterfaceDeclaration node) {
        return new JavaParserClassDeclaration(node, new ReflectionTypeSolver());
    }

    @Test
    void containerTypeOfNestedClass() {
        CompilationUnit cu = parseWithoutSymbolResolver("class Outer { class Inner {} }");

        assertEquals(
                "Outer",
                declaration(cu.findAll(ClassOrInterfaceDeclaration.class).get(1))
                        .containerType()
                        .get()
                        .getQualifiedName());
    }

    @Test
    void declaredAnnotations() {
        CompilationUnit cu = parseWithoutSymbolResolver("@Deprecated class A {}");

        assertEquals(
                "java.lang.Deprecated",
                declaration(cu.findFirst(ClassOrInterfaceDeclaration.class).get()).getDeclaredAnnotations().stream()
                        .map(ResolvedAnnotationDeclaration::getQualifiedName)
                        .collect(Collectors.joining()));
    }
}
