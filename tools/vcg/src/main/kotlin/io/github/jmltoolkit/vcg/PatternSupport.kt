/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.visitor.Visitable
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.RecordDeclaration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.CastExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.InstanceOfExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.NullLiteralExpr
import com.github.javaparser.ast.expr.PatternExpr
import com.github.javaparser.ast.expr.RecordPatternExpr
import com.github.javaparser.ast.expr.TypePatternExpr
import com.github.javaparser.ast.type.ReferenceType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.VarType
import com.github.javaparser.ast.visitor.ModifierVisitor

/**
 * Lowering helpers for Java pattern matching. A pattern is represented as
 * `scope instanceof Type` plus a list of bindings `name = <accessor>`; callers
 * prepend the bindings to the guarded branch and use [replaceNames] for
 * expression-level pattern scopes such as `x instanceof T v && v.f()`.
 */
internal object PatternSupport {
    data class Binding(
        val name: String,
        val type: Type,
        val value: Expression,
        val assumptions: List<Expression> = emptyList(),
    )

    /** The pattern of an `instanceof` expression, if present. */
    fun patternOf(node: Expression): PatternExpr? {
        val instanceOf = node as? InstanceOfExpr ?: return null
        return instanceOf.pattern.orElse(null)
    }

    /** A pattern-free `instanceof` condition for [pattern]. */
    fun condition(pattern: PatternExpr, scope: Expression): Expression =
        InstanceOfExpr(scope.clone(), typeOf(pattern).clone() as ReferenceType)

    fun nonNull(scope: Expression): Expression =
        BinaryExpr(scope.clone(), NullLiteralExpr(), BinaryExpr.Operator.NOT_EQUALS)

    fun bindings(pattern: PatternExpr, scope: Expression): List<Binding> =
        when (pattern) {
            is TypePatternExpr -> listOf(typeBinding(pattern, scope))
            is RecordPatternExpr -> recordBindings(pattern, scope)
            else -> emptyList()
        }

    /** Replaces pattern-bound names in a cloned expression with their access expressions. */
    fun replaceNames(expression: Expression, bindings: List<Binding>): Expression {
        if (bindings.isEmpty()) return expression.clone()
        return expression.clone().accept(nameReplacer(bindings), null) as Expression
    }

    fun replaceNamesInPlace(node: Node, bindings: List<Binding>) {
        if (bindings.isEmpty()) return
        node.accept(nameReplacer(bindings), null)
    }

    private fun nameReplacer(bindings: List<Binding>): ModifierVisitor<Void?> {
        val byName = bindings.associateBy { it.name }
        return object : ModifierVisitor<Void?>() {
            override fun visit(n: NameExpr, arg: Void?): Visitable? =
                byName[n.nameAsString]?.value?.clone() ?: super.visit(n, arg)
        }
    }

    fun typeOf(pattern: PatternExpr): Type =
        when (pattern) {
            is TypePatternExpr -> pattern.type

            is RecordPatternExpr -> pattern.type

            else -> throw UnsupportedFeatureException(
                "unsupported: ${pattern.javaClass.simpleName}",
                pattern.range.orElse(null)
            )
        }

    private fun typeBinding(pattern: TypePatternExpr, scope: Expression): Binding {
        val type = pattern.type
        val cast = CastExpr(type.clone(), scope.clone())
        return Binding(pattern.nameAsString, type.clone(), cast, listOf(nonNull(cast.clone())))
    }

    private fun recordBindings(
        pattern: RecordPatternExpr,
        scope: Expression,
    ): List<Binding> {
        val parameters = recordParameters(pattern.type)
        // The selector's declared type is usually a supertype (Object); reading a
        // component directly off it would make the field sort fall back to Int, so a
        // reference component cast would apply `cast` to an Int term. Cast the scope
        // to the record type first: the accessor's receiver then has the record's
        // static type and the field selector gets the component sort.
        val recordScope = CastExpr(pattern.type.clone(), scope.clone())
        val result = mutableListOf<Binding>()
        pattern.patternList.forEachIndexed { index, child ->
            val parameter = parameters?.getOrNull(index)
            val accessorName =
                parameter?.nameAsString
                    ?: (child as? TypePatternExpr)?.nameAsString
                    ?: throw UnsupportedFeatureException(
                        "unsupported: cannot resolve record component $index of ${pattern.type}",
                        child.range.orElse(null)
                    )
            val accessor = FieldAccessExpr(recordScope.clone(), accessorName)
            when (child) {
                is TypePatternExpr -> {
                    val declared =
                        if (child.type is VarType && parameter != null) parameter.type.clone() else child.type.clone()
                    result.add(
                        Binding(
                            child.nameAsString,
                            declared,
                            CastExpr(declared.clone(), accessor),
                            listOf(nonNull(scope.clone()))
                        )
                    )
                }

                is RecordPatternExpr -> result.addAll(recordBindings(child, accessor))

                else -> {}
            }
        }
        return result
    }

    private fun recordParameters(type: Type): NodeList<Parameter>? =
        runCatching {
            val declaration = type.resolve().asReferenceType().typeDeclaration.orElse(null)
            (declaration?.toAst()?.orElse(null) as? RecordDeclaration)?.parameters
        }.getOrNull()

    fun isPattern(node: Node): Boolean = node is TypePatternExpr || node is RecordPatternExpr
}
