/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import org.junit.jupiter.api.Test;

import static java.util.Optional.empty;
import static org.junit.jupiter.api.Assertions.assertEquals;

class MethodCallExprTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void replaceLambdaIssue1290() {
        MethodCallExpr methodCallExpr = parser.parseExpression("callSomeFun(r -> r instanceof SomeType)")
                .asMethodCallExpr();
        LambdaExpr lambdaExpr = methodCallExpr.getArgument(0).asLambdaExpr();
        MethodCallExpr lambdaWrapper = new MethodCallExpr("lambdaWrapper");
        lambdaExpr.replace(lambdaWrapper);

        assertEquals(2, methodCallExpr.getChildNodes().size());
        assertEquals(empty(), lambdaExpr.getParentNode());
    }
}
