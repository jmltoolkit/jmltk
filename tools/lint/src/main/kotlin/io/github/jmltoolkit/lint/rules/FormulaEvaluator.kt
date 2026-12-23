/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint.rules

import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.jml.expr.JmlLabelExpr
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import java.math.BigInteger

/**
 * Abstract values of the boolean lattice used for the simple abstract interpretation.
 */
enum class BoolAbsValue {
    VALID,
    INVALID,
    UNKNOWN;

    fun negate(): BoolAbsValue = when (this) {
        VALID -> INVALID
        INVALID -> VALID
        UNKNOWN -> UNKNOWN
    }

    companion object {
        fun of(b: Boolean): BoolAbsValue = if (b) VALID else INVALID
    }
}

/**
 * A simple abstract interpreter for boolean JML expressions.
 *
 * Everything that cannot be decided soundly evaluates to [BoolAbsValue.UNKNOWN].
 */
class FormulaEvaluator {
    tailrec fun eval(expr: Expression): BoolAbsValue = when (expr) {
        is BooleanLiteralExpr -> BoolAbsValue.of(expr.value)

        is EnclosedExpr -> eval(expr.inner)

        is CastExpr -> {
            // a cast to a boolean-ish type does not change the truth value
            val t = expr.type.asString()
            if (t.equals("boolean", ignoreCase = true) || t == "java.lang.Boolean") {
                eval(expr.expression)
            } else {
                BoolAbsValue.UNKNOWN
            }
        }

        is JmlLabelExpr -> eval(expr.expression)

        is UnaryExpr -> evalUnary(expr)

        is BinaryExpr -> evalBinary(expr)

        is ConditionalExpr -> evalConditional(expr)

        // `null instanceof T` is always false
        is InstanceOfExpr ->
            if (expr.expression.isNullLiteralExpr) BoolAbsValue.INVALID else BoolAbsValue.UNKNOWN

        else -> BoolAbsValue.UNKNOWN
    }

    private fun evalUnary(expr: UnaryExpr): BoolAbsValue =
        when (expr.operator) {
            UnaryExpr.Operator.LOGICAL_COMPLEMENT -> eval(expr.expression).negate()
            else -> BoolAbsValue.UNKNOWN
        }

    /**
     * Ternary expression: if the condition is decided, follow that branch;
     * otherwise the value is the join of both branches, i.e. only VALID/INVALID
     * if both branches agree.
     */
    private fun evalConditional(expr: ConditionalExpr): BoolAbsValue {
        val c = eval(expr.condition)
        val t = eval(expr.thenExpr)
        val e = eval(expr.elseExpr)

        return when (c) {
            BoolAbsValue.VALID -> t

            BoolAbsValue.INVALID -> e

            BoolAbsValue.UNKNOWN -> {
                if (t == e) t else BoolAbsValue.UNKNOWN
            }
        }
    }

    private fun evalBinary(expr: BinaryExpr): BoolAbsValue {
        val (left, right) = expr
        return when (expr.operator) {
            BinaryExpr.Operator.AND -> {
                val l = eval(left)
                val r = eval(right)
                if (l == BoolAbsValue.INVALID || r == BoolAbsValue.INVALID) {
                    BoolAbsValue.INVALID
                } else if (l == BoolAbsValue.VALID && r == BoolAbsValue.VALID) {
                    BoolAbsValue.VALID
                } // x && !x  is always false
                else if (isComplement(left, right) || isComplement(right, left)) {
                    BoolAbsValue.INVALID
                } else {
                    BoolAbsValue.UNKNOWN
                }
            }

            BinaryExpr.Operator.OR -> {
                val l = eval(left)
                val r = eval(right)
                if (l == BoolAbsValue.VALID || r == BoolAbsValue.VALID) {
                    BoolAbsValue.VALID
                } else if (l == BoolAbsValue.INVALID && r == BoolAbsValue.INVALID) {
                    BoolAbsValue.INVALID
                } // x || !x  is always true
                else if (isComplement(left, right) || isComplement(right, left)) {
                    BoolAbsValue.VALID
                } else {
                    BoolAbsValue.UNKNOWN
                }
            }

            BinaryExpr.Operator.XOR -> {
                val l = eval(left)
                val r = eval(right)
                if (l == BoolAbsValue.UNKNOWN || r == BoolAbsValue.UNKNOWN) {
                    BoolAbsValue.UNKNOWN
                } else {
                    BoolAbsValue.of(l != r)
                }
            }

            BinaryExpr.Operator.EQUALS, BinaryExpr.Operator.NOT_EQUALS -> {
                val cmp = compareLiterals(left, right)
                if (cmp != null) {
                    return BoolAbsValue.of(cmp.test(expr.operator))
                }
                return if (expr.operator == BinaryExpr.Operator.EQUALS &&
                    isSyntacticallyEqual(left, right) &&
                    isDefinitelyNonFloating(left)
                ) {
                    BoolAbsValue.VALID
                } else {
                    BoolAbsValue.UNKNOWN
                }
            }

            BinaryExpr.Operator.LESS, BinaryExpr.Operator.GREATER,
            BinaryExpr.Operator.LESS_EQUALS, BinaryExpr.Operator.GREATER_EQUALS -> {
                val cmp = compareLiterals(left, right) ?: return BoolAbsValue.UNKNOWN
                BoolAbsValue.of(cmp.test(expr.operator))
            }

            else -> BoolAbsValue.UNKNOWN
        }
    }

    /** Returns true iff `b` is the syntactic negation `!(a)`. */
    private fun isComplement(a: Expression, b: Expression): Boolean =
        b is UnaryExpr &&
            b.operator == UnaryExpr.Operator.LOGICAL_COMPLEMENT &&
            isSyntacticallyEqual(a, b.expression)

    /** Syntactic equality of names, used for `x && !x` / `x || !x`. */
    private fun isSyntacticallyEqual(a: Expression, b: Expression): Boolean =
        a is NameExpr && b is NameExpr &&
            a.nameAsString == b.nameAsString

    /**
     * Whether `x == x` is known to be true for this name. This only holds if
     * the name's type is known not to be floating-point, because `NaN == NaN`
     * is false in Java. When the type cannot be resolved or is floating-point,
     * equality remains undecided.
     */
    private fun isDefinitelyNonFloating(expr: Expression): Boolean {
        if (expr !is NameExpr) return false
        return try {
            val resolved = expr.symbolResolver.resolveDeclaration(expr, ResolvedValueDeclaration::class.java)
            val type = resolved.type
            when {
                type.isPrimitive -> {
                    val primitive = type.asPrimitive()
                    primitive != ResolvedPrimitiveType.FLOAT && primitive != ResolvedPrimitiveType.DOUBLE
                }

                type.isReferenceType -> {
                    val qualifiedName = type.asReferenceType().qualifiedName
                    qualifiedName != "java.lang.Float" && qualifiedName != "java.lang.Double"
                }

                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    /** A typed literal value following Java's numeric promotion rules. */
    private sealed interface LiteralValue
    private data class StringLiteralValue(val value: String) : LiteralValue
    private data class IntegralLiteralValue(val value: BigInteger) : LiteralValue
    private data class FloatLiteralValue(val value: Float) : LiteralValue
    private data class DoubleLiteralValue(val value: Double) : LiteralValue

    /** Evaluated comparison supporting the exact Java operator semantics. */
    private interface LiteralComparison {
        fun test(operator: BinaryExpr.Operator): Boolean
    }

    private class OrderedComparison(private val cmp: Int) : LiteralComparison {
        override fun test(operator: BinaryExpr.Operator): Boolean = when (operator) {
            BinaryExpr.Operator.EQUALS -> cmp == 0
            BinaryExpr.Operator.NOT_EQUALS -> cmp != 0
            BinaryExpr.Operator.LESS -> cmp < 0
            BinaryExpr.Operator.GREATER -> cmp > 0
            BinaryExpr.Operator.LESS_EQUALS -> cmp <= 0
            BinaryExpr.Operator.GREATER_EQUALS -> cmp >= 0
            else -> false
        }
    }

    private class FloatComparison(private val left: Float, private val right: Float) : LiteralComparison {
        override fun test(operator: BinaryExpr.Operator): Boolean = when (operator) {
            BinaryExpr.Operator.EQUALS -> left == right
            BinaryExpr.Operator.NOT_EQUALS -> left != right
            BinaryExpr.Operator.LESS -> left < right
            BinaryExpr.Operator.GREATER -> left > right
            BinaryExpr.Operator.LESS_EQUALS -> left <= right
            BinaryExpr.Operator.GREATER_EQUALS -> left >= right
            else -> false
        }
    }

    private class DoubleComparison(private val left: Double, private val right: Double) : LiteralComparison {
        override fun test(operator: BinaryExpr.Operator): Boolean = when (operator) {
            BinaryExpr.Operator.EQUALS -> left == right
            BinaryExpr.Operator.NOT_EQUALS -> left != right
            BinaryExpr.Operator.LESS -> left < right
            BinaryExpr.Operator.GREATER -> left > right
            BinaryExpr.Operator.LESS_EQUALS -> left <= right
            BinaryExpr.Operator.GREATER_EQUALS -> left >= right
            else -> false
        }
    }

    /**
     * Compares two primitive literals using Java's binary numeric promotion.
     * Returns `null` if either side is not a comparable literal.
     */
    private fun compareLiterals(a: Expression, b: Expression): LiteralComparison? {
        val left = literalValue(a) ?: return null
        val right = literalValue(b) ?: return null
        return when {
            left is StringLiteralValue && right is StringLiteralValue ->
                OrderedComparison(left.value.compareTo(right.value))

            left is StringLiteralValue || right is StringLiteralValue -> null

            left is DoubleLiteralValue || right is DoubleLiteralValue ->
                DoubleComparison(toDouble(left), toDouble(right))

            left is FloatLiteralValue || right is FloatLiteralValue ->
                FloatComparison(toFloat(left), toFloat(right))

            else -> OrderedComparison(
                (left as IntegralLiteralValue).value.compareTo((right as IntegralLiteralValue).value)
            )
        }
    }

    private fun toFloat(value: LiteralValue): Float = when (value) {
        is FloatLiteralValue -> value.value
        is DoubleLiteralValue -> value.value.toFloat()
        is IntegralLiteralValue -> value.value.toFloat()
        is StringLiteralValue -> error("not numeric")
    }

    private fun toDouble(value: LiteralValue): Double = when (value) {
        is FloatLiteralValue -> value.value.toDouble()
        is DoubleLiteralValue -> value.value
        is IntegralLiteralValue -> value.value.toDouble()
        is StringLiteralValue -> error("not numeric")
    }

    private fun toBigInteger(value: Number): BigInteger = when (value) {
        is BigInteger -> value
        is Int -> BigInteger.valueOf(value.toLong())
        is Long -> BigInteger.valueOf(value)
        else -> BigInteger.valueOf(value.toLong())
    }

    private fun literalValue(expr: Expression): LiteralValue? = when (expr) {
        is IntegerLiteralExpr -> IntegralLiteralValue(toBigInteger(expr.asNumber()))

        is LongLiteralExpr -> IntegralLiteralValue(toBigInteger(expr.asNumber()))

        is DoubleLiteralExpr -> {
            val text = expr.value.replace("_", "").trim()
            if (text.endsWith("f", ignoreCase = true)) {
                FloatLiteralValue(java.lang.Float.parseFloat(text))
            } else {
                DoubleLiteralValue(java.lang.Double.parseDouble(text))
            }
        }

        is CharLiteralExpr -> IntegralLiteralValue(BigInteger.valueOf(expr.asChar().code.toLong()))

        is StringLiteralExpr -> StringLiteralValue(expr.asString())

        is UnaryExpr -> {
            val inner = literalValue(expr.expression) ?: return null
            when (expr.operator) {
                UnaryExpr.Operator.MINUS -> when (inner) {
                    is IntegralLiteralValue -> IntegralLiteralValue(inner.value.negate())
                    is FloatLiteralValue -> FloatLiteralValue(-inner.value)
                    is DoubleLiteralValue -> DoubleLiteralValue(-inner.value)
                    is StringLiteralValue -> null
                }

                UnaryExpr.Operator.PLUS -> inner

                else -> null
            }
        }

        else -> null
    }
}

operator fun BinaryExpr.component1() = left()
operator fun BinaryExpr.component2() = right()
operator fun BinaryExpr.component3() = operator()
