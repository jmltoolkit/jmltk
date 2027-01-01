/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.visitor;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.Position;
import com.github.javaparser.Range;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.stmt.LocalEnumDeclarationStmt;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NodeFinderVisitorTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    NodeFinderVisitor finder = new NodeFinderVisitor(NodeFinderVisitor.fConveringNode);

    @Test
    void testNoCoveringNode() {
        CompilationUnit cu = parser.parse("class X { }");
        Position position = new Position(0, 0);
        Range range = new Range(position, position);
        cu.accept(finder, range);
        assertTrue(finder.getSelectedNode() == null);
    }

    @Test
    void testClassOrInterfaceDeclarationIsCovering() {
        CompilationUnit cu = parser.parse("class X { }");
        ClassOrInterfaceDeclaration cid =
                cu.findFirst(ClassOrInterfaceDeclaration.class).get();
        Range range = new Range(Position.HOME, Position.HOME);
        cu.accept(finder, range);
        assertEquals(cid, finder.getSelectedNode());
    }

    @Test
    void testClassOrInterfaceDeclarationIsCovering2() {
        CompilationUnit cu = parser.parse("class X { }");
        ClassOrInterfaceDeclaration cid =
                cu.findFirst(ClassOrInterfaceDeclaration.class).get();
        cu.accept(finder, range(1, 11));
        assertEquals(cid, finder.getSelectedNode());
    }

    @Test
    void testClassOrInterfaceDeclarationCovering() {
        CompilationUnit cu = parser.parse("class X {\n" + "  Boolean f;\n" + "}");

        ClassOrInterfaceDeclaration cid =
                cu.findFirst(ClassOrInterfaceDeclaration.class).get();
        cu.accept(finder, range(2, 11));
        assertEquals(cid, finder.getSelectedNode());
    }

    @Test
    void testNoCoveringOrCoveredNode2() {
        CompilationUnit cu = parser.parse("class X {\n" + "  void f() {\n" + "     int i = 0;\n" + "  }\n" + "}");
        MethodDeclaration md = cu.findFirst(MethodDeclaration.class).get();
        cu.accept(finder, range(3, 11));
        System.out.println(finder.getSelectedNode().toString());
        assertEquals(md.getBody().get(), finder.getSelectedNode());
    }

    @Test
    void testLocalEnumDeclarationStmtIsCovering() {
        LocalEnumDeclarationStmt stmt = new LocalEnumDeclarationStmt(new EnumDeclaration().setName("E"));
        NodeFinderVisitor localFinder = new NodeFinderVisitor((n, r) -> n == stmt);

        stmt.accept(localFinder, new Range(Position.HOME, Position.HOME));

        assertEquals(stmt, localFinder.getSelectedNode());
    }

    @Test
    void testLocalEnumDeclarationStmtReturnsEarlyWhenEnumDeclarationAlreadyCovering() {
        EnumDeclaration enumDeclaration = new EnumDeclaration().setName("E");
        LocalEnumDeclarationStmt stmt = new LocalEnumDeclarationStmt(enumDeclaration);
        NodeFinderVisitor localFinder = new NodeFinderVisitor((n, r) -> n == enumDeclaration);

        stmt.accept(localFinder, new Range(Position.HOME, Position.HOME));

        assertEquals(enumDeclaration, localFinder.getSelectedNode());
    }

    private Range range(int line, int length) {
        return range(line, 1, length);
    }

    private Range range(int line, int begin, int length) {
        return new Range(new Position(line, begin), new Position(line, length));
    }
}
