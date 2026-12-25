/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import org.junit.jupiter.api.Test;

import static com.github.javaparser.StaticJavaParser.parseExpression;
import static org.junit.jupiter.api.Assertions.assertEquals;

class StringLiteralExprTest {
    @Test
    void unicodeEscapesArePreservedInStrings() {
        StringLiteralExpr omega = parseExpression("\"xxx\\u03a9xxx\"");
        assertEquals("xxx\\u03a9xxx", omega.getValue());
    }

    @Test
    void spaceEscapeIsTranslated() {
        // JLS 3.10.7: \s is an escape sequence for a space in string literals, not only in text blocks
        StringLiteralExpr s = parseExpression("\"a\\sb\\s\"");
        assertEquals("a b ", s.asString());
    }

    @Test
    void escapedBackslashBeforeSIsNotASpaceEscape() {
        StringLiteralExpr s = parseExpression("\"a\\\\sb\"");
        assertEquals("a\\sb", s.asString());
    }
}
