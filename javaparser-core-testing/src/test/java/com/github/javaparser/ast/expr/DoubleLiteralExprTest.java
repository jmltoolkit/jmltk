/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DoubleLiteralExprTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void test1() {
        float x = 0x0.00_00_02p-126f;
        DoubleLiteralExpr e = parser.parseExpression("0x0.00_00_02p-126f");
        Assertions.assertEquals(x, e.asDouble());
    }

    @Test
    void test2() {
        double x = 0x0.000_000_000_000_1p-1_022;
        DoubleLiteralExpr e = parser.parseExpression("0x0.000_000_000_000_1p-1_022");
        Assertions.assertEquals(x, e.asDouble());
    }

    @Test
    void test3() {
        double a = 0x1.p+1;
        DoubleLiteralExpr e = parser.parseExpression("0x1.p+1");
        Assertions.assertEquals(a, e.asDouble());
    }

    @Test
    void test4() {
        double a = 0x.0p0;
        DoubleLiteralExpr e = parser.parseExpression("0x.0p0");
        Assertions.assertEquals(a, e.asDouble());
    }

    @Test
    void test5() {
        double x = 0x0_0.0_0p-1_0;
        DoubleLiteralExpr e = parser.parseExpression("0x0_0.0_0p-1_0");
        Assertions.assertEquals(x, e.asDouble());
    }

    @Test
    void nonFiniteDoubleRejected() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DoubleLiteralExpr(Double.NaN));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DoubleLiteralExpr(Double.POSITIVE_INFINITY));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DoubleLiteralExpr(Double.NEGATIVE_INFINITY));

        DoubleLiteralExpr expr = new DoubleLiteralExpr(1.0);
        Assertions.assertThrows(IllegalArgumentException.class, () -> expr.setDouble(Double.NaN));
        Assertions.assertThrows(IllegalArgumentException.class, () -> expr.setDouble(Double.POSITIVE_INFINITY));
        Assertions.assertThrows(IllegalArgumentException.class, () -> expr.setDouble(Double.NEGATIVE_INFINITY));
    }

    @Test
    void setDoublePreservesSuffix() {
        DoubleLiteralExpr floatExpr = (DoubleLiteralExpr) parser.parseExpression("1.0f");
        floatExpr.setDouble(2.5);
        Assertions.assertEquals("2.5f", floatExpr.getValue());
        Assertions.assertEquals(2.5, floatExpr.asDouble());

        DoubleLiteralExpr floatUpperExpr = (DoubleLiteralExpr) parser.parseExpression("1.0F");
        floatUpperExpr.setDouble(2.5);
        Assertions.assertEquals("2.5F", floatUpperExpr.getValue());

        DoubleLiteralExpr doubleLowerExpr = (DoubleLiteralExpr) parser.parseExpression("1.0d");
        doubleLowerExpr.setDouble(2.5);
        Assertions.assertEquals("2.5d", doubleLowerExpr.getValue());

        DoubleLiteralExpr doubleUpperExpr = (DoubleLiteralExpr) parser.parseExpression("1.0D");
        doubleUpperExpr.setDouble(2.5);
        Assertions.assertEquals("2.5D", doubleUpperExpr.getValue());

        DoubleLiteralExpr plainExpr = (DoubleLiteralExpr) parser.parseExpression("1.0");
        plainExpr.setDouble(2.5);
        Assertions.assertEquals("2.5", plainExpr.getValue());
    }
}
