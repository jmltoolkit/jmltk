/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.ast.Jmlish
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ForStmt
import com.github.javaparser.utils.Pair
import java.util.*

/**
 * Transformation of JML expressions into equivalent Java code.
 *
 * @author Alexander Weigl
 * @version 1 (04.10.22)
 */
object Jml2JavaFacade {
    fun translate(expression: Expression?): Pair<BlockStmt, Expression?> {
        if (expression == null) {
            throw IllegalArgumentException("Expression must not be null")
        }
        val context = TranslationContext()
        val j2jt = Jml2JavaTranslator(context)
        val e = j2jt.accept(expression, context.output)
        return Pair(context.output, e)
    }

    fun embeddLoopInvariant(stmt: ForStmt?): BlockStmt? = null

    fun containsJmlExpression(expression: Expression?): Boolean {
        if (expression == null) {
            throw IllegalArgumentException("Expression must not be null")
        }
        val search = Stack<Node>()
        search.add(expression)

        while (!search.isEmpty()) {
            val e = search.pop()
            if (e is Jmlish) {
                return true
            }

            if (e is BinaryExpr) {
                if (e.operator == BinaryExpr.Operator.IMPLICATION) return true
                if (e.operator == BinaryExpr.Operator.RIMPLICATION) return true
                if (e.operator == BinaryExpr.Operator.EQUIVALENCE) return true
                if (e.operator == BinaryExpr.Operator.SUB_LOCK) return true
                if (e.operator == BinaryExpr.Operator.SUB_LOCKE) return true
                if (e.operator == BinaryExpr.Operator.SUBTYPE) return true
                if (e.operator == BinaryExpr.Operator.RANGE) return true
            }

            for (childNode in e.childNodes) {
                search.add(childNode)
            }
        }
        return false
    }
}
