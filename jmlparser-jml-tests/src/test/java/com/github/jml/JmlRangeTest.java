/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Range;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.jml.clauses.JmlContract;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Regression tests for the range invariant {@code child.range ⊆ parent.range} on JML contracts. */
class JmlRangeTest {
    private final JavaParser javaParser = createJavaParser();

    @Test
    void methodRangeContainsSingleBlockContract() {
        var cu = parse("""
                class A {
                    /*@ requires x > 0; @*/
                    void m(int x) {}
                }
                """);
        var method = cu.findFirst(MethodDeclaration.class).orElseThrow();
        assertContractRangesContained(method.getRange().orElseThrow(), method);
        assertThat(method.getRange().orElseThrow().begin)
                .isEqualTo(method.getContracts().get(0).getRange().orElseThrow().begin);
    }

    @Test
    void methodRangeContainsMultipleContracts() {
        var cu = parse("""
                class A {
                    /*@ requires x > 0; @*/
                    /*@ ensures \\result > 0; @*/
                    int m(int x) { return x; }
                }
                """);
        var method = cu.findFirst(MethodDeclaration.class).orElseThrow();
        assertThat(method.getContracts()).isNotEmpty();
        assertThat(method.getContracts().get(0).getClauses()).hasSize(2);
        assertContractRangesContained(method.getRange().orElseThrow(), method);
        assertThat(method.getRange().orElseThrow().begin)
                .isEqualTo(method.getContracts().get(0).getRange().orElseThrow().begin);
    }

    @Test
    void methodRangeContainsLineCommentContract() {
        var cu = parse("""
                class A {
                    //@ requires x > 0;
                    void m(int x) {}
                }
                """);
        var method = cu.findFirst(MethodDeclaration.class).orElseThrow();
        assertContractRangesContained(method.getRange().orElseThrow(), method);
    }

    @Test
    void constructorRangeContainsContract() {
        var cu = parse("""
                class A {
                    /*@ requires x > 0; @*/
                    A(int x) {}
                }
                """);
        var constructor = cu.findFirst(ConstructorDeclaration.class).orElseThrow();
        assertContractRangesContained(constructor.getRange().orElseThrow(), constructor);
    }

    @Test
    void modelMethodRangeContainsContract() {
        var cu = parse("""
                class A {
                    /*@ model_behavior
                        requires true;
                        model int m() { return 1; }
                    @*/
                }
                """);
        var method = cu.findFirst(MethodDeclaration.class).orElseThrow();
        assertThat(method.getContracts()).isNotEmpty();
        assertContractRangesContained(method.getRange().orElseThrow(), method);
    }

    private static void assertContractRangesContained(
            Range parent, com.github.javaparser.ast.jml.NodeWithContracts<?> node) {
        for (JmlContract contract : node.getContracts()) {
            var range = contract.getRange().orElseThrow();
            assertThat(range.begin.isBefore(parent.begin)).isFalse();
            assertThat(range.end.isAfter(parent.end)).isFalse();
        }
    }

    private com.github.javaparser.ast.CompilationUnit parse(String code) {
        var result = javaParser.parse(code);
        assertThat(result.getProblems()).isEmpty();
        return result.getResult().orElseThrow();
    }

    private static JavaParser createJavaParser() {
        var config = new ParserConfiguration();
        config.setProcessJml(true);
        config.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        return new JavaParser(config);
    }
}
