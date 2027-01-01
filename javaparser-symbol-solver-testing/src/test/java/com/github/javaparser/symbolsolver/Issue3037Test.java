/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.symbolsolver.resolution.AbstractResolutionTest;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class Issue3037Test extends AbstractResolutionTest {

    @Test
    void resolvingOverloadedMethodWithLambdaShouldUseParameterCountToDisambiguate() {
        // File.listFiles(FileFilter) takes a 1-parameter functional interface
        // File.listFiles(FilenameFilter) takes a 2-parameter functional interface
        // A 2-parameter lambda should resolve to the FilenameFilter overload
        String code = "import java.io.File;\n"
                + "class A {\n"
                + "    void test() {\n"
                + "        File directory = new File(\".\");\n"
                + "        File[] files = directory.listFiles((dir, name) -> name.endsWith(\".txt\"));\n"
                + "    }\n"
                + "}";
        ParserConfiguration config = new ParserConfiguration();
        config.setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        StaticJavaParser.setConfiguration(config);
        CompilationUnit cu = StaticJavaParser.parse(code);
        MethodCallExpr mce = cu.findFirst(MethodCallExpr.class).get();
        ResolvedMethodDeclaration resolved = mce.resolve();
        assertEquals("listFiles", resolved.getName());
        assertEquals(1, resolved.getNumberOfParams());
        assertEquals(
                "java.io.FilenameFilter",
                resolved.getParam(0).getType().asReferenceType().getQualifiedName());
    }

    @Test
    void resolvingOverloadedMethodWithSingleParamLambdaShouldResolveToFileFilter() {
        // A 1-parameter lambda should resolve to the FileFilter overload
        String code = "import java.io.File;\n"
                + "class A {\n"
                + "    void test() {\n"
                + "        File directory = new File(\".\");\n"
                + "        File[] files = directory.listFiles(f -> f.isDirectory());\n"
                + "    }\n"
                + "}";
        ParserConfiguration config = new ParserConfiguration();
        config.setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        StaticJavaParser.setConfiguration(config);
        CompilationUnit cu = StaticJavaParser.parse(code);
        MethodCallExpr mce = cu.findFirst(MethodCallExpr.class).get();
        ResolvedMethodDeclaration resolved = mce.resolve();
        assertEquals("listFiles", resolved.getName());
        assertEquals(1, resolved.getNumberOfParams());
        assertEquals(
                "java.io.FileFilter",
                resolved.getParam(0).getType().asReferenceType().getQualifiedName());
    }

    @Test
    void resolvingMethodCallInsideLambdaOnReflectionResolvedType() {
        // Reproduces AnalyseJavaSymbolSolver060Test failure:
        // s.getQualifiedName().equals(Object.class.getCanonicalName()) inside a lambda
        // must resolve equals to java.lang.String.equals(java.lang.Object)
        String code = "import java.util.*;\n"
                + "class A {\n"
                + "    void test() {\n"
                + "        List<String> list = new ArrayList<>();\n"
                + "        list.removeIf(s -> s.equals(Object.class.getCanonicalName()));\n"
                + "    }\n"
                + "}";
        ParserConfiguration config = new ParserConfiguration();
        config.setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        StaticJavaParser.setConfiguration(config);
        CompilationUnit cu = StaticJavaParser.parse(code);
        // Find the equals() call (second MethodCallExpr, after removeIf)
        List<MethodCallExpr> calls = cu.findAll(MethodCallExpr.class);
        MethodCallExpr equalsCall = calls.stream()
                .filter(m -> m.getNameAsString().equals("equals"))
                .findFirst()
                .get();
        ResolvedMethodDeclaration resolved = equalsCall.resolve();
        assertEquals("equals", resolved.getName());
        assertEquals(
                "java.lang.Object",
                resolved.getParam(0).getType().asReferenceType().getQualifiedName());
    }
}
