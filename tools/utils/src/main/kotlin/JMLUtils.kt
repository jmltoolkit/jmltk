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
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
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
    // Returns true iff the node is in side a JML context
    tailrec fun Node?.isInJML(): Boolean = when (this) {
            null -> false
            is Jmlish -> true
            else -> parentNode.getOrNull()?.isInJML() ?: false
        }

    /**
     * Returns the highest node of type [T] reachable by walking up consecutive parents of type [T], including this
     * node itself. A bare node that is itself a [T] and whose parent is not a [T] therefore returns itself, which is
     * the intended range expression for a bare JML clause expression such as `requires size;`.
     *
     * Example:
     * ```kotlin
     * val name = StaticJavaParser.parseExpression("size")
     * name.findTopMostAncestorConsecutive<Expression>() // name itself when its parent is a clause
     * ```
     */
    inline fun <reified T> Node.findTopMostAncestorConsecutive(): T? = sequenceOf<Node>(this)
            .plus(treeIterator(Node.TreeTraversal.PARENTS).asSequence())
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

    /**
     * Flattens nested JML contracts in place, replacing the contents of [old] with detached clones of the leaves.
     *
     * Flattening is otherwise pure: the input contracts and clauses are not modified. A contract without
     * sub-contracts becomes a clone of itself. A parent contract with sub-contracts contributes clones of its clauses
     * to every flattened leaf, appended after the leaf's own clauses (and after clauses inherited from inner parents),
     * in source order. Parent metadata (a behaviour keyword other than none, a name, modifiers or JML tags) would be
     * lost silently, so such a parent is rejected with [IllegalArgumentException].
     *
     * Example:
     * ```kotlin
     * // requires x > 0; {| ensures \result > 0; |}
     * JMLUtils.unroll(callable.contracts)
     * // callable.contracts now holds one leaf with clauses [ensures \result > 0, requires x > 0]
     * ```
     */
    fun unroll(old: NodeList<JmlContract>) {
        if (old.isEmpty()) return
        val target = flattenContracts(old)
        old.clear()
        old.addAll(target)
    }

    /**
     * Returns a flattened clone of every contract in [contracts] without mutating the inputs.
     *
     * Clauses of a nested parent contract are appended after the leaf clauses (inner-to-outer order). Parent
     * metadata that would be lost is rejected with [IllegalArgumentException]. See [unroll] for the in-place variant.
     */
    fun flattenContracts(contracts: List<JmlContract>): List<JmlContract> = contracts.flatMap { flattenContract(it) }

    private fun flattenContract(c: JmlContract): List<JmlContract> {
        if (c.subContracts.isEmpty()) return listOf(c.clone())
        validateFlattenableParent(c)
        val leaves = c.subContracts.flatMap { flattenContract(it) }
        for (leaf in leaves) {
            for (clause in c.clauses) {
                leaf.clauses.add(clause.clone())
            }
        }
        return leaves
    }

    private fun validateFlattenableParent(c: JmlContract) {
        val metadata = ArrayList<String>()
        val behavior = c.behavior.orElse(null)
        if (behavior != null && behavior.value != JmlBehaviorKeyword.NONE) {
            metadata.add("behavior `${behavior.value.jmlSymbol()}`")
        }
        c.name.ifPresent { metadata.add("name `${it.asString()}`") }
        if (c.modifiers.isNotEmpty()) metadata.add("modifiers")
        if (c.jmlTags.isNotEmpty()) metadata.add("jml tags")
        if (metadata.isNotEmpty()) {
            throw IllegalArgumentException(
                "Cannot flatten nested contract without losing parent metadata: ${metadata.joinToString(", ")}"
            )
        }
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
