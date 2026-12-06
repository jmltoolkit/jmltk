/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypePlacementTest {
    private JavaParser parser() {
        return new JavaParser(new ParserConfiguration().setProcessJml(true));
    }

    @Test
    void attachesToFollowingType() {
        String src = """
                /*@ \\datatype List { nil(); cons(int head, List tail); }; @*/
                class Foo { /*@ ensures true; @*/ void m() {} }
                """;
        var cu = parser().parse(src).getResult().orElseThrow();
        var foo = cu.getType(0);
        assertTrue(foo.getMembers().stream().anyMatch(JmlDatatypeDeclaration.class::isInstance));
    }

    @Test
    void reportsBlockWithoutFollowingType() {
        String src = "/*@ \\datatype List { nil(); }; @*/";
        var r = parser().parse(src);
        assertTrue(r.getProblems().stream().anyMatch(p -> p.getMessage().contains("datatype")));
    }
}
