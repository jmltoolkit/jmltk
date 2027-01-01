/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer;

import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.UnaryExpr;

/**
 * Keeps a prefix sign from merging with the leading sign of its operand.
 */
final class UnaryOperatorSeparation {

    private UnaryOperatorSeparation() {}

    static boolean isRequired(UnaryExpr expression) {
        UnaryExpr.Operator operator = expression.getOperator();
        if (operator != UnaryExpr.Operator.PLUS && operator != UnaryExpr.Operator.MINUS) {
            return false;
        }
        Expression operand = expression.getExpression();
        String leadingText;
        if (operand.isUnaryExpr() && operand.asUnaryExpr().isPrefix()) {
            leadingText = operand.asUnaryExpr().getOperator().asString();
        } else if (operand.isIntegerLiteralExpr()) {
            leadingText = operand.asIntegerLiteralExpr().getValue();
        } else if (operand.isLongLiteralExpr()) {
            leadingText = operand.asLongLiteralExpr().getValue();
        } else if (operand.isDoubleLiteralExpr()) {
            leadingText = operand.asDoubleLiteralExpr().getValue();
        } else {
            return false;
        }
        return leadingText.startsWith(operator.asString());
    }
}
