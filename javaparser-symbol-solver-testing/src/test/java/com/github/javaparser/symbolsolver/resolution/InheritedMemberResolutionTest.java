/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Resolution of simple names of fields and methods that a class declares or inherits (JLS 8.2, 8.3, 8.4.8). A private
 * member is not inherited. A member without access modifier is inherited only by classes in the same package. A field
 * that a class declares hides the fields of its supertypes with the same name, even if it is private. A name that is
 * no member of the class denotes a member of an enclosing class (JLS 15.11.1, 15.12.1).
 */
class InheritedMemberResolutionTest {

    @TempDir
    Path sources;

    private CompilationUnit parse(String path, String source) throws IOException {
        Path file = sources.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
        var solver = new CombinedTypeSolver(new ReflectionTypeSolver(), new JavaParserTypeSolver(sources));
        var config = new ParserConfiguration().setSymbolResolver(new JavaSymbolSolver(solver));
        return new JavaParser(config).parse(file).getResult().orElseThrow();
    }

    private static String fieldOf(CompilationUnit cu, String name) {
        var field = cu.findFirst(NameExpr.class, n -> n.getNameAsString().equals(name))
                .orElseThrow()
                .resolve()
                .asField();
        return field.declaringType().getQualifiedName() + "." + field.getName();
    }

    private static String methodOf(CompilationUnit cu, String call) {
        return cu.findFirst(MethodCallExpr.class, m -> m.toString().equals(call))
                .orElseThrow()
                .resolve()
                .getQualifiedSignature();
    }

    private static ClassOrInterfaceDeclaration type(CompilationUnit cu, String name) {
        return cu.findFirst(
                        ClassOrInterfaceDeclaration.class,
                        c -> c.getNameAsString().equals(name))
                .orElseThrow();
    }

    @Test
    void privateFieldOfSuperclassIsNoMember() throws IOException {
        var cu = parse(
                "A.java",
                "class A {\n" + "    private int secret;\n" + "    class In extends A { int f() { return secret; } }\n"
                        + "}");
        assertFalse(type(cu, "In").resolve().hasVisibleField("secret"));
        assertTrue(type(cu, "A").resolve().hasVisibleField("secret"));
    }

    @Test
    void fieldHiddenByPrivateFieldIsNoMember() throws IOException {
        var cu = parse(
                "Outer.java",
                "class Outer {\n" + "    int f = 7;\n" + "    class In extends Mid { int r() { return f; } }\n" + "}\n"
                        + "class Top { int f = 1; }\n" + "class Mid extends Top { private int f = 2; }");
        assertEquals("Outer.f", fieldOf(cu, "f"));
    }

    @Test
    void packagePrivateFieldOfOtherPackageIsNoMember() throws IOException {
        parse("p/A.java", "package p;\npublic class A { int f = 1; }");
        var cu = parse(
                "q/Outer.java",
                "package q;\n" + "public class Outer {\n" + "    int f = 7;\n"
                        + "    public class In extends p.A { int r() { return f; } }\n" + "}");
        assertEquals("q.Outer.f", fieldOf(cu, "f"));
    }

    @Test
    void packagePrivateFieldOfSamePackageIsInherited() throws IOException {
        var cu = parse(
                "Outer.java",
                "class Outer {\n" + "    int v = 7;\n" + "    class In extends Base { int r() { return v; } }\n" + "}\n"
                        + "class Base { int v = 2; }");
        assertEquals("Base.v", fieldOf(cu, "v"));
    }

    @Test
    void privateMethodOfSuperclassIsNoCandidate() throws IOException {
        var cu = parse(
                "A.java",
                "class A {\n" + "    private int m(int i) { return 1; }\n" + "    int m(long l) { return 2; }\n"
                        + "    class In extends A { int c() { return m(1); } }\n" + "}");
        assertEquals("A.m(long)", methodOf(cu, "m(1)"));
    }

    @Test
    void packagePrivateMethodIsNotInheritedThroughOtherPackage() throws IOException {
        parse("q/Sub.java", "package q;\npublic class Sub extends p.Outer { }");
        var cu = parse(
                "p/Outer.java",
                "package p;\n" + "public class Outer {\n" + "    int m(int i) { return 1; }\n"
                        + "    public int m(long l) { return 2; }\n"
                        + "    public class In extends q.Sub { int c() { return m(1); } }\n" + "}");
        assertEquals("p.Outer.m(long)", methodOf(cu, "m(1)"));
    }

    @Test
    void methodOfClassEnclosingSuperclassIsNoMember() throws IOException {
        var cu = parse(
                "Top.java",
                "class Top {\n" + "    static int sm() { return 2; }\n"
                        + "    class C extends A.B { C(A a) { a.super(); } int call() { return sm(); } }\n" + "}\n"
                        + "class A { static int sm() { return 1; } class B { } }");
        assertEquals("Top.sm()", methodOf(cu, "sm()"));
    }

    @Test
    void privateMethodOfEnclosingClassIsFound() throws IOException {
        var cu = parse(
                "A.java",
                "class A {\n" + "    private int get() { return 1; }\n"
                        + "    class In extends A { int c() { return get(); } }\n" + "}");
        assertEquals("A.get()", methodOf(cu, "get()"));
    }
}
