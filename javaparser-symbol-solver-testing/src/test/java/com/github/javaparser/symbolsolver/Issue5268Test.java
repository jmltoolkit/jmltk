/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.JRE;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Issue #5268: a comment inside the qualified name of a supertype is not part of the name, since comments are
 * discarded before the tokens are given to the syntactic grammar (JLS 3.2, JLS 3.5). The expected types are the ones
 * reported by javac 17 for the same sources.
 */
class Issue5268Test {

    private JavaParser javaParser;

    @BeforeEach
    void setup() {
        JavaParserFacade.clearInstances();
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        javaParser = new JavaParser(configuration);
    }

    private List<String> ancestors(String code) {
        return javaParser
                .parse(code)
                .getResult()
                .get()
                .findFirst(TypeDeclaration.class)
                .get()
                .resolve()
                .getAncestors()
                .stream()
                .map(ResolvedReferenceType::describe)
                .collect(Collectors.toList());
    }

    @Test
    void commentInTheQualifiedNameOfAnImplementedInterfaceOfAClass() {
        assertEquals(
                Arrays.asList("java.lang.Object", "java.util.RandomAccess"),
                ancestors("class C implements java /* c */ .util.RandomAccess {}"));
    }

    @Test
    void endOfLineCommentInTheQualifiedNameOfAnImplementedInterfaceOfAClass() {
        assertEquals(
                Arrays.asList("java.lang.Object", "java.util.RandomAccess"),
                ancestors("class C implements java.util // c\n .RandomAccess {}"));
    }

    @Test
    void commentInTheQualifiedNameOfTheSuperclass() {
        assertEquals(
                Arrays.asList("java.util.ArrayList<java.lang.String>"),
                ancestors("class C extends java /* c */ .util.ArrayList<String> {}"));
    }

    @Test
    void commentInTheQualifiedNameOfAnImplementedInterfaceOfAnEnum() {
        assertEquals(
                Arrays.asList("java.lang.Enum<C>", "java.util.RandomAccess"),
                ancestors("enum C implements java /* c */ .util.RandomAccess {}"));
    }

    /** The ancestors of a record include java.lang.Record, which the reflection type solver finds from Java 14. */
    @Test
    @EnabledForJreRange(min = JRE.JAVA_14)
    void commentInTheQualifiedNameOfAnImplementedInterfaceOfARecord() {
        assertEquals(
                Arrays.asList("java.lang.Record", "java.util.RandomAccess"),
                ancestors("record C() implements java /* c */ .util.RandomAccess {}"));
    }

    @Test
    void commentInTheQualifiedNameOfAnExtendedInterfaceOfAnInterface() {
        assertEquals(
                Arrays.asList("java.util.RandomAccess"),
                ancestors("interface C extends java /* c */ .util.RandomAccess {}"));
    }
}
