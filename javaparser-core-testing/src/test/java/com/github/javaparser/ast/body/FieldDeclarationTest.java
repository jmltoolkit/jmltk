/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.body;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.NodeList;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FieldDeclarationTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void wofjweoifj() {
        CompilationUnit compilationUnit = parser.parse("" + "class A {\n" + "    int a, b;\n" + "}");

        BodyDeclaration<?> declaration = compilationUnit.getType(0).getMembers().get(0);
        FieldDeclaration fieldDeclaration = declaration.asFieldDeclaration();
        VariableDeclarator var1 = fieldDeclaration.getVariables().get(0);
        VariableDeclarator var2 = fieldDeclaration.getVariables().get(1);
        assertEquals(var1, var1.getType().getParentNode().get());
        assertEquals(var2, var2.getType().getParentNode().get());
    }

    @Test
    void setModifiersPrimitiveType() {
        FieldDeclaration field =
                parser.parseBodyDeclaration("public static final int var = 1;").asFieldDeclaration();
        testChangingModifiers(field);
    }

    @Test
    void setModifiersNonPrimitiveType() {
        FieldDeclaration field = parser.parseBodyDeclaration("public static final String var = \"a\";")
                .asFieldDeclaration();
        testChangingModifiers(field);
    }

    private void testChangingModifiers(FieldDeclaration field) {
        NodeList<Modifier> modifiers = field.getModifiers();
        assertTrue(modifiers.contains(Modifier.publicModifier()));
        assertTrue(modifiers.contains(Modifier.staticModifier()));
        assertTrue(modifiers.contains(Modifier.finalModifier()));
        assertEquals(3, modifiers.size());

        field.setModifiers(new NodeList<Modifier>());
        modifiers = field.getModifiers();
        assertEquals(0, modifiers.size());

        field.setModifiers(Modifier.DefaultKeyword.PRIVATE, Modifier.DefaultKeyword.SYNCHRONIZED);
        modifiers = field.getModifiers();
        assertTrue(modifiers.contains(Modifier.privateModifier()));
        assertTrue(modifiers.contains(Modifier.synchronizedModifier()));
        assertEquals(2, modifiers.size());
    }

    @Test
    void interfaceFieldTest() {
        CompilationUnit compilationUnit = parser.parse("" + "interface A {\n"
                + "    int a = 1;\n"
                + "    static int a_s = 1;\n"
                + "    final int a_f = 1;\n"
                + "    static final int a_s_f = 1;\n"
                + "    String b = \"b\";\n"
                + "    static String b_s = \"b\";\n"
                + "    final String b_f = \"b\";\n"
                + "    static final String b_s_f = \"b\";\n"
                + "}\n");
        for (int i = 0; i < 8; ++i) {
            BodyDeclaration<?> declaration =
                    compilationUnit.getType(0).getMembers().get(i);
            FieldDeclaration fieldDeclaration = declaration.asFieldDeclaration();
            Assertions.assertTrue(fieldDeclaration.isStatic());
            Assertions.assertTrue(fieldDeclaration.isFinal());
        }
    }

    /** The fields of an annotation interface are public, static and final as well (JLS 9.3). */
    @Test
    void annotationInterfaceFieldTest() {
        FieldDeclaration a = parser.parse("@interface A { int a = 1; }")
                .findFirst(FieldDeclaration.class)
                .get();
        assertAll(() -> assertTrue(a.isPublic()), () -> assertTrue(a.isStatic()), () -> assertTrue(a.isFinal()));
    }

    /** The members of an anonymous class are not members of the enclosing interface. */
    @Test
    void anonymousClassFieldInsideInterfaceTest() {
        FieldDeclaration a = parser.parse("interface A { Object o = new Object() { int a = 1; }; }")
                .findFirst(
                        FieldDeclaration.class,
                        field -> field.getVariable(0).getNameAsString().equals("a"))
                .get();
        assertAll(() -> assertFalse(a.isPublic()), () -> assertFalse(a.isStatic()), () -> assertFalse(a.isFinal()));
    }

    /**
     * Regression test for issue #4056.
     */
    @Test
    void testEnumWithPrivateFieldInsideInterface() {
        String source = "interface Outer {\n" + "  enum Numbers {\n"
                + "    ONE(1),\n"
                + "    TWO(2),\n"
                + "    THREE(3);\n"
                + "\n"
                + "    Numbers(int i) {\n"
                + "      this.i = i;\n"
                + "    }\n"
                + "\n"
                + "    private int i;\n"
                + "  }\n"
                + "}";
        CompilationUnit cu = parser.parse(source);
        FieldDeclaration i = cu.getTypes()
                .get(0)
                .asClassOrInterfaceDeclaration()
                .getMembers()
                .get(0)
                .asEnumDeclaration()
                .getFields()
                .get(0);
        assertAll(() -> assertFalse(i.isPublic()), () -> assertFalse(i.isStatic()), () -> assertFalse(i.isFinal()));
    }
}
