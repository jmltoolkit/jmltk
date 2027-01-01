/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.symbolsolver.resolution.AbstractResolutionTest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

public class Issue3940Test extends AbstractResolutionTest {

    @Test
    void selfReferentialGenericTypeShouldNotCauseStackOverflow() {
        JavaParserAdapter parser = JavaParserAdapter.of(createParserWithResolver(defaultTypeSolver()));

        CompilationUnit cu = parser.parse("package org.apache.logging.log4j.core.async;\n"
                + "\n"
                + "public class AsyncLoggerConfig {\n"
                + "    public static class RootLogger {\n"
                + "        public static class Builder<B extends Builder<B>> extends RootLogger.Builder<B> {\n"
                + "            @Override\n"
                + "            public AsyncLoggerConfig build() {\n"
                + "                return new AsyncLoggerConfig();\n"
                + "            }\n"
                + "        }\n"
                + "    }\n"
                + "}");

        for (MethodCallExpr methodCallExpr : cu.findAll(MethodCallExpr.class)) {
            assertDoesNotThrow(() -> methodCallExpr.resolve());
        }
    }
}
