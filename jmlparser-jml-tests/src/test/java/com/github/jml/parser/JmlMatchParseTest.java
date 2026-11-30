/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.jml.expr.JmlMatchExpr;
import com.github.javaparser.printer.ConcreteSyntaxModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JmlMatchParseTest {
    @Test
    void parsesConstructorsBindersAndWildcard() {
        String src = "\\match xs { case nil() => 0; case cons(h, _) => 1 + length(h); }";
        var expr = StaticJavaParser.parseJmlExpression(src);
        assertInstanceOf(JmlMatchExpr.class, expr);
        var m = expr.asJmlMatchExpr();
        assertEquals(2, m.getArms().size());
        assertEquals(
                "nil", m.getArms().get(0).getPattern().asJmlConstructorPattern().getNameAsString());
        assertTrue(m.getArms()
                .get(1)
                .getPattern()
                .asJmlConstructorPattern()
                .getArguments()
                .get(1)
                .isJmlWildcardPattern());
        assertEquals(src, ConcreteSyntaxModel.genericPrettyPrint(m));
    }
}
