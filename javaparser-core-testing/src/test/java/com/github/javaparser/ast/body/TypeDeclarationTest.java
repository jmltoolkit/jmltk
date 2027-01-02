/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.body;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.stmt.ReturnStmt;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import org.junit.jupiter.api.Test;

import static com.github.javaparser.utils.TestParser.parseBodyDeclaration;
import static com.github.javaparser.utils.TestParser.parseCompilationUnit;
import static java.util.stream.Collectors.joining;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TypeDeclarationTest {
    @Test
    void qualifiedNameOfClassInDefaultPackage() {
        assertFQN("X", parseCompilationUnit("class X{ }"));
    }

    @Test
    void qualifiedNameOfClassInAPackage() {
        assertFQN("a.b.c.X", parseCompilationUnit("package a.b.c; class X{}"));
    }

    @Test
    void qualifiedNameOfInterfaceInAPackage() {
        assertFQN("a.b.c.X", parseCompilationUnit("package a.b.c; interface X{}"));
    }

    @Test
    void qualifiedNameOfEnumInAPackage() {
        assertFQN("a.b.c.X", parseCompilationUnit("package a.b.c; enum X{}"));
    }

    @Test
    void qualifiedNameOfAnnotationInAPackage() {
        assertFQN("a.b.c.X", parseCompilationUnit("package a.b.c; @interface X{}"));
    }

    @Test
    void qualifiedNameOfNestedClassInAPackage() {
        assertFQN(
                "a.b.c.Outer,a.b.c.Outer.Nested",
                parseCompilationUnit("package a.b.c; class Outer{ class Nested {} }"));
    }

    @Test
    void qualifiedNameOfAnonymousClassCantBeQueried() {
        assertFQN("X", parseCompilationUnit("class X{ int aaa() {new Object(){};} }"));
    }

    @Test
    void qualifiedNameOfLocalClassIsEmpty() {
        assertFQN("X,?", parseCompilationUnit("class X{ int aaa() {class Local {}} }"));
    }

    @Test
    void qualifiedNameOfLocalEnumIsEmpty() {
        assertFQN("X,?", parseCompilationUnit("class X{ int aaa() {enum Local {A}} }"));
    }

    @Test
    void qualifiedNameOfLocalRecordIsEmpty() {
        assertFQN("X,?", parseCompilationUnit("class X{ int aaa() {record Local(int a) {}} }"));
    }

    @Test
    void qualifiedNameOfDetachedClassIsEmpty() {
        assertFQN("?", parseBodyDeclaration("class X{}"));
    }

    /**
     * "module" became a keyword in Java 9, but can still be used as an identifier
     * in certain contexts. This test verifies the AST for an enum named "module"
     * that also uses "module" as a return type and in a field access expression.
     */
    @Test
    void enumWithModuleAsName() {
        String s = "enum module {\n"
                + "  FOO;\n"
                + "\n"
                + "  module foo() {\n"
                + "    return module.FOO;\n"
                + "  }\n"
                + "}\n";

        CompilationUnit cu = parseCompilationUnit(s);

        // Verify there is exactly one enum declaration
        assertEquals(1, cu.findAll(EnumDeclaration.class).size());

        EnumDeclaration enumDecl = cu.findFirst(EnumDeclaration.class).get();
        assertEquals("module", enumDecl.getNameAsString());

        // Verify the enum has one constant "FOO"
        assertEquals(1, enumDecl.getEntries().size());
        EnumConstantDeclaration constant = enumDecl.getEntries().get(0);
        assertEquals("FOO", constant.getNameAsString());

        // Verify the enum has one method "foo"
        assertEquals(1, enumDecl.getMembers().size());
        assertTrue(enumDecl.getMembers().get(0).isMethodDeclaration());

        MethodDeclaration method = enumDecl.getMembers().get(0).asMethodDeclaration();
        assertEquals("foo", method.getNameAsString());

        // Verify the return type is "module"
        assertInstanceOf(ClassOrInterfaceType.class, method.getType());
        assertEquals("module", method.getType().asClassOrInterfaceType().getNameAsString());

        // Verify the method body contains a return statement
        assertTrue(method.getBody().isPresent());
        assertEquals(1, method.getBody().get().getStatements().size());
        assertTrue(method.getBody().get().getStatements().get(0).isReturnStmt());

        ReturnStmt returnStmt = method.getBody().get().getStatements().get(0).asReturnStmt();
        assertTrue(returnStmt.getExpression().isPresent());

        // Verify the return expression is a field access "module.FOO"
        assertTrue(returnStmt.getExpression().get().isFieldAccessExpr());
        assertEquals("module.FOO", returnStmt.getExpression().get().toString());
    }

    void assertFQN(String fqn, Node node) {
        assertEquals(
                fqn,
                node.findAll(TypeDeclaration.class).stream()
                        .map(td -> (TypeDeclaration<?>) td)
                        .map(td -> td.getFullyQualifiedName().orElse("?"))
                        .collect(joining(",")));
    }
}
