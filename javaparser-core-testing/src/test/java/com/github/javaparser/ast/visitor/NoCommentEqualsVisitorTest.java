/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.visitor;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoCommentEqualsVisitorTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    private final JavaParserAdapter java16Parser = StaticJavaParser.newParserAdapter(
            new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_16));

    @Test
    void testEquals() {
        CompilationUnit p1 = parser.parse("class X { }");
        CompilationUnit p2 = parser.parse("class X { }");
        assertTrue(NoCommentEqualsVisitor.equals(p1, p2));
    }

    @Test
    void testEqualsWithDifferentComments() {
        CompilationUnit p1 = parser.parse("/* a */ class X { /** b */} //c");
        CompilationUnit p2 = parser.parse("/* b */ class X { }  //c");
        assertTrue(NoCommentEqualsVisitor.equals(p1, p2));
    }

    @Test
    void testNotEquals() {
        CompilationUnit p1 = parser.parse("class X { }");
        CompilationUnit p2 = parser.parse("class Y { }");
        assertFalse(NoCommentEqualsVisitor.equals(p1, p2));
    }

    @Test
    void testEqualsWithLocalEnumDeclarationIgnoringComments() {
        CompilationUnit p1 = java16Parser.parse("class X { void m() { /* a */ enum E { A, B } } }");
        CompilationUnit p2 = java16Parser.parse("class X { void m() { /* b */ enum E { A, B } } }");
        assertTrue(NoCommentEqualsVisitor.equals(p1, p2));
    }

    @Test
    void testNotEqualsWithDifferentLocalEnumDeclaration() {
        CompilationUnit p1 = java16Parser.parse("class X { void m() { enum E { A } } }");
        CompilationUnit p2 = java16Parser.parse("class X { void m() { enum E { B } } }");
        assertFalse(NoCommentEqualsVisitor.equals(p1, p2));
    }
}
