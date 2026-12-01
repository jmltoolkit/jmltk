/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypeParseTest {
    private static final String SRC = """
            \\datatype List<A> {
              nil();
              cons(A head, List<A> tail);
              int length(List<A> xs) =
                \\match xs {
                  case nil()      => 0;
                  case cons(h, t) => 1 + length(t);
                };
              List<A> append(List<A> xs, List<A> ys);
              append(nil(), ys)       = ys;
              append(cons(h, t), ys) = cons(h, append(t, ys));
            };
            """;

    private static String normalize(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    @Test
    void parsesConstructorsFunctionsAndEquations() {
        var r = new JavaParser().parseJmlClassLevel(SRC);
        assertTrue(r.isSuccessful(), r.getProblems().toString());
        var dt = (JmlDatatypeDeclaration) r.getResult().get().getChildren().get(0);
        assertEquals(2, dt.getConstructors().size());
        assertEquals(2, dt.getFunctions().size());
        assertEquals(2, dt.getFunctions().get(1).getClauses().size());
        assertEquals(normalize(SRC), normalize(stripJmlMarkers(dt.toString())));
    }

    private static String stripJmlMarkers(String text) {
        return text.replace("//@ ", "").replace("/*@", "").replace("*/", "");
    }

    @Test
    void classWithDatatypeAndMatchRoundTripsThroughToString() {
        String src = """
                class T {
                  /*@ \\datatype List { nil(); cons(int head, List tail); }; @*/
                  //@ ensures \\match xs { case nil() => 0; case cons(h, t) => 1; } == 0;
                  void m(List xs) {}
                }""";
        var parser = new JavaParser(new com.github.javaparser.ParserConfiguration().setProcessJml(true));
        var cu = parser.parse(src).getResult().orElseThrow();
        String printed = cu.toString();
        assertTrue(printed.contains("\\datatype List"), printed);
        assertTrue(printed.contains("\\match xs"), printed);
        var reparsed = parser.parse(printed);
        assertTrue(reparsed.isSuccessful(), reparsed.getProblems().toString());
    }
}
