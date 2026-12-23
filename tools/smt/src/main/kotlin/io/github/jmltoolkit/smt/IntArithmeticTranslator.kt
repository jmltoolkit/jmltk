/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.LongLiteralExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 * Arithmetic translator for the UNBOUNDED mode: Java integer values are encoded
 * as mathematical SMT `Int`s, floating-point values stay IEEE-754 SMT reals.
 *
 * Explicit Java casts still implement the JLS narrowing/wrapping semantics
 * (JLS 5.1.3), e.g. `(byte) 300 == 44`; the result carries the declared
 * primitive Java type so later promotions and increments know the width.
 *
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
class IntArithmeticTranslator(smtLog: SmtQuery) : BitVectorArithmeticTranslator(smtLog) {
    private val term: SmtTermFactory = SmtTermFactory

    /**
     * Java unary numeric promotion of [accept]: `long` stays `long`, while
     * byte/short/char promote to `int` (JLS 5.6.1). All numeric values share the
     * mathematical `Int` sort in UNBOUNDED mode, so only the Java type metadata
     * carries the distinction (needed e.g. for `(int) -longVar` wrapping).
     */
    private fun promotedUnaryJavaType(accept: SExpr): ResolvedPrimitiveType =
        if ((accept.javaType as? ResolvedPrimitiveType) == ResolvedPrimitiveType.LONG) {
            ResolvedPrimitiveType.LONG
        } else {
            ResolvedPrimitiveType.INT
        }

    override fun unary(operator: UnaryExpr.Operator, accept: SExpr): SExpr {
        if (term.isFp(accept.smtType)) return super.unary(operator, accept)
        return when (operator) {
            // `-x` in UNBOUNDED mode is `0 - x` for the mathematical integers.
            UnaryExpr.Operator.MINUS ->
                term.retype(
                    term.subtract(term.makeInt("0"), accept),
                    promotedUnaryJavaType(accept),
                    SmtType.INT
                )

            // Unary plus promotes byte/short/char to int; values already share the
            // mathematical `Int` sort, so only the Java type metadata changes.
            UnaryExpr.Operator.PLUS ->
                term.retype(accept, promotedUnaryJavaType(accept), SmtType.INT)

            UnaryExpr.Operator.PREFIX_INCREMENT, UnaryExpr.Operator.PREFIX_DECREMENT -> {
                val updated = if (operator == UnaryExpr.Operator.PREFIX_INCREMENT) {
                    term.add(accept, term.makeInt("1"))
                } else {
                    term.subtract(accept, term.makeInt("1"))
                }
                val declared = accept.javaType as? ResolvedPrimitiveType
                if (declared != null && declared != ResolvedPrimitiveType.BOOLEAN) {
                    cast(updated, declared)
                } else {
                    term.retype(updated, ResolvedPrimitiveType.INT, SmtType.INT)
                }
            }

            // The value of a postfix expression is the variable's old value.
            UnaryExpr.Operator.POSTFIX_INCREMENT, UnaryExpr.Operator.POSTFIX_DECREMENT -> accept

            UnaryExpr.Operator.LOGICAL_COMPLEMENT -> term.not(accept)

            // `~x == -x - 1` in two's complement arithmetic.
            UnaryExpr.Operator.BITWISE_COMPLEMENT ->
                term.retype(
                    term.subtract(term.makeInt("0"), term.add(accept, term.makeInt("1"))),
                    promotedUnaryJavaType(accept),
                    SmtType.INT
                )
        }
    }

    private fun intLiteral(text: String, javaType: ResolvedPrimitiveType): SExpr =
        // Route through SmtTermFactory so negative literals use standard SMT-LIB
        // `(- n)` syntax (validated there) instead of raw `-n` atoms.
        term.retype(term.makeInt(text), javaType, SmtType.INT)

    override fun makeChar(n: CharLiteralExpr): SExpr =
        intLiteral(n.asChar().code.toString(), ResolvedPrimitiveType.CHAR)

    override fun makeLong(n: LongLiteralExpr): SExpr =
        // `value` keeps the `L`/`l` suffix; longLiteralValue strips it and
        // resolves the radix (see the sibling BitVectorArithmeticTranslator)
        intLiteral(longLiteralValue(n).toString(), ResolvedPrimitiveType.LONG)

    override fun makeInt(n: IntegerLiteralExpr): SExpr =
        // `value` keeps radix prefixes and `_` separators; parse it into an exact
        // decimal value (also covering out-of-int-range decimal literals such as
        // 2147483648 in JML math expressions).
        intLiteral(integerLiteralValue(n).toString(), ResolvedPrimitiveType.INT)

    override fun makeInt(i: BigInteger): SExpr = intLiteral(i.toString(), ResolvedPrimitiveType.INT)

    override fun makeLong(i: BigInteger): SExpr = intLiteral(i.toString(), ResolvedPrimitiveType.LONG)

    override fun makeIntVar(): SExpr {
        val name = smtLog.freshName("__RAND_")
        smtLog.declareConst(name, SmtType.INT)
        return term.variable(SmtType.INT, ResolvedPrimitiveType.INT, name)
    }

    override fun getPrimitiveType(rType: ResolvedPrimitiveType) = when (rType) {
        ResolvedPrimitiveType.BOOLEAN -> SmtType.BOOL

        // IEEE-754 stays FP in the mathematical-integer mode: modelling float/double
        // as REAL (the old mapping) silently proved false identities such as
        // `0.1 + 0.2 == 0.3`.
        ResolvedPrimitiveType.FLOAT -> SmtType.FP32

        ResolvedPrimitiveType.DOUBLE -> SmtType.FP64

        else -> SmtType.INT
    }

    /**
     * Explicit Java cast in UNBOUNDED mode. Narrowing to byte/short/char/int
     * wraps to the target's bit width and signedness (JLS 5.1.3), while widening
     * integer casts keep the mathematical value; FP conversions use the same
     * saturation as BOUNDED mode.
     */
    override fun cast(value: SExpr, target: ResolvedPrimitiveType): SExpr {
        val targetSort = getType(target)
        if (term.isFp(value.smtType)) {
            if (target == ResolvedPrimitiveType.FLOAT || target == ResolvedPrimitiveType.DOUBLE) {
                return term.retype(convert(value, targetSort, explicit = true), target, targetSort)
            }
            val width = if (target == ResolvedPrimitiveType.LONG) 64 else 32
            val saturated = fpToInteger(value, width)
            val result = when (target) {
                ResolvedPrimitiveType.BYTE -> wrapSigned(saturated, 8)
                ResolvedPrimitiveType.SHORT -> wrapSigned(saturated, 16)
                ResolvedPrimitiveType.CHAR -> wrapUnsigned(saturated, 16)
                ResolvedPrimitiveType.INT -> wrapSigned(saturated, 32)
                ResolvedPrimitiveType.LONG -> saturated
                else -> saturated
            }
            return term.retype(result, target, SmtType.INT)
        }
        if (target == ResolvedPrimitiveType.FLOAT || target == ResolvedPrimitiveType.DOUBLE) {
            return term.retype(intToFp(value, targetSort), target, targetSort)
        }
        if (target == ResolvedPrimitiveType.BOOLEAN) {
            return term.retype(value, target, SmtType.BOOL)
        }
        val sourceType = value.javaType as? ResolvedPrimitiveType
        val result = when (target) {
            ResolvedPrimitiveType.BYTE -> wrapSigned(value, 8)

            ResolvedPrimitiveType.SHORT -> wrapSigned(value, 16)

            ResolvedPrimitiveType.CHAR -> wrapUnsigned(value, 16)

            ResolvedPrimitiveType.INT ->
                if (sourceType == ResolvedPrimitiveType.LONG) wrapSigned(value, 32) else value

            ResolvedPrimitiveType.LONG -> value
        }
        return term.retype(result, target, SmtType.INT)
    }

    /** `(mod x 2^bits)` adjusted to the signed range `[-2^(bits-1), 2^(bits-1)-1]`. */
    private fun wrapSigned(value: SExpr, bits: Int): SExpr {
        val modulus = term.intValue(BigInteger.ONE.shiftLeft(bits))
        val remainder = term.imodulo(value, modulus)
        val half = term.intValue(BigInteger.ONE.shiftLeft(bits - 1))
        return term.ite(
            term.igreaterOrEquals(remainder, half),
            term.subtract(remainder, modulus),
            remainder
        )
    }

    /** `(mod x 2^bits)` in the unsigned range `[0, 2^bits - 1]` (used for `char`). */
    private fun wrapUnsigned(value: SExpr, bits: Int): SExpr =
        term.imodulo(value, term.intValue(BigInteger.ONE.shiftLeft(bits)))

    /** Integer → FP: the mathematical integer converts exactly (`to_fp` from `Real`). */
    override fun intToFp(value: SExpr, target: SmtType): SExpr =
        if (value.smtType == SmtType.INT) {
            term.fpFromReal(target, term.intToReal(value))
        } else {
            super.intToFp(value, target)
        }

    /**
     * FP → integer with Java saturation (JLS 5.1.3) in the `Int` encoding: `NaN`
     * maps to `0`, out-of-range values saturate, everything else truncates toward
     * zero (`to_int` truncates).
     */
    override fun fpToInteger(value: SExpr, width: Int): SExpr {
        require(width == 32 || width == 64) { "unsupported FP -> integer width $width" }
        val zero = term.intValue(BigInteger.ZERO)
        val max = term.intValue(BigInteger.ONE.shiftLeft(width - 1).subtract(BigInteger.ONE))
        val min = term.intValue(BigInteger.ONE.shiftLeft(width - 1).negate())
        return term.ite(
            term.fpIsNaN(value), zero,
            term.ite(
                term.fpGreaterOrEquals(value, fpPowerOfTwo(value, width - 1, false)), max,
                term.ite(term.fpLessThan(value, fpPowerOfTwo(value, width - 1, true)), min, term.fpToInt(value))
            )
        )
    }

    override fun arrayLength(obj: SExpr): SExpr {
        val arraySort = obj.smtType
        val name = lengthFunctionName("int\$length", arraySort, SmtType.INT, SmtType.INT)
        if (arraySort != null) smtLog.declareFun(name, listOf(arraySort), SmtType.INT)
        return term.list(ResolvedPrimitiveType.INT, SmtType.INT, term.symbol(name), obj)
    }
}
