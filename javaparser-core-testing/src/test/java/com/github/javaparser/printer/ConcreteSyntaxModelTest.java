/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.expr.ClassExpr;
import com.github.javaparser.utils.LineSeparator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConcreteSyntaxModelTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    private String print(Node node) {
        return ConcreteSyntaxModel.genericPrettyPrint(node);
    }

    @Test
    void printSimpleClassExpr() {
        ClassExpr expr = parser.parseExpression("Foo.class");
        assertEquals("Foo.class", print(expr));
    }

    @Test
    void printArrayClassExpr() {
        ClassExpr expr = parser.parseExpression("Foo[].class");
        assertEquals("Foo[].class", print(expr));
    }

    @Test
    void printGenericClassExpr() {
        ClassExpr expr = parser.parseExpression("Foo<String>.class");
        assertEquals("Foo<String>.class", print(expr));
    }

    @Test
    void printSimplestClass() {
        Node node = parser.parse("class A {}");
        assertEquals("class A {" + LineSeparator.SYSTEM + "}" + LineSeparator.SYSTEM, print(node));
    }

    @Test
    void printAClassWithField() {
        Node node = parser.parse("class A { int a; }");
        assertEquals(
                "class A {" + LineSeparator.SYSTEM
                        + LineSeparator.SYSTEM + "    int a;"
                        + LineSeparator.SYSTEM + "}"
                        + LineSeparator.SYSTEM,
                print(node));
    }

    @Test
    void printParameters() {
        Node node = parser.parseBodyDeclaration("int x(int y, int z) {}");
        assertEquals("int x(int y, int z) {" + LineSeparator.SYSTEM + "}", print(node));
    }

    @Test
    void printReceiverParameter() {
        Node node = parser.parseBodyDeclaration("int x(X A.B.this, int y, int z) {}");
        assertEquals("int x(X A.B.this, int y, int z) {" + LineSeparator.SYSTEM + "}", print(node));
    }

    @Test
    void printAnEmptyInterface() {
        Node node = parser.parse("interface A {}");
        assertEquals("interface A {" + LineSeparator.SYSTEM + "}" + LineSeparator.SYSTEM, print(node));
    }

    @Test
    void printAnEmptyInterfaceWithModifier() {
        Node node = parser.parse("public interface A {}");
        assertEquals("public interface A {" + LineSeparator.SYSTEM + "}" + LineSeparator.SYSTEM, print(node));
    }

    /**
     * The keyword text must come from {@link Modifier.Keyword#asString()}, not from the constant's
     * name: {@code NON_SEALED} spells out as {@code non-sealed}, and lower-casing the name produced
     * the illegal {@code non_sealed}.
     */
    @Test
    void printAClassWithATwoWordModifier() {
        ClassOrInterfaceDeclaration node = new ClassOrInterfaceDeclaration();
        node.setName("A");
        node.setModifiers(Modifier.DefaultKeyword.NON_SEALED);
        assertEquals("non-sealed class A {" + LineSeparator.SYSTEM + "}", print(node));
    }
}
