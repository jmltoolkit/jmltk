/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.body;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import org.junit.jupiter.api.Test;

import static com.github.javaparser.ParserConfiguration.LanguageLevel.JAVA_16;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnumDeclarationTest {

    // Local enums are only permitted starting with Java 16 (JEP 395).
    private final JavaParserAdapter parser =
            StaticJavaParser.newParserAdapter(new ParserConfiguration().setLanguageLevel(JAVA_16));

    @Test
    void topEnum() {
        CompilationUnit cu = parser.parse("enum E{A}");
        EnumDeclaration e = cu.getEnumByName("E").get();

        assertFalse(e.isNestedType());
        assertFalse(e.isLocalEnumDeclaration());
    }

    @Test
    void nestedEnum() {
        CompilationUnit cu = parser.parse("class X{enum E{A}}");
        EnumDeclaration e = cu.getClassByName("X").get().getMembers().get(0).asEnumDeclaration();

        assertTrue(e.isNestedType());
        assertFalse(e.isLocalEnumDeclaration());
    }

    @Test
    void localEnum() {
        CompilationUnit cu = parser.parse("class X{ void x() {enum E{A}} }");
        EnumDeclaration e = cu.findFirst(EnumDeclaration.class).get();

        assertFalse(e.isNestedType());
        assertTrue(e.isLocalEnumDeclaration());
    }
}
