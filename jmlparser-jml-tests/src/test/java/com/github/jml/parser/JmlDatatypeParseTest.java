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
        assertEquals(normalize(SRC), normalize(dt.toString()));
    }
}
