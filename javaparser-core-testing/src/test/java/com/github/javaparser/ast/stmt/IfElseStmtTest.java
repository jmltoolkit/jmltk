/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.stmt;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IfElseStmtTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void issue1247withElseSingleStmt() {
        IfStmt ifStmt = parser.parseStatement("if (cond) doSomething(); else doSomethingElse();")
                .asIfStmt();
        assertFalse(ifStmt.hasElseBlock());
        assertTrue(ifStmt.hasElseBranch());
        assertFalse(ifStmt.hasCascadingIfStmt());
    }

    @Test
    void issue1247withElseBlockStmt() {
        IfStmt ifStmt = parser.parseStatement("if (cond) doSomething(); else { doSomethingElse(); }")
                .asIfStmt();
        assertTrue(ifStmt.hasElseBlock());
        assertTrue(ifStmt.hasElseBranch());
        assertFalse(ifStmt.hasCascadingIfStmt());
    }

    @Test
    void issue1247withElseSingleStmtWhichIsAnIf() {
        IfStmt ifStmt = parser.parseStatement("if (cond1) doSomething(); else if (cond2) doSomethingElse();")
                .asIfStmt();
        assertFalse(ifStmt.hasElseBlock());
        assertTrue(ifStmt.hasElseBranch());
        assertTrue(ifStmt.hasCascadingIfStmt());
    }
}
