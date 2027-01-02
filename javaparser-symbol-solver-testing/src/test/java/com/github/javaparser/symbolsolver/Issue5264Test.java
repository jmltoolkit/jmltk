/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Issue #5264: in the extends clause of an interface (JLS 9.1.3), a qualified type name whose first identifier names
 * a type in scope denotes a member of that type, since a type is chosen in preference to a package of the same name
 * (JLS 6.4.2). The expected types are the ones reported by javac 17 for the same sources.
 */
class Issue5264Test {

    private static final String TYPE_NAMED_LIKE_A_PACKAGE = "class java { interface util { interface List {} } }\n"
            + "interface I extends java.util.List {}\n"
            + "class C implements java.util.List {}";

    private JavaParser javaParser;

    @BeforeEach
    void setup() {
        JavaParserFacade.clearInstances();
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        javaParser = new JavaParser(configuration);
    }

    private CompilationUnit parse(String code) {
        return javaParser.parse(code).getResult().get();
    }

    private static ClassOrInterfaceDeclaration declaration(CompilationUnit cu, String simpleName) {
        return cu.findFirst(
                        ClassOrInterfaceDeclaration.class,
                        c -> c.getNameAsString().equals(simpleName))
                .get();
    }

    /** The nodes declaring the ancestors, empty for the types that are not declared in the source. */
    private static List<Optional<Node>> ancestorNodes(CompilationUnit cu, String simpleName) {
        return declaration(cu, simpleName).resolve().getAncestors().stream()
                .map(ancestor -> ancestor.getTypeDeclaration().get().toAst())
                .collect(Collectors.toList());
    }

    @Test
    void qualifiedNameInTheExtendsClauseOfAnInterfaceDenotesTheTypeInScope() {
        CompilationUnit cu = parse(TYPE_NAMED_LIKE_A_PACKAGE);

        assertEquals(Arrays.asList(Optional.of(declaration(cu, "List"))), ancestorNodes(cu, "I"));
    }

    @Test
    void qualifiedNameInTheImplementsClauseOfAClassStillDenotesTheTypeInScope() {
        CompilationUnit cu = parse(TYPE_NAMED_LIKE_A_PACKAGE);

        assertEquals(Arrays.asList(Optional.empty(), Optional.of(declaration(cu, "List"))), ancestorNodes(cu, "C"));
    }

    @Test
    void fullyQualifiedNameOfALibraryTypeIsStillResolved() {
        CompilationUnit cu = parse("interface I extends java.io.Serializable, java.util.Comparator<String> {}");

        assertEquals(
                Arrays.asList("java.io.Serializable", "java.util.Comparator<java.lang.String>"),
                declaration(cu, "I").resolve().getAncestors().stream()
                        .map(ResolvedReferenceType::describe)
                        .collect(Collectors.toList()));
    }

    @Test
    void qualifiedNameOfAMemberTypeIsStillResolved() {
        CompilationUnit cu = parse("class Outer { interface J {} }\ninterface I extends Outer.J {}");

        assertEquals(Arrays.asList(Optional.of(declaration(cu, "J"))), ancestorNodes(cu, "I"));
    }
}
