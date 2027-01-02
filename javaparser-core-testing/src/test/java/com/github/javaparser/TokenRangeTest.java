/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TokenRangeTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void toStringWorks() {
        CompilationUnit cu = parser.parse("class X {\n\tX(){\n// hello\n}\n}");
        assertEquals(
                "X(){\n// hello\n}",
                cu.getClassByName("X")
                        .get()
                        .getDefaultConstructor()
                        .get()
                        .getTokenRange()
                        .get()
                        .toString());
    }

    @Test
    void renumberRangesWorks() {
        CompilationUnit cu = parser.parse("class X {\n\tX(){\n// hello\n}\n}");

        assertEquals(
                "1,1-5/6,1-1/7,1-1/8,1-1/9,1-1/10,1-1/1,2-1/2,2-1/3,2-1/4,2-1/5,2-1/6,2-1/1,3-8/9,3-1/1,4-1/2,4-1/1,5-1/1,5-1/",
                makeRangesString(cu));

        TokenRange tokenRange = cu.getTokenRange().get();
        tokenRange.getBegin().insertAfter(new JavaToken(1, "feif"));
        tokenRange
                .getBegin()
                .getNextToken()
                .get()
                .getNextToken()
                .get()
                .insert(new JavaToken(JavaToken.Kind.WINDOWS_EOL.getKind(), "\r\n"));
        cu.recalculatePositions();

        assertEquals(
                "1,1-5/6,1-4/10,1-2/1,2-1/2,2-1/3,2-1/4,2-1/5,2-1/1,3-1/2,3-1/3,3-1/4,3-1/5,3-1/6,3-1/1,4-8/9,4-1/1,5-1/2,5-1/1,6-1/2,6-1/",
                makeRangesString(cu));
    }

    /**
     * Make a compact String for comparing token range positions.
     */
    private String makeRangesString(Node node) {
        Optional<JavaToken> token = node.getTokenRange().map(TokenRange::getBegin);
        StringBuilder result = new StringBuilder();
        while (token.isPresent()) {
            token = token.flatMap(t -> {
                result.append(t.getRange()
                        .map(r -> r.begin.column + "," + r.begin.line + "-" + (r.end.column - r.begin.column + 1) + "/")
                        .orElse("?"));
                return t.getNextToken();
            });
        }
        return result.toString();
    }
}
