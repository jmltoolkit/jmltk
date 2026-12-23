/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Jmlish
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.resolution.types.ResolvedArrayType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType.*
import com.github.javaparser.resolution.types.ResolvedType
import kotlin.jvm.optionals.getOrNull

/**
 * @author Alexander Weigl
 * @version 1 (02.07.22)
 */
object JMLUtils {
    const val GENERATED_COMBINED: String = "_generated_combined_"

    // Returns true iff the node is in side a JML context
    tailrec fun Node?.isInJML(): Boolean = when (this) {
            null -> false
            is Jmlish -> true
            else -> parentNode.getOrNull()?.isInJML() ?: false
        }

    /* */
    inline fun <reified T> Node.findTopMostAncestorConsecutive(): T? = treeIterator(Node.TreeTraversal.PARENTS).asSequence()
            .takeWhile { it is T }
            .lastOrNull() as T?

    inline fun <reified T> Node.findTopMostAncestor(): T? = treeIterator(Node.TreeTraversal.PARENTS).asSequence().lastOrNull { it is T } as T?

    /**
     * Expands a chained comparison such as `0 <= x < n` into a conjunction of pairwise comparisons
     * (`0 <= x && x < n`). The returned tree is detached: its parent is unset, and the original expression keeps
     * its own parent and child-list membership. A single operand is returned as a clone.
     *
     * @throws IllegalArgumentException if [n] has no expressions or fewer operators than `expressions.size - 1`.
     */
    fun unroll(n: JmlMultiCompareExpr): Expression {
        require(n.expressions.isNotEmpty()) { "JmlMultiCompareExpr has no expressions" }
        require(n.operators.size >= n.expressions.size - 1) {
            "JmlMultiCompareExpr has ${n.expressions.size} expressions but only ${n.operators.size} operators"
        }
        if (n.expressions.size == 1) return n.expressions[0].clone()

        var e: Expression? = null
        for (i in 0 until n.expressions.size - 1) {
            val cmp = BinaryExpr(
                n.expressions[i].clone(),
                n.expressions[i + 1].clone(),
                n.operators[i]
            )
            e = if (e == null) cmp else BinaryExpr(e, cmp, BinaryExpr.Operator.AND)
        }
        return e!!
    }

    fun unroll(old: NodeList<JmlContract>) {
        if (old.isEmpty()) return
        val target: ArrayList<JmlContract> = ArrayList<JmlContract>(128)
        for (c in old) {
            target.addAll(unroll(c))
        }
        old.clear()
        old.addAll(target)
    }

    private fun unroll(c: JmlContract): List<JmlContract> {
        if (c.subContracts.isEmpty()) return listOf<JmlContract>(c)
        val seq = c.subContracts.stream()
            .flatMap { e -> unroll(e).stream() }
            .toList()
        for (sub in seq) {
            for (clause in c.clauses) {
                sub.clauses.add(clause.clone())
            }
        }
        return seq
    }

    @Suppress("unused")
    fun createJointContract(m: NodeList<JmlContract>): JmlContract {
        val find = m.stream()
            .filter { name ->
                name.name.map { simpleName -> simpleName.asString().equals(GENERATED_COMBINED) }
                    .orElse(false)
            }.findFirst()
        if (find.isPresent) return find.get()

        unroll(m)

        val contract = JmlContract()
        contract.setName(SimpleName(GENERATED_COMBINED))
        // TODO weigl combine all requires, ensures ... clauses
        m.add(contract)
        return contract
    }

    /**
     * Converts a resolved type into an AST [Type], preserving scoped names, generic type arguments and arrays.
     *
     * Example:
     * ```kotlin
     * val type = JMLUtils.resolvedType2Type(resolvedJavaUtilListOfString)
     * // type.toString() == "java.util.List<java.lang.String>"
     * ```
     *
     * @throws IllegalArgumentException for type variables, wildcards and other kinds that have no Java AST type
     * representation.
     */
    fun resolvedType2Type(type: ResolvedType): Type {
        if (type.isPrimitive) {
            val rType = type.asPrimitive()!!
            return PrimitiveType(
                when (rType) {
                    BYTE -> PrimitiveType.Primitive.BYTE
                    SHORT -> PrimitiveType.Primitive.SHORT
                    CHAR -> PrimitiveType.Primitive.CHAR
                    INT -> PrimitiveType.Primitive.INT
                    LONG -> PrimitiveType.Primitive.LONG
                    BOOLEAN -> PrimitiveType.Primitive.BOOLEAN
                    FLOAT -> PrimitiveType.Primitive.FLOAT
                    DOUBLE -> PrimitiveType.Primitive.DOUBLE
                }
            )
        }

        if (type.isArray) {
            val aType: ResolvedArrayType = type.asArrayType()
            return ArrayType(resolvedType2Type(aType.componentType))
        }

        if (type.isReferenceType) {
            val rType = type.asReferenceType()
            val astType = StaticJavaParser.parseClassOrInterfaceType(rType.qualifiedName)
            val typeArguments = rType.typeParametersValues()
            if (typeArguments.isNotEmpty()) {
                astType.setTypeArguments(NodeList(typeArguments.map { resolvedType2Type(it) }))
            }
            return astType
        }

        throw IllegalArgumentException("Unsupported type: ${type.describe()}")
    }
}
