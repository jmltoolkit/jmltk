/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration;
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword;
import com.github.javaparser.ast.jml.clauses.JmlContract;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for issue #151: a class-level JML contract written before a {@code lemma}
 * declaration belongs to the lemma, not to the following member.
 */
class LemmaContractTest {

    private final JavaParser parser = new JavaParser(new ParserConfiguration().setProcessJml(true));

    private CompilationUnit parse(String source) {
        var result = parser.parse(source);
        assertThat(result.getProblems()).isEmpty();
        return result.getResult().orElseThrow();
    }

    @Test
    void contractBeforeLemmaIsAttachedToTheLemma() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ requires x > 0;
                      @ ensures x >= 0;
                      @ lemma L(int x) \\by { auto; };
                      @*/
                    void m() {}
                }
                """);

        JmlLemmaDeclaration lemma = cu.findAll(JmlLemmaDeclaration.class).getFirst();
        JmlContract contract =
                lemma.getContract().orElseThrow(() -> new AssertionError("the lemma must carry its contract"));

        assertThat(contract.getClauses()).hasSize(2);
        assertThat(contract.getClauses().get(0).getKind().getValue()).isEqualTo(JmlClauseKeyword.REQUIRES);
        assertThat(contract.getClauses().get(1).getKind().getValue()).isEqualTo(JmlClauseKeyword.ENSURES);
        assertThat(contract.toString()).contains("x > 0").contains("x >= 0");

        MethodDeclaration method = cu.findAll(MethodDeclaration.class).getFirst();
        assertThat(method.findAll(JmlContract.class))
                .as("the following method must not inherit the lemma contract")
                .isEmpty();
    }

    @Test
    void contractBeforeLastMemberLemmaIsKept() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ requires x > 0;
                      @ lemma L(int x) \\by { auto; };
                      @*/
                }
                """);

        JmlLemmaDeclaration lemma = cu.findAll(JmlLemmaDeclaration.class).getFirst();
        assertThat(lemma.getContract()).isPresent();
    }

    @Test
    void contractBeforeMethodStillGoesToTheMethod() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ requires x > 0;
                      @ ensures x >= 0;
                      @*/
                    void m() {}
                }
                """);

        assertThat(cu.findAll(JmlLemmaDeclaration.class)).isEmpty();
        MethodDeclaration method = cu.findAll(MethodDeclaration.class).getFirst();
        assertThat(method.findAll(JmlContract.class)).hasSize(1);
    }

    @Test
    void lemmaModifiersStayWithTheContractedLemma() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ requires x > 0;
                      @ public static no_state lemma L(int x) \\by { auto; };
                      @*/
                    void m() {}
                }
                """);

        JmlLemmaDeclaration lemma = cu.findAll(JmlLemmaDeclaration.class).getFirst();
        assertThat(lemma.getContract()).isPresent();
        assertThat(lemma.getModifiers())
                .extracting(Modifier::getKeyword)
                .containsExactly(
                        Modifier.DefaultKeyword.PUBLIC,
                        Modifier.DefaultKeyword.STATIC,
                        Modifier.DefaultKeyword.JML_NO_STATE);
        assertThat(cu.findAll(MethodDeclaration.class).getFirst().getModifiers())
                .as("the following method must not inherit the lemma modifiers")
                .isEmpty();
    }

    @Test
    void lemmaKeepsMultipleAlsoContracts() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ requires x > 0;
                      @ also requires x > 1;
                      @ lemma L(int x) \\by { auto; };
                      @*/
                    void m() {}
                }
                """);

        JmlLemmaDeclaration lemma = cu.findAll(JmlLemmaDeclaration.class).getFirst();
        assertThat(lemma.getContracts()).hasSize(2);
        assertThat(lemma.getContract().orElseThrow())
                .isSameAs(lemma.getContracts().getFirst());
        assertThat(cu.findAll(MethodDeclaration.class).getFirst().findAll(JmlContract.class))
                .isEmpty();
    }

    @Test
    void prettyPrintedContractLemmaReparsesWithTheContractOnTheLemma() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ requires x > 0;
                      @ ensures x >= 0;
                      @ lemma L(int x) \\by { auto; };
                      @*/
                    void m() {}
                }
                """);

        CompilationUnit reparsed = parse(cu.toString());
        JmlLemmaDeclaration lemma = reparsed.findAll(JmlLemmaDeclaration.class).getFirst();
        assertThat(lemma.getContract().orElseThrow().getClauses()).hasSize(2);
        assertThat(reparsed.findAll(MethodDeclaration.class).getFirst().findAll(JmlContract.class))
                .isEmpty();
    }
}
