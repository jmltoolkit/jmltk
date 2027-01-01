/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.validator;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TreeVisitorValidatorTest {

    /**
     * A deeply nested expression (such as a long string concatenation) used to make {@link TreeVisitorValidator}
     * recurse once per tree level, overflowing the call stack and causing a {@link StackOverflowError}. See <a
     * href="https://github.com/javaparser/javaparser/issues/4439">issue 4439</a>.
     */
    @Test
    void deeplyNestedTreeIsVisitedWithoutStackOverflow() {
        int depth = 100_000;

        // Build "a" + "a" + "a" + ... which nests BinaryExpr nodes `depth` levels deep.
        Expression expression = new StringLiteralExpr("a");
        for (int i = 0; i < depth; i++) {
            expression = new BinaryExpr(expression, new StringLiteralExpr("a"), BinaryExpr.Operator.PLUS);
        }

        AtomicInteger visited = new AtomicInteger();
        TreeVisitorValidator validator = new TreeVisitorValidator((node, reporter) -> visited.incrementAndGet());

        Expression deepExpression = expression;
        assertDoesNotThrow(() -> validator.accept(deepExpression, new ProblemReporter(problem -> {})));
        assertEquals(2 * depth + 1, visited.get());
    }

    /**
     * Tests that the TreeVisitorValidator visits nodes pre-order traversal: the default order of any visitor.
     */
    @Test
    void visitorFollowsPreOrderTraversal() {
        // Create a small tree: (("a" + "b") + "c")
        // Structure:
        //      +
        //     / \
        //    +   "c"
        //   / \
        // "a" "b"
        StringLiteralExpr a = new StringLiteralExpr("a");
        StringLiteralExpr b = new StringLiteralExpr("b");
        BinaryExpr ab = new BinaryExpr(a, b, BinaryExpr.Operator.PLUS);
        StringLiteralExpr c = new StringLiteralExpr("c");
        BinaryExpr abc = new BinaryExpr(ab, c, BinaryExpr.Operator.PLUS);

        List<Node> visitedNodes = new ArrayList<>();
        TreeVisitorValidator validator = new TreeVisitorValidator((node, reporter) -> visitedNodes.add(node));
        validator.accept(abc, new ProblemReporter(problem -> {}));

        // Pre-order expectation: parent, left child, right child.
        assertEquals(Arrays.asList(abc, ab, a, b, c), visitedNodes);
    }
}
