/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.CharLiteralExpr;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import org.junit.jupiter.api.Test;

import static com.github.javaparser.utils.TestUtils.assertNoProblems;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #5012: Lexical error when parsing Unicode escapes with multiple 'u' characters.
 *
 * <p>JLS §3.3 defines {@code UnicodeMarker} as {@code u {u}}, i.e. one or more {@code u}
 * characters after the backslash are valid.
 */
public class Issue5012Test {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void parseStringWithMultipleUUnicodeEscape() {
        StringLiteralExpr expr = parser.parseExpression("\"t\\uuuu1234\"");
        assertEquals("t\\uuuu1234", expr.getValue());
    }

    @Test
    void parseStringWithSingleUUnicodeEscape() {
        StringLiteralExpr expr = parser.parseExpression("\"t\\u1234\"");
        assertEquals("t\\u1234", expr.getValue());
    }

    @Test
    void parseCharWithMultipleUUnicodeEscape() {
        CharLiteralExpr expr = parser.parseExpression("'\\uuuu1234'");
        assertEquals("\\uuuu1234", expr.getValue());
    }

    @Test
    void parseIdentifierWithMultipleUUnicodeEscape() {
        SimpleName name = parser.parseSimpleName("xxx\\uuu2122xxx");
        assertEquals("xxx\\uuu2122xxx", name.asString());
    }

    @Test
    void parseCompilationUnitWithMultipleUUnicodeEscapes() {
        String code = "public class UnicodeTest {\n"
                + "    private String s1 = \"t\\u1234\";\n"
                + "    private String s2 = \"t\\uuuu1234\";\n"
                + "    private char c = '\\uuu0041';\n"
                + "}\n";

        ParserConfiguration configuration = new ParserConfiguration();
        configuration.setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);
        JavaParser parser = new JavaParser(configuration);
        ParseResult<CompilationUnit> result = parser.parse(code);

        assertTrue(result.isSuccessful(), () -> "Expected successful parse, problems: " + result.getProblems());
        assertNoProblems(result);
    }

    @Test
    void parseCompilationUnitWithMultipleUUnicodeEscapesAndPreprocess() {
        String code = "public class UnicodeTest {\n"
                + "    private String s1 = \"t\\u1234\";\n"
                + "    private String s2 = \"t\\uuuu1234\";\n"
                + "}\n";

        ParserConfiguration configuration = new ParserConfiguration();
        configuration.setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);
        configuration.setPreprocessUnicodeEscapes(true);
        JavaParser parser = new JavaParser(configuration);
        ParseResult<CompilationUnit> result = parser.parse(code);

        assertTrue(result.isSuccessful(), () -> "Expected successful parse, problems: " + result.getProblems());
        assertNoProblems(result);
    }
}
