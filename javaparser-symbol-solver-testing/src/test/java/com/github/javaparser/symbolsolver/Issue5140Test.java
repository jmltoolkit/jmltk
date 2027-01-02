/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A type name qualified by another type resolves against the member types of that type. Imports are
 * not transitive -- neither the static ones (JLS 7.5.3, 7.5.4) nor the ordinary ones (JLS 7.5.1,
 * 7.5.2) -- so the ones written in the file that declares the receiver type do not add member types
 * to it: {@code Mid.Nested} is a compile error when {@code Mid.java} merely imports {@code Nested}
 * from elsewhere.
 */
public class Issue5140Test extends AbstractSymbolResolutionTest {

    private CompilationUnit cu;

    @BeforeEach
    void parseOuter() throws IOException {
        Path issueResourcesPath = adaptPath("src/test/resources/issue5140");
        CombinedTypeSolver typeSolver = new CombinedTypeSolver();
        typeSolver.add(new ReflectionTypeSolver());
        typeSolver.add(new JavaParserTypeSolver(issueResourcesPath));
        cu = new JavaParser(new ParserConfiguration().setSymbolResolver(new JavaSymbolSolver(typeSolver)))
                .parse(issueResourcesPath.resolve("qq/Outer.java"))
                .getResult()
                .get();
    }

    @Test
    void aNestedTypeIsNotReachedThroughThatFilesStaticImports() {
        ClassOrInterfaceType type = typeIn("viaObjectCreation");

        assertThrows(UnsolvedSymbolException.class, type::resolve);
    }

    @Test
    void aTypeUseIsNotReachedThroughThatFilesStaticImports() {
        ClassOrInterfaceType type = typeIn("viaTypeUse");

        assertThrows(UnsolvedSymbolException.class, type::resolve);
    }

    @Test
    void aNestedTypeIsNotReachedThroughThatFilesOrdinaryImports() {
        ClassOrInterfaceType type = typeIn("viaOrdinaryImport");

        assertThrows(UnsolvedSymbolException.class, type::resolve);
    }

    @Test
    void aNestedTypeOfTheTypeItselfStillResolves() {
        ClassOrInterfaceType type = typeIn("nestedTypeOfTheTypeItself");

        assertEquals("qq.Sink.Nested", type.resolve().describe());
    }

    @Test
    void aNestedTypeInheritedFromAnAncestorStillResolves() {
        // What the member lookup must keep doing, and the reason the resolution went through the
        // context in the first place.
        ClassOrInterfaceType type = typeIn("nestedTypeInheritedFromAnAncestor");

        assertEquals("qq.Base.Inherited", type.resolve().describe());
    }

    private ClassOrInterfaceType typeIn(String methodName) {
        MethodDeclaration method = cu.findAll(MethodDeclaration.class).stream()
                .filter(it -> it.getNameAsString().equals(methodName))
                .findFirst()
                .get();
        return method.findAll(ObjectCreationExpr.class).stream()
                .map(ObjectCreationExpr::getType)
                .findFirst()
                .orElseGet(() -> method.findAll(ClassOrInterfaceType.class).stream()
                        .filter(it -> it.getScope().isPresent())
                        .findFirst()
                        .get());
    }
}
