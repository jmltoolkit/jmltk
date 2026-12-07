/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.jml.stmt.JmlBeginStmt;
import com.github.javaparser.ast.jml.stmt.JmlEndStmt;
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Refining blocks: {@code //@ refining} introduces the contract clauses that apply to the
 * following {@code //@ begin ... //@ end} region.
 */
class RefiningBlockTest {

    private static ParseResult<CompilationUnit> parse(String source) {
        ParserConfiguration configuration = new ParserConfiguration().setProcessJml(true);
        return new JavaParser(configuration).parse(source);
    }

    private static String method(String body) {
        return "class A {\n" + body + "\n}\n";
    }

    @Test
    void groupsRefiningBlockIntoRegionNode() {
        ParseResult<CompilationUnit> result = parse(method("""
                void m(int i) {
                    int j = 0;
                    //@ refining
                    //@ assignable j;
                    //@ ensures j >= 11;
                    //@ begin
                    j = i + 10;
                    j++;
                    //@ end
                }
                """));

        assertThat(result.getProblems()).isEmpty();
        CompilationUnit cu = result.getResult().orElseThrow();

        assertThat(cu.findAll(JmlBeginStmt.class)).isEmpty();
        assertThat(cu.findAll(JmlEndStmt.class)).isEmpty();

        assertThat(cu.findAll(JmlRefiningStmt.class)).hasSize(1);
        JmlRefiningStmt refining = cu.findFirst(JmlRefiningStmt.class).orElseThrow();
        assertThat(refining.getContracts()).isNotEmpty();
        assertThat(refining.getStatements()).hasSize(2);
    }

    @Test
    void rejectsBeginWithoutRefining() {
        ParseResult<CompilationUnit> result = parse(method("""
                void m() {
                    //@ begin
                    ;
                    //@ end
                }
                """));

        assertThat(result.getProblems()).isNotEmpty();
    }

    @Test
    void rejectsEndWithoutBegin() {
        ParseResult<CompilationUnit> result = parse(method("""
                void m() {
                    ;
                    //@ end
                }
                """));

        assertThat(result.getProblems()).isNotEmpty();
    }

    @Test
    void rejectsRefiningWithVariableList() {
        ParseResult<CompilationUnit> result = parse(method("""
                void m() {
                    //@ refining : j;
                    //@ begin
                    ;
                    //@ end
                }
                """));

        assertThat(result.getProblems()).isNotEmpty();
    }

    @Test
    void printsRefiningBlockAndReparses() {
        ParseResult<CompilationUnit> result = parse(method("""
                void m(int i) {
                    int j = 0;
                    //@ refining
                    //@ assignable j;
                    //@ ensures j >= 11;
                    //@ begin
                    j = i + 10;
                    j++;
                    //@ end
                }
                """));

        assertThat(result.getProblems()).isEmpty();
        String printed = result.getResult().orElseThrow().toString();
        assertThat(printed).contains("refining");
        assertThat(parse(printed).getProblems()).isEmpty();
    }
}
