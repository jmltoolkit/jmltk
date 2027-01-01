/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.ConditionalExpr;
import com.github.javaparser.ast.expr.SwitchExpr;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Object is a supertype of every interface (JLS 4.10.2), so the least upper bound of an interface and a type that
 * does not implement it is Object.
 */
class Issue5158Test extends AbstractSymbolResolutionTest {

    private static CompilationUnit parse(String code) {
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        return new JavaParser(configuration).parse(code).getResult().get();
    }

    @Test
    void switchExpressionOfAnInterfaceAndAClass() {
        CompilationUnit cu = parse("import java.util.HashMap;\n"
                + "import java.util.Map;\n"
                + "class Test {\n"
                + "    Object m(int i) {\n"
                + "        Map<String, String> map = new HashMap<>();\n"
                + "        Object o = switch (i) {\n"
                + "            case 0 -> map;\n"
                + "            default -> Integer.valueOf(i);\n"
                + "        };\n"
                + "        return o;\n"
                + "    }\n"
                + "}");

        SwitchExpr switchExpr = cu.findFirst(SwitchExpr.class).get();

        assertEquals("java.lang.Object", switchExpr.calculateResolvedType().describe());
    }

    @Test
    void switchExpressionOfTwoUnrelatedInterfaces() {
        CompilationUnit cu = parse("import java.util.Map;\n"
                + "class Test {\n"
                + "    Object m(int i, Map<String, String> map, Runnable runnable) {\n"
                + "        return switch (i) {\n"
                + "            case 0 -> map;\n"
                + "            default -> runnable;\n"
                + "        };\n"
                + "    }\n"
                + "}");

        SwitchExpr switchExpr = cu.findFirst(SwitchExpr.class).get();

        assertEquals("java.lang.Object", switchExpr.calculateResolvedType().describe());
    }

    @Test
    void conditionalExpressionOfAnInterfaceAndAClass() {
        CompilationUnit cu = parse("import java.util.Map;\n"
                + "class Test {\n"
                + "    Object m(boolean b, Map<String, String> map) {\n"
                + "        return b ? map : Integer.valueOf(0);\n"
                + "    }\n"
                + "}");

        ConditionalExpr conditionalExpr = cu.findFirst(ConditionalExpr.class).get();

        assertEquals("java.lang.Object", conditionalExpr.calculateResolvedType().describe());
    }

    @Test
    void switchExpressionOfAClassAndAnInterfaceSharingAnInterface() {
        // Object must not hide the shared interface
        CompilationUnit cu = parse("import java.util.ArrayList;\n"
                + "class Test {\n"
                + "    Object m(int i, ArrayList<String> list) {\n"
                + "        return switch (i) {\n"
                + "            case 0 -> list;\n"
                + "            default -> Integer.valueOf(i);\n"
                + "        };\n"
                + "    }\n"
                + "}");

        SwitchExpr switchExpr = cu.findFirst(SwitchExpr.class).get();

        assertEquals("java.io.Serializable", switchExpr.calculateResolvedType().describe());
    }
}
