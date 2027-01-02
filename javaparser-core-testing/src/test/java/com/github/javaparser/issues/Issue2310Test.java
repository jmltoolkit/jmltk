/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.issues;

import com.github.javaparser.Range;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.printer.lexicalpreservation.LexicalPreservingPrinter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class Issue2310Test {

    /**
     * The identifier's range must equal the range of its single IDENTIFIER token,
     * and must NOT be extended to include trailing array brackets. This holds for
     * every caller of VariableDeclaratorId(): method parameters, multi-dimensional
     * arrays, arrays with type annotations, fields, local variables, and the
     * already-correct catch parameter (control case).
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "class A { void m(String args[]) {} }",
                "class A { void m(String args[][]) {} }",
                "class A { void m(int @Foo [] args @Bar []) {} }",
                "class A { int args[]; }",
                "class A { void m() { int args[] = null; } }",
                "class A { void m() { try {} catch (Exception args) {} } }"
            })
    public void nameRangeMatchesIdentifierTokenForCStyleArray(String code) {
        CompilationUnit cu = StaticJavaParser.parse(code);
        SimpleName name = cu.findAll(SimpleName.class).stream()
                .filter(n -> n.getIdentifier().equals("args"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("args SimpleName not found in: " + code));

        Range nodeRange = name.getRange().orElseThrow(() -> new AssertionError("name has no range: " + code));
        Range tokenRange = name.getTokenRange()
                .orElseThrow(() -> new AssertionError("name has no token range: " + code))
                .getBegin()
                .getRange()
                .orElseThrow(() -> new AssertionError("token has no range: " + code));

        assertEquals(
                tokenRange,
                nodeRange,
                "Name range should equal its single identifier token (no array brackets) for: " + code);
    }

    /**
     * Before the fix, renaming a C-style array local variable through the
     * LexicalPreservingPrinter threw an UnsupportedOperationException because the
     * '[' ']' tokens were wrongly attached to the SimpleName. After the fix the
     * rename is preserved lexically.
     */
    @Test
    public void lexicalPreservingRenameOfCStyleArrayLocalWorks() {
        CompilationUnit cu =
                LexicalPreservingPrinter.setup(StaticJavaParser.parse("class A { void m() { int loc[] = null; } }"));
        cu.findFirst(VariableDeclarator.class).get().getName().setIdentifier("renamed");
        assertEquals("class A { void m() { int renamed[] = null; } }", LexicalPreservingPrinter.print(cu));
    }
}
