/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Resolution of the qualified this expression {@code TypeName.this}. It denotes the lexically
 * enclosing instance of the class {@code TypeName} (JLS 15.8.4). The type name is resolved in
 * the scope of the expression.
 */
class QualifiedThisResolutionTest {

    private static final String NESTED = "class A {\n"
            + "    int x;\n"
            + "    class G {\n"
            + "        int y;\n"
            + "        class H {\n"
            + "            int z;\n"
            + "            int inH() { return H.this.z; }\n"
            + "            int inG() { return G.this.y; }\n"
            + "            int inA() { return A.this.x; }\n"
            + "            int qualifiedName() { return A.G.this.y; }\n"
            + "        }\n"
            + "    }\n"
            + "}";

    private static final String HIDDEN = "class A {\n"
            + "    class G {\n"
            + "        int y;\n"
            + "        int m() { return 1; }\n"
            + "        class H {\n"
            + "            boolean y;\n"
            + "            boolean m() { return true; }\n"
            + "            int fieldOfG() { return G.this.y; }\n"
            + "            boolean fieldOfH() { return H.this.y; }\n"
            + "            int methodOfG() { return G.this.m(); }\n"
            + "            boolean methodOfH() { return H.this.m(); }\n"
            + "        }\n"
            + "    }\n"
            + "}";

    private static CompilationUnit parse(String source) {
        ParserConfiguration config =
                new ParserConfiguration().setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        return new JavaParser(config).parse(source).getResult().orElseThrow();
    }

    private static <N extends Node> N find(CompilationUnit cu, Class<N> kind, String text) {
        return cu.findFirst(kind, n -> n.toString().equals(text)).orElseThrow();
    }

    private static String declarationOf(CompilationUnit cu, String thisExpr) {
        return find(cu, ThisExpr.class, thisExpr).resolve().getQualifiedName();
    }

    private static String typeOf(CompilationUnit cu, String thisExpr) {
        return find(cu, ThisExpr.class, thisExpr).calculateResolvedType().describe();
    }

    private static ResolvedFieldDeclaration field(CompilationUnit cu, String access) {
        return find(cu, FieldAccessExpr.class, access).resolve().asField();
    }

    @Test
    void qualifiedThisDenotesTheEnclosingClassOfThatName() {
        CompilationUnit cu = parse(NESTED);
        assertEquals("A.G.H", declarationOf(cu, "H.this"));
        assertEquals("A.G", declarationOf(cu, "G.this"));
        assertEquals("A", declarationOf(cu, "A.this"));
        assertEquals("A.G.H", typeOf(cu, "H.this"));
        assertEquals("A.G", typeOf(cu, "G.this"));
        assertEquals("A", typeOf(cu, "A.this"));
    }

    @Test
    void typeNameOfQualifiedThisMayBeQualified() {
        CompilationUnit cu = parse(NESTED);
        assertEquals("A.G", declarationOf(cu, "A.G.this"));
        assertEquals("A.G", typeOf(cu, "A.G.this"));
        assertEquals("A.G", field(cu, "A.G.this.y").declaringType().getQualifiedName());
    }

    @Test
    void fieldAccessOnQualifiedThisIsResolvedInTheEnclosingClass() {
        CompilationUnit cu = parse(NESTED);
        assertEquals("A.G.H", field(cu, "H.this.z").declaringType().getQualifiedName());
        assertEquals("A.G", field(cu, "G.this.y").declaringType().getQualifiedName());
        assertEquals("A", field(cu, "A.this.x").declaringType().getQualifiedName());
        assertEquals(
                "int",
                find(cu, FieldAccessExpr.class, "G.this.y")
                        .calculateResolvedType()
                        .describe());
    }

    @Test
    void fieldOfTheInnerClassDoesNotHideTheFieldOfTheEnclosingClass() {
        CompilationUnit cu = parse(HIDDEN);
        assertEquals("A.G", field(cu, "G.this.y").declaringType().getQualifiedName());
        assertEquals("int", field(cu, "G.this.y").getType().describe());
        assertEquals(
                "int",
                find(cu, FieldAccessExpr.class, "G.this.y")
                        .calculateResolvedType()
                        .describe());
        assertEquals("A.G.H", field(cu, "H.this.y").declaringType().getQualifiedName());
        assertEquals("boolean", field(cu, "H.this.y").getType().describe());
    }

    @Test
    void nameOfAFieldAccessOnQualifiedThisIsResolvedInTheEnclosingClass() {
        CompilationUnit cu = parse(HIDDEN);
        FieldAccessExpr access = find(cu, FieldAccessExpr.class, "G.this.y");
        assertEquals(
                "A.G",
                JavaParserFacade.get(new ReflectionTypeSolver())
                        .solve(access.getName())
                        .getCorrespondingDeclaration()
                        .asField()
                        .declaringType()
                        .getQualifiedName());
    }

    @Test
    void methodCallOnQualifiedThisIsResolvedInTheEnclosingClass() {
        CompilationUnit cu = parse(HIDDEN);
        assertEquals(
                "A.G.m()",
                find(cu, MethodCallExpr.class, "G.this.m()").resolve().getQualifiedSignature());
        assertEquals(
                "A.G.H.m()",
                find(cu, MethodCallExpr.class, "H.this.m()").resolve().getQualifiedSignature());
    }

    @Test
    void enclosingClassHidesATopLevelClassOfTheSameName() {
        CompilationUnit cu = parse("class G {\n"
                + "}\n"
                + "class A {\n"
                + "    class G {\n"
                + "        int y;\n"
                + "        class H {\n"
                + "            int m() { return G.this.y; }\n"
                + "        }\n"
                + "    }\n"
                + "}");
        assertEquals("A.G", declarationOf(cu, "G.this"));
        assertEquals("A.G", typeOf(cu, "G.this"));
        assertEquals("A.G", field(cu, "G.this.y").declaringType().getQualifiedName());
    }

    @Test
    void nameOfTheEnclosingClassIsComparedAsAWhole() {
        CompilationUnit cu = parse("class G {\n"
                + "    int y;\n"
                + "    class BigG {\n"
                + "        class H {\n"
                + "            int m() { return G.this.y; }\n"
                + "        }\n"
                + "    }\n"
                + "}");
        assertEquals("G", declarationOf(cu, "G.this"));
        assertEquals("G", typeOf(cu, "G.this"));
        assertEquals("G", field(cu, "G.this.y").declaringType().getQualifiedName());
    }

    @Test
    void qualifiedThisInAnAnonymousClassDenotesTheEnclosingClass() {
        CompilationUnit cu = parse("class A {\n"
                + "    int x;\n"
                + "    Object o = new Object() {\n"
                + "        int x() { return A.this.x; }\n"
                + "    };\n"
                + "}");
        assertEquals("A", declarationOf(cu, "A.this"));
        assertEquals("A", typeOf(cu, "A.this"));
        assertEquals("A", field(cu, "A.this.x").declaringType().getQualifiedName());
    }
}
