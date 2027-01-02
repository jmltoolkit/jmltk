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
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.model.typesystem.ReferenceTypeImpl;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * An ancestor that cannot be resolved only hides its own members: the rest of the hierarchy stays usable, however
 * deep the unresolvable ancestor lies. Here {@code Millisecond extends RegularTimePeriod}, which implements an
 * interface that the type solver cannot find.
 */
public class Issue4985Test extends AbstractSymbolResolutionTest {

    private Path issueResourcesPath;
    private CombinedTypeSolver typeSolver;
    private JavaParser parser;

    @BeforeEach
    void setUp() {
        issueResourcesPath = adaptPath("src/test/resources/issue4985");
        typeSolver = new CombinedTypeSolver();
        typeSolver.add(new ReflectionTypeSolver());
        typeSolver.add(new JavaParserTypeSolver(issueResourcesPath));
        parser = new JavaParser(new ParserConfiguration().setSymbolResolver(new JavaSymbolSolver(typeSolver)));
    }

    @Test
    void aMethodDeclaredInTheSubclassIsSolved() throws IOException {
        assertEquals("org.jfree.data.time.Millisecond.getMillisecond()", solveCall("getMillisecond"));
    }

    @Test
    void aMethodInheritedFromTheClassWithTheUnresolvableAncestorIsSolved() throws IOException {
        assertEquals("org.jfree.data.time.RegularTimePeriod.getEnd()", solveCall("getEnd"));
    }

    @Test
    void aMethodInheritedFromObjectIsSolved() throws IOException {
        assertEquals("java.lang.Object.hashCode()", solveCall("hashCode"));
    }

    @Test
    void theSubclassIsAssignableToTheClassWithTheUnresolvableAncestor() throws IOException {
        assertEquals(
                "org.jfree.data.time.MillisecondUser.acceptPeriod(org.jfree.data.time.RegularTimePeriod)",
                solveCall("acceptPeriod"));
    }

    @Test
    void anAssignabilityThatTheResolvableAncestorsCannotProveStillReportsTheUnresolvableAncestor() throws IOException {
        MethodCallExpr call = findCall("acceptString");

        UnsolvedSymbolException e = assertThrows(UnsolvedSymbolException.class, call::resolve);
        assertEquals("MonthConstants", e.getName());
    }

    @Test
    void theFieldsOfTheClassWithTheUnresolvableAncestorAreVisibleToInheritors() {
        ResolvedReferenceTypeDeclaration regularTimePeriod =
                typeSolver.solveType("org.jfree.data.time.RegularTimePeriod");

        List<String> fieldNames = new ReferenceTypeImpl(regularTimePeriod)
                .getAllFieldsVisibleToInheritors().stream()
                        .map(ResolvedFieldDeclaration::getName)
                        .collect(Collectors.toList());

        assertEquals(Collections.singletonList("pegged"), fieldNames);
    }

    @Test
    void aMemberOfTheUnresolvableAncestorStaysUnsolved() throws IOException {
        FieldAccessExpr january =
                parse("MillisecondUser").findFirst(FieldAccessExpr.class).get();

        assertThrows(UnsolvedSymbolException.class, january::resolve);
    }

    private String solveCall(String methodName) throws IOException {
        return findCall(methodName).resolve().getQualifiedSignature();
    }

    private MethodCallExpr findCall(String methodName) throws IOException {
        return parse("MillisecondUser")
                .findFirst(MethodCallExpr.class, call -> call.getNameAsString().equals(methodName))
                .get();
    }

    private CompilationUnit parse(String className) throws IOException {
        return parser.parse(issueResourcesPath.resolve("org/jfree/data/time/" + className + ".java"))
                .getResult()
                .get();
    }
}
