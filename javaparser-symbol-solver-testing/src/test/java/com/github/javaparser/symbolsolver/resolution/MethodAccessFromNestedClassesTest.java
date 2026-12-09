/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.resolution.logic.MethodResolutionLogic;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Access to methods when the lookup is given the class that contains the call (JLS 6.6.1, 6.6.2.1). A private method
 * is accessible in the whole top-level class that contains its declaration. A protected method is accessible outside
 * its package in the body of a subclass of its class, which includes the classes nested in the subclass.
 */
class MethodAccessFromNestedClassesTest {

    @TempDir
    Path sources;

    private void write(String path, String source) throws IOException {
        Path file = sources.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }

    /** Returns whether the method without arguments is found in a class when it is called from another class. */
    private boolean isAccessible(String method, String in, String from) {
        var solver = new CombinedTypeSolver(new ReflectionTypeSolver(), new JavaParserTypeSolver(sources));
        return MethodResolutionLogic.solveMethodInType(solver.solveType(in), method, List.of(), solver.solveType(from))
                .isSolved();
    }

    @Test
    void privateMethodIsAccessibleInTheWholeTopLevelClass() throws IOException {
        write(
                "Outer.java",
                "class Outer {\n" + "    private int secret() { return 1; }\n"
                        + "    class Mid { class Leaf { } }\n"
                        + "    static class A { private int p() { return 1; } }\n" + "    static class B { }\n"
                        + "}");
        assertAll(
                () -> assertTrue(isAccessible("secret", "Outer", "Outer")),
                () -> assertTrue(isAccessible("secret", "Outer", "Outer.Mid")),
                () -> assertTrue(isAccessible("secret", "Outer", "Outer.Mid.Leaf")),
                () -> assertTrue(isAccessible("p", "Outer.A", "Outer")),
                () -> assertTrue(isAccessible("p", "Outer.A", "Outer.B")));
    }

    @Test
    void privateMethodIsNotAccessibleInAnotherTopLevelClass() throws IOException {
        write("X.java", "class X { private int p() { return 1; } }\n" + "class Y { class In { } }");
        assertAll(() -> assertFalse(isAccessible("p", "X", "Y")), () -> assertFalse(isAccessible("p", "X", "Y.In")));
    }

    @Test
    void protectedMethodIsAccessibleInClassesNestedInASubclass() throws IOException {
        write(
                "p/Base.java",
                "package p;\n" + "public class Base {\n" + "    protected int pm() { return 8; }\n"
                        + "    protected static int ps() { return 9; }\n" + "}");
        write(
                "q/Sub.java",
                "package q;\n" + "public class Sub extends p.Base {\n" + "    class In { class Deep { } }\n"
                        + "    static class S { }\n" + "}");
        assertAll(
                () -> assertTrue(isAccessible("pm", "q.Sub", "q.Sub")),
                () -> assertTrue(isAccessible("pm", "q.Sub", "q.Sub.In")),
                () -> assertTrue(isAccessible("pm", "q.Sub", "q.Sub.In.Deep")),
                () -> assertTrue(isAccessible("ps", "q.Sub", "q.Sub.S")));
    }

    @Test
    void protectedMethodIsNotAccessibleInAnUnrelatedClassOfAnotherPackage() throws IOException {
        write("p/Base.java", "package p;\npublic class Base { protected int pm() { return 8; } }");
        write("q/Sub.java", "package q;\npublic class Sub extends p.Base { }");
        write("q/U.java", "package q;\npublic class U { class In { } }");
        assertAll(
                () -> assertFalse(isAccessible("pm", "q.Sub", "q.U")),
                () -> assertFalse(isAccessible("pm", "q.Sub", "q.U.In")));
    }

    @Test
    void methodWithPackageAccessIsNotAccessibleInAnotherPackage() throws IOException {
        write("p/Base.java", "package p;\npublic class Base { int pk() { return 8; } }");
        write("q/Sub.java", "package q;\npublic class Sub extends p.Base { class In { } }");
        assertAll(
                () -> assertFalse(isAccessible("pk", "p.Base", "q.Sub")),
                () -> assertFalse(isAccessible("pk", "p.Base", "q.Sub.In")));
    }
}
