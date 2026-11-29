/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Name resolution inside KeY {@code ccatch} branches (issue #7). */
class KeyCcatchResolutionTest {

    private CompilationUnit cu;

    @BeforeEach
    void parseFixture() throws Exception {
        ParserConfiguration configuration = new ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        configuration.setSymbolResolver(
                new JavaSymbolSolver(new ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())));
        JavaParser parser = new JavaParser(configuration);
        File file = new File("src/test/resources/com/github/jml/resolution/KeyScopes.java").getAbsoluteFile();
        ParseResult<CompilationUnit> result = parser.parse(file);
        assertThat(result.getProblems()).isEmpty();
        cu = result.getResult().orElseThrow();
    }

    @Test
    void ccatchReturnParameterResolves() {
        MethodDeclaration method = cu.getClassByName("KeyScopes")
                .orElseThrow()
                .getMethodsByName("ccatchReturnParameter")
                .get(0);
        List<NameExpr> uses =
                method.findAll(NameExpr.class, it -> it.getNameAsString().equals("val"));
        assertThat(uses).hasSize(1);
        assertThat(uses.get(0).resolve().getName()).isEqualTo("val");
        assertThat(uses.get(0).calculateResolvedType().describe()).isEqualTo("int");
    }

    @Test
    void ccatchExceptionParameterResolves() {
        MethodDeclaration method = cu.getClassByName("KeyScopes")
                .orElseThrow()
                .getMethodsByName("ccatchExceptionParameter")
                .get(0);
        List<NameExpr> uses =
                method.findAll(NameExpr.class, it -> it.getNameAsString().equals("t"));
        assertThat(uses).hasSize(1);
        assertThat(uses.get(0).resolve().getName()).isEqualTo("t");
        assertThat(uses.get(0).calculateResolvedType().describe()).isEqualTo("java.lang.Throwable");
    }
}
