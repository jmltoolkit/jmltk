/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.ast.DataKey
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.stmt.JmlGhostStmt
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ForEachStmt
import com.github.javaparser.ast.stmt.TryStmt
import com.github.javaparser.ast.type.PrimitiveType
import io.github.jmltoolkit.utils.Helper

/**
 * Introduces a JML ghost counter `\count` for every enhanced `for` loop, initialized to `0`
 * before the loop and incremented after each loop body execution (in a `finally` block so
 * `continue` also increments it).
 *
 * A loop `for (int x : xs) { use(x); }` becomes a block declaring
 * `//@ ghost int \count = 0;` followed by the loop whose body is wrapped in
 * `try { ... } finally { \count++; }`.
 *
 * @author Alexander Weigl
 * @version 1 (08.02.22)
 */
class AddForeachCountVariable : Transformer {
    override fun apply(a: Node): Node =
        Helper.findAndApply(ForEachStmt::class.java, a) { forEachStmt: ForEachStmt ->
            if (forEachStmt.containsData(TRANSFORMED_KEY)) {
                forEachStmt
            } else {
                addCountVariableInForeach(forEachStmt)
            }
        }

    companion object {
        /** Name of the JML ghost counter variable introduced for each loop. */
        const val VARIABLE_NAME_COUNT: String = "\\count"
        private val TRANSFORMED_KEY: DataKey<Boolean> = object : DataKey<Boolean>() {}

        /**
         * Builds the replacement block for [forEachStmt] without mutating or self-replacing it.
         *
         * The returned block contains a cloned loop marked as already transformed, so repeated
         * traversal does not wrap it again. `\count` starts at `0` and increments in a `finally`
         * block after the body, which preserves the JML loop-counter convention for `continue`.
         */
        fun addCountVariableInForeach(forEachStmt: ForEachStmt): BlockStmt {
            val wrapped = forEachStmt.clone()
            wrapped.setData(TRANSFORMED_KEY, true)

            val stmt = BlockStmt()
            val declarator = VariableDeclarator(
                PrimitiveType.intType(),
                VARIABLE_NAME_COUNT,
                IntegerLiteralExpr("0")
            )
            val vdecl = VariableDeclarationExpr(declarator)
            val decl = JmlGhostStmt(NodeList(), ExpressionStmt(vdecl))
            stmt.addStatement(decl)

            val loopBody = wrapped.body
            val tryBody = if (loopBody.isBlockStmt) {
                loopBody.asBlockStmt().clone()
            } else {
                BlockStmt(NodeList(loopBody.clone()))
            }
            val increment = ExpressionStmt(
                UnaryExpr(NameExpr(VARIABLE_NAME_COUNT), UnaryExpr.Operator.PREFIX_INCREMENT)
            )
            val tryStmt = TryStmt(tryBody, NodeList(), BlockStmt(NodeList(increment)))
            wrapped.body = BlockStmt(NodeList(tryStmt))
            stmt.addStatement(wrapped)
            return stmt
        }
    }
}
