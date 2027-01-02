/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StringLiteralExprTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void unicodeEscapesArePreservedInStrings() {
        StringLiteralExpr omega = parser.parseExpression("\"xxx\\u03a9xxx\"");
        assertEquals("xxx\\u03a9xxx", omega.getValue());
    }

    @Test
    void spaceEscapeIsTranslated() {
        // JLS 3.10.7: \s is an escape sequence for a space in string literals, not only in text blocks
        StringLiteralExpr s = parser.parseExpression("\"a\\sb\\s\"");
        assertEquals("a b ", s.asString());
    }

    @Test
    void escapedBackslashBeforeSIsNotASpaceEscape() {
        StringLiteralExpr s = parser.parseExpression("\"a\\\\sb\"");
        assertEquals("a\\sb", s.asString());
    }

    @Test
    void unicodeEscapesAreTranslatedBeforeEscapeSequences() {
        // JLS 3.3: the second of two backslashes does not begin a Unicode escape
        assertEquals("A\n", parseStringLiteral("\\u0041\\u005cn"));
        assertEquals("\\u0041", parseStringLiteral("\\\\u0041"));
        assertEquals("\\A", parseStringLiteral("\\\\\\u0041"));
    }

    private String parseStringLiteral(String value) {
        StringLiteralExpr s = parser.parseExpression('"' + value + '"');
        return s.asString();
    }
}
