/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.DataKey
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.visitor.Visitable
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.RecordDeclaration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.CastExpr
import com.github.javaparser.ast.expr.ComponentPatternExpr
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
import com.github.javaparser.resolution.types.ResolvedType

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

    /** Attaches a synthesized expression to [anchor]'s parent chain so symbol
     *  resolution through the compilation unit keeps working for clones. */
    private fun attachRoot(expr: Expression, anchor: Expression): Expression {
        expr.setParentNode(anchor.parentNode.orElse(anchor))
        return expr
    }

    /** A pattern-free match condition for [pattern]. A record pattern extends the
     *  `instanceof RecordType` test with one condition per reference component
     *  (see [componentConditions]); primitive components need no test. The cast
     *  identity keeps the component accessors (read off a cast scope) aliased to
     *  field reads on the uncast scope, e.g. in a contract's `box.value`. */
    fun condition(pattern: PatternExpr, scope: Expression): Expression {
        val base = attachRoot(
            InstanceOfExpr(scope.clone(), typedType(typeOf(pattern))),
            scope
        )
        if (pattern !is RecordPatternExpr) return base
        var result: Expression = attachRoot(
            BinaryExpr(base, castIdentity(pattern.type, scope), BinaryExpr.Operator.AND),
            scope
        )
        for (component in componentConditions(pattern, scope)) {
            result = attachRoot(BinaryExpr(result, component, BinaryExpr.Operator.AND), scope)
        }
        return result
    }

    fun nonNull(scope: Expression): Expression =
        attachRoot(
            BinaryExpr(scope.clone(), NullLiteralExpr(), BinaryExpr.Operator.NOT_EQUALS),
            scope
        )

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
        // Synthesized binding cast: the surrounding `instanceof` pattern already
        // guarantees the type, so it must not emit a user-facing cast-check.
        val cast = typedCast(type, scope)
        return Binding(pattern.nameAsString, typedTypeClone(type), cast, listOf(nonNull(cast.clone())))
    }

    private fun recordBindings(
        pattern: RecordPatternExpr,
        scope: Expression,
    ): List<Binding> {
        val parameters = recordParameters(pattern.type)
        validateComponents(pattern, parameters)
        val result = mutableListOf<Binding>()
        pattern.patternList.forEachIndexed { index, child ->
            val accessorName = accessorName(pattern, index, child, parameters)
            when (child) {
                is TypePatternExpr -> {
                    val declared = componentType(child, parameters?.getOrNull(index))
                    result.add(
                        Binding(
                            child.nameAsString,
                            declared,
                            // Synthesized binding cast; the component condition already
                            // checks the type, so it must not emit a cast-check.
                            typedCast(declared, accessor(pattern.type, scope, accessorName)),
                            // A reference component that matched its type pattern is
                            // non-null; a primitive component cannot be null and needs
                            // no assumption.
                            if (declared.isReferenceType) {
                                listOf(nonNull(accessor(pattern.type, scope, accessorName)))
                            } else {
                                emptyList()
                            }
                        )
                    )
                }

                is RecordPatternExpr -> result.addAll(recordBindings(child, accessor(pattern.type, scope, accessorName)))

                else -> {}
            }
        }
        return result
    }

    /**
     * Match conditions for the components of [pattern]: a reference-typed type
     * component requires `accessor instanceof ComponentType` (a type pattern does
     * not match `null`), a nested record component recurses and must itself be
     * non-null, and primitive components need no condition.
     */
    private fun componentConditions(pattern: RecordPatternExpr, scope: Expression): List<Expression> {
        val parameters = recordParameters(pattern.type)
        validateComponents(pattern, parameters)
        val conditions = mutableListOf<Expression>()
        pattern.patternList.forEachIndexed { index, child ->
            val accessorName = accessorName(pattern, index, child, parameters)
            when (child) {
                is TypePatternExpr -> {
                    val declared = componentType(child, parameters?.getOrNull(index))
                    if (declared.isReferenceType) {
                        val acc = accessor(pattern.type, scope, accessorName)
                        conditions.add(nonNull(acc))
                        conditions.add(
                            attachRoot(
                                InstanceOfExpr(
                                    accessor(pattern.type, scope, accessorName),
                                    typedType(declared)
                                ),
                                scope
                            )
                        )
                    }
                }

                is RecordPatternExpr -> {
                    conditions.add(nonNull(accessor(pattern.type, scope, accessorName)))
                    conditions.add(condition(child, accessor(pattern.type, scope, accessorName)))
                }

                else -> {}
            }
        }
        return conditions
    }

    /** Rejects a record pattern whose component count or nesting does not match the
     *  resolved record declaration instead of silently reading the wrong component. */
    private fun validateComponents(pattern: RecordPatternExpr, parameters: NodeList<Parameter>?) {
        if (parameters == null) return
        if (pattern.patternList.size != parameters.size) {
            throw UnsupportedFeatureException(
                "unsupported: record pattern ${pattern.type} has ${pattern.patternList.size} " +
                    "components, but the record declares ${parameters.size}",
                pattern.range.orElse(null)
            )
        }
        for ((index, child) in pattern.patternList.withIndex()) {
            val parameter = parameters[index]
            if (child is TypePatternExpr && child.type !is VarType) {
                val resolved = try {
                    child.type.resolve()
                } catch (e: Exception) {
                    null
                }
                if (resolved != null) {
                    val paramResolved = try {
                        parameter.type.resolve()
                    } catch (e: Exception) {
                        null
                    }
                    if (paramResolved != null && !paramResolved.isAssignableBy(resolved)) {
                        throw UnsupportedFeatureException(
                            "unsupported: record pattern component $index of ${pattern.type} has " +
                                "incompatible type ${child.type} (record component is ${parameter.type})",
                            child.range.orElse(null)
                        )
                    }
                }
            }
        }
    }

    private fun accessorName(
        pattern: RecordPatternExpr,
        index: Int,
        child: ComponentPatternExpr,
        parameters: NodeList<Parameter>?,
    ): String =
        parameters?.getOrNull(index)?.nameAsString
            ?: (child as? TypePatternExpr)?.nameAsString
            ?: throw UnsupportedFeatureException(
                "unsupported: cannot resolve record component $index of ${pattern.type}",
                child.range.orElse(null)
            )

    /** The declared type of a type-pattern component; `var` takes the record
     *  component's declared type. */
    private fun componentType(child: TypePatternExpr, parameter: Parameter?): Type =
        if (child.type is VarType && parameter != null) typedTypeClone(parameter.type) else typedTypeClone(child.type)

    /**
     * Reads a record component off a scope cast to the record type. The selector's
     * declared type is usually a supertype (Object); reading the component directly
     * off it would make the field sort fall back to Int, so a reference component
     * cast would apply `cast` to an Int term. Cast the scope to the record type
     * first: the accessor's receiver then has the record's static type and the field
     * selector gets the component sort.
     */
    private fun accessor(recordType: Type, scope: Expression, name: String): Expression =
        attachRoot(FieldAccessExpr(typedCast(recordType, scope), name), scope)

    /** `(T) scope == scope`: a successful reference cast is the value itself. The
     *  component accessors read through `(T) scope`, so this keeps their heap
     *  reads (and non-null facts) equal to the uncast field reads in contracts. */
    private fun castIdentity(type: Type, scope: Expression): Expression =
        attachRoot(
            BinaryExpr(typedCast(type, scope), scope.clone(), BinaryExpr.Operator.EQUALS),
            scope
        )

    /** A reference-type clone carrying the resolved type hint for detached pattern
     *  nodes (so the sort constant and cast agree with the user's declared types). */
    private fun typedType(type: Type): ReferenceType = typedTypeClone(type) as ReferenceType

    private fun typedTypeClone(type: Type): Type {
        val copy = type.clone()
        runCatching { type.resolve() }.getOrNull()?.let { copy.setData(RESOLVED_TYPE, it) }
        return copy
    }

    /** A cast whose type node carries the resolved record type. Synthesized record
     *  accessors can be detached from the compilation unit (e.g. contract-level
     *  match conditions and branch assumptions), so [Type.resolve] no longer works
     *  when the translator sees the cast; the hint keeps the field selector typed. */
    private fun typedCast(type: Type, scope: Expression): CastExpr {
        val copy = type.clone()
        runCatching { type.resolve() }.getOrNull()?.let { copy.setData(RESOLVED_TYPE, it) }
        return CastExpr(copy, scope.clone()).apply {
            setData(SYNTHETIC_PATTERN_CAST, true)
            setParentNode(scope.parentNode.orElse(scope))
        }
    }

    /** The resolved type attached by [typedCast], if any. */
    internal fun resolvedCastType(type: Type): ResolvedType? =
        if (type.containsData(RESOLVED_TYPE)) type.getData(RESOLVED_TYPE) else null

    /** A cast synthesized for record-component access. It is only evaluated under
     *  the pattern's `instanceof` component conditions, so it must not produce a
     *  user-facing cast-check obligation. */
    internal fun isSyntheticPatternCast(cast: CastExpr): Boolean = cast.containsData(SYNTHETIC_PATTERN_CAST)

    private val RESOLVED_TYPE = object : DataKey<ResolvedType>() {}
    private val SYNTHETIC_PATTERN_CAST = object : DataKey<Boolean>() {}

    private fun recordParameters(type: Type): NodeList<Parameter>? =
        runCatching {
            val declaration = type.resolve().asReferenceType().typeDeclaration.orElse(null)
            (declaration?.toAst()?.orElse(null) as? RecordDeclaration)?.parameters
        }.getOrNull()

    fun isPattern(node: Node): Boolean = node is TypePatternExpr || node is RecordPatternExpr
}
