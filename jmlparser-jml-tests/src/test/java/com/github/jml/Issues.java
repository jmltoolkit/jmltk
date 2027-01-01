/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.jml.body.JmlClassLevelDeclaration;
import com.github.javaparser.ast.jml.clauses.ContractType;
import com.github.javaparser.ast.stmt.WhileStmt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import static org.assertj.core.api.Assertions.assertThat;

/**
 *
 * @author Alexander Weigl
 * @version 1 (15.08.26)
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class Issues {
    private JavaParser javaParser = createJavaParser();

    private JavaParser createJavaParser() {
        var config = new ParserConfiguration();
        config.setProcessJml(true);
        return new JavaParser(config);
    }

    private Object parse(String source) {
        var r = javaParser.parse(source);
        r.getProblems().forEach(System.out::println);
        assert r.isSuccessful();
        return r.getResult().get();
    }

    @Test
    void issue10() {
        var source = """
                public class PolishFlagSort {
                    /*@
                      @ public normal_behavior
                      @    ensures (\\forall int I, J; 0 <= I && I < J && J < ar.length; ar[I] <= ar[J]);
                      @*/
                    public static void sort ( int[] ar ) {
                	return;
                    }
                }
            """;
        var cu = parse(source);
        assertThat(cu.toString()).isEqualTo("""
                public class PolishFlagSort {

                    /*@ public normal_behavior
                        ensures (\\forall int I, J; 0 <= I && I < J && J < ar.length; ar[I] <= ar[J]);
                       \s
                    */
                    public static void sort(int[] ar) {
                        return;
                    }
                }
                """);
    }

    /**
     * A method contract inside an enum body must be attached to the method, just like in a
     * regular class body. Previously it was mis-parsed as a JML modifier.
     */
    @Test
    void enumMethodContract() {
        var source = """
                public enum Color {
                    RED, GREEN;

                    /*@ normal_behavior
                      @ ensures \\result == 1;
                      @*/
                    public int one() { return 1; }
                }
                """;
        var cu = (CompilationUnit) parse(source);
        var type = (EnumDeclaration) cu.getType(0);
        var method = type.getMethodsByName("one").getFirst();
        assertThat(method.getContracts()).isNotEmpty();
    }

    /**
     * A class invariant before the enum constants must be kept as a class-level construct.
     * {@link com.github.javaparser.ast.body.EnumConstantDeclaration} cannot carry JML docs,
     * so the invariant is stored as a member of the enum.
     */
    @Test
    void enumInvariantBeforeConstants() {
        var source = """
                public enum Color {
                    //@ public invariant true;
                    RED, GREEN;
                }
                """;
        var cu = (CompilationUnit) parse(source);
        var type = (EnumDeclaration) cu.getType(0);
        assertThat(type.getMembers()).anyMatch(it -> it instanceof JmlClassLevelDeclaration<?>);
    }

    /**
     * A class invariant between two enum constants must be kept as a class-level construct.
     */
    @Test
    void enumInvariantBetweenConstants() {
        var source = """
                public enum Color {
                    RED,
                    //@ public invariant true;
                    GREEN;
                }
                """;
        var cu = (CompilationUnit) parse(source);
        var type = (EnumDeclaration) cu.getType(0);
        assertThat(type.getMembers()).anyMatch(it -> it instanceof JmlClassLevelDeclaration<?>);
    }

    /**
     * A class invariant between the constants and the first method must not be turned into a
     * modifier of that method.
     */
    @Test
    void enumInvariantBeforeMethod() {
        var source = """
                public enum Color {
                    RED, GREEN;

                    //@ public invariant true;
                    public int one() { return 1; }
                }
                """;
        var cu = (CompilationUnit) parse(source);
        var type = (EnumDeclaration) cu.getType(0);
        assertThat(type.getMembers()).anyMatch(it -> it instanceof JmlClassLevelDeclaration<?>);
        MethodDeclaration method = type.getMethodsByName("one").getFirst();
        assertThat(method.getContracts()).isEmpty();
    }

    /**
     * A loop contract with a visibility modifier and a {@code decreases} clause must parse as a
     * single loop contract carrying the modifier.
     */
    @Test
    void issue210LoopContractWithVisibilityAndDecreases() {
        var source = """
                class A {
                    void m(int n) {
                        /*@ loop_contract public normal_behavior
                          @ requires n >= 0;
                          @ ensures true;
                          @ decreases n;
                          @*/
                        while (n > 0) {
                            n--;
                        }
                    }
                }
                """;
        var cu = (CompilationUnit) parse(source);
        var whileStmt = cu.findFirst(WhileStmt.class).orElseThrow();
        assertThat(whileStmt.getContracts()).hasSize(1);
        var contract = whileStmt.getContracts().get(0);
        assertThat(contract.getType()).isEqualTo(ContractType.LOOP);
        assertThat(contract.getModifiers())
                .extracting(Modifier::getKeyword)
                .containsExactly(Modifier.DefaultKeyword.PUBLIC);
        assertThat(contract.getBehavior()).isPresent();
        assertThat(contract.getClauses()).hasSize(3);
    }

    /**
     * Without a {@code decreases} clause, the visibility modifier must still belong to the loop
     * contract rather than producing a separate contract.
     */
    @Test
    void issue210LoopContractWithVisibilityOnly() {
        var source = """
                class A {
                    void m(int n) {
                        /*@ loop_contract public normal_behavior
                          @ requires n >= 0;
                          @ ensures true;
                          @*/
                        while (n > 0) {
                            n--;
                        }
                    }
                }
                """;
        var cu = (CompilationUnit) parse(source);
        var whileStmt = cu.findFirst(WhileStmt.class).orElseThrow();
        assertThat(whileStmt.getContracts()).hasSize(1);
        var contract = whileStmt.getContracts().get(0);
        assertThat(contract.getType()).isEqualTo(ContractType.LOOP);
        assertThat(contract.getModifiers())
                .extracting(Modifier::getKeyword)
                .containsExactly(Modifier.DefaultKeyword.PUBLIC);
        assertThat(contract.getClauses()).hasSize(2);
    }
}
