/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.jml.body.JmlClassAccessibleDeclaration;
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword;
import com.github.javaparser.ast.jml.clauses.JmlContract;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for issue #185: a keyword-less method contract whose first clause is
 * {@code accessible} must be parsed as a method contract, not as the class-level
 * {@code accessible variable : locations;} declaration. The latter requires the colon, so
 * dispatching on the sole keyword used to make the whole comment a hard parse error.
 */
class LeadingAccessibleClauseTest {

    private final JavaParser javaParser = new JavaParser(new ParserConfiguration().setProcessJml(true));

    private CompilationUnit parse(String source) {
        ParseResult<CompilationUnit> result = javaParser.parse(source);
        assertThat(result.isSuccessful()).as(result.getProblems()::toString).isTrue();
        return result.getResult().orElseThrow();
    }

    private static MethodDeclaration method(CompilationUnit cu, String name) {
        return cu.getClassByName("A").orElseThrow().getMethodsByName(name).get(0);
    }

    private static List<JmlClauseKeyword> kinds(JmlContract contract) {
        return contract.getClauses().stream()
                .map(clause -> clause.getKind().getValue())
                .toList();
    }

    @Test
    void leadingAccessibleAloneFormsMethodContract() {
        CompilationUnit cu = parse("""
                class A {
                    int x;
                    /*@ accessible x; @*/
                    void m() { }
                }
                """);
        MethodDeclaration m = method(cu, "m");

        assertThat(cu.findAll(JmlClassAccessibleDeclaration.class)).isEmpty();
        assertThat(m.getContracts()).hasSize(1);
        assertThat(kinds(m.getContracts().get(0))).containsExactly(JmlClauseKeyword.ACCESSIBLE);
    }

    @Test
    void leadingAccessibleBeforeRequiresFormsOneMethodContract() {
        CompilationUnit cu = parse("""
                class A {
                    int x;
                    boolean b;
                    /*@ accessible x;
                      @ requires b;
                      @*/
                    void m(boolean b) { }
                }
                """);
        MethodDeclaration m = method(cu, "m");

        assertThat(cu.findAll(JmlClassAccessibleDeclaration.class)).isEmpty();
        assertThat(m.getContracts()).hasSize(1);
        assertThat(kinds(m.getContracts().get(0)))
                .containsExactly(JmlClauseKeyword.ACCESSIBLE, JmlClauseKeyword.REQUIRES);
    }

    @Test
    void classLevelAccessibleColonFormIsStillADeclaration() {
        CompilationUnit cu = parse("""
                class A {
                    int x;
                    //@ accessible x : x;
                    void m() { }
                }
                """);

        assertThat(cu.findAll(JmlClassAccessibleDeclaration.class)).hasSize(1);
        assertThat(method(cu, "m").getContracts()).isEmpty();
    }
}
