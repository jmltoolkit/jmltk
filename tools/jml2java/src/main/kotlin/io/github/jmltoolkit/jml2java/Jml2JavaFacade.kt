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
import com.github.javaparser.utils.Pair
import java.util.ArrayDeque

/**
 * Entry points for translating JML expressions into equivalent Java statements and expressions.
 *
 * **Statement-placement contract:** [translate] returns a prelude [BlockStmt] and a non-null
 * result expression. The prelude is a statement container, not a nested lexical scope: splice its
 * statements into the caller's method/block immediately before evaluating the result expression in
 * that same scope (for example, `enclosing.statements.addAll(prelude.statements)` followed by
 * using the result in the next statement). Wrapping the prelude in an extra `{ ... }` block would
 * hide the generated locals from the result expression. Generated identifiers are unique within
 * each translation and avoid identifiers occurring in the input; the input AST is not mutated and
 * returned nodes are detached from it.
 *
 * Example:
 * ```kotlin
 * val translated = Jml2JavaFacade.translate(expression)
 * targetBlock.statements.addAll(translated.a.statements)
 * targetBlock.addAndGetStatement(returnStmt(translated.b))
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (04.10.22)
 */
object Jml2JavaFacade {
    /**
     * Translates [expression] into Java statements and a Java expression.
     *
     * The returned block holds all statements that must execute before the returned expression is
     * evaluated (see the class-level statement-placement contract). The operation either succeeds
     * completely or throws [UnsupportedJmlException] without mutating any caller-owned AST.
     *
     * @param expression the JML/Java expression to translate; must not be `null`
     * @return the prelude block and the translated expression, both non-null
     * @throws IllegalArgumentException if [expression] is `null`
     * @throws UnsupportedJmlException if the expression contains an unsupported JML construct
     */
    fun translate(expression: Expression?): Pair<BlockStmt, Expression> {
        if (expression == null) {
            throw IllegalArgumentException("Expression must not be null")
        }
        val context = TranslationContext()
        val j2jt = Jml2JavaTranslator(context)
        val e = j2jt.accept(expression, context.output)
        return Pair(context.output, e)
    }

    /**
     * Returns whether [expression] contains a JML-specific node or operator anywhere below it,
     * including expressions nested in non-expression intermediate nodes such as array dimensions.
     *
     * Example:
     * ```kotlin
     * containsJmlExpression(StaticJavaParser.parseJmlExpression("a ==> b")) // true
     * containsJmlExpression(StaticJavaParser.parseExpression("a && b"))    // false
     * ```
     *
     * @param expression the expression to inspect; must not be `null`
     * @throws IllegalArgumentException if [expression] is `null`
     */
    fun containsJmlExpression(expression: Expression?): Boolean {
        if (expression == null) {
            throw IllegalArgumentException("Expression must not be null")
        }
        val search = ArrayDeque<Node>()
        search.add(expression)

        while (!search.isEmpty()) {
            val e = search.removeLast()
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
