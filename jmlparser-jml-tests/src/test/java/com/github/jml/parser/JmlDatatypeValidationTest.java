/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Problem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypeValidationTest {
    private static List<Problem> problems(String src) {
        return new JavaParser(new ParserConfiguration().setProcessJml(true))
                .parse(src)
                .getProblems();
    }

    @Test
    void rejectsNonExhaustiveMatch() {
        var ps = problems("""
                        class T {
                          /*@ \\datatype B { t(); f(); }; @*/
                          //@ requires b != t();
                          //@ ensures \\result == \\match b { case t() => 1; };
                          int m(B b) { return 0; }
                        }""");
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("exhaustive")));
    }

    @Test
    void acceptsWildcardArm() {
        var ps = problems("""
                        class T {
                          /*@ \\datatype B { t(); f(); }; @*/
                          //@ ensures \\result == \\match b { case t() => 1; case _ => 2; };
                          int m(B b) { return 0; }
                        }""");
        assertTrue(ps.stream().noneMatch(p -> p.getMessage().contains("exhaustive")));
    }

    @Test
    void rejectsDuplicateConstructorAndWrongEquationName() {
        var ps = problems("""
                        class T {
                          /*@ \\datatype B { t(); t(); }; @*/
                          /*@ \\datatype C { c(); int g(C x); h(c()) = 1; }; @*/
                          void m() {}
                        }""");
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("duplicate constructor")));
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("equation")));
    }

    @Test
    void rejectsIncompleteEquationsWithoutDefault() {
        var ps = problems("""
                        class T {
                          /*@ \\datatype B { t(); f(); int g(B x); g(t()) = 1; }; @*/
                          void m() {}
                        }""");
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("incomplete")));
    }
}
