/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.observer.AstObserver;
import com.github.javaparser.printer.ConcreteSyntaxModel;
import com.github.javaparser.utils.LineSeparator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class NameTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void outerNameExprIsTheRightMostIdentifier() {
        Name name = parser.parseName("a.b.c");
        assertEquals("c", name.getIdentifier());
    }

    @Test
    void parsingAndUnparsingWorks() {
        Name name = parser.parseName("a.b.c");
        assertEquals("a.b.c", name.asString());
    }

    @Test
    void asStringReflectsQualifierAndIdentifierChanges() {
        Name name = new Name(new Name("a"), "b");
        assertEquals("a.b", name.asString());

        name.setIdentifier("c");
        assertEquals("a.c", name.asString());

        name.getQualifier().orElseThrow().setIdentifier("x");
        assertEquals("x.c", name.asString());
    }

    @Test
    void asStringHandlesDeeplyQualifiedNames() {
        StringBuilder expected = new StringBuilder("n0");
        Name name = new Name("n0");
        for (int i = 1; i < 200; i++) {
            name = new Name(name, "n" + i);
            expected.append(".n").append(i);
        }
        assertEquals(expected.toString(), name.asString());
    }

    @Test
    void parsingEmptyNameThrowsException() {
        assertThrows(ParseProblemException.class, () -> parser.parseName(""));
    }

    @Test
    void importName() {
        ImportDeclaration importDeclaration = parser.parseImport("import java.util.List;");

        assertEquals("import java.util.List;" + LineSeparator.SYSTEM, importDeclaration.toString());
        assertEquals("import java.util.List;", ConcreteSyntaxModel.genericPrettyPrint(importDeclaration));
    }

    @Test
    void packageName() {
        CompilationUnit cu = parser.parse("package p1.p2;");

        assertEquals("package p1.p2;" + LineSeparator.SYSTEM + LineSeparator.SYSTEM, cu.toString());
        assertEquals(
                "package p1.p2;" + LineSeparator.SYSTEM + LineSeparator.SYSTEM,
                ConcreteSyntaxModel.genericPrettyPrint(cu));
    }

    @Test
    void isInternalNegative() {
        Name name = parser.parseName("a.b.c");
        assertFalse(name.isInternal());
    }

    @Test
    void isInternalPositive() {
        Name name = parser.parseName("a.b.c");
        assertTrue(name.getQualifier().get().isInternal());
        assertTrue(name.getQualifier().get().getQualifier().get().isInternal());
    }

    @Test
    void isTopLevelNegative() {
        Name name = parser.parseName("a.b.c");
        assertFalse(name.getQualifier().get().isTopLevel());
        assertFalse(name.getQualifier().get().getQualifier().get().isTopLevel());
    }

    @Test
    void isTopLevelPositive() {
        Name name = parser.parseName("a.b.c");
        assertTrue(name.isTopLevel());
    }

    @Test
    void issue4791Test() {
        String a = new String("c");
        String b = new String("c");
        Name expression = new Name(a);

        AstObserver observer = mock(AstObserver.class);
        expression.register(observer);

        expression.setIdentifier(b);

        verifyNoInteractions(observer);
    }
}
