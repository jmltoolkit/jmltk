/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.stmt.Statement;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests related to https://github.com/javaparser/javaparser/issues/2482.
 */
public class Issue2482Test {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    public void commentBeforeLambda() {
        LambdaExpr le = parser.parseExpression(
                "// a comment before parent" + System.lineSeparator() + "()->{return 1;}");

        assertTrue(le.getComment().isPresent());
        assertTrue(le.getOrphanComments().isEmpty());
        assertEquals(0, le.getAllContainedComments().size());
    }

    @Test
    public void commentBeforeBlock() {
        Statement st = parser.parseBlock(
                "// a comment before parent" + System.lineSeparator() + "{ if (file != null) {} }");
        assertTrue(st.getComment().isPresent());
        assertTrue(st.getOrphanComments().isEmpty());
        assertEquals(0, st.getAllContainedComments().size());
    }

    @Test
    public void commentBeforeIfStatement() {
        Statement st = parser.parseStatement(
                "// a comment before parent" + System.lineSeparator() + "if (file != null) {}");
        assertTrue(st.getComment().isPresent());
        assertTrue(st.getOrphanComments().isEmpty());
        assertEquals(0, st.getAllContainedComments().size());
    }

    @Test
    public void commentBeforeAssignment() {
        Statement st = parser.parseStatement("// a comment" + System.lineSeparator() + "int x = 3;");

        assertTrue(st.getComment().isPresent());
        assertTrue(st.getOrphanComments().isEmpty());
        assertEquals(0, st.getAllContainedComments().size());
    }
}
