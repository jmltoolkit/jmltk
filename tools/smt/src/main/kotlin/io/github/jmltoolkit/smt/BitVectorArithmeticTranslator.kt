/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.expr.BinaryExpr.Operator.*
import com.github.javaparser.ast.expr.UnaryExpr.Operator.*
import com.github.javaparser.resolution.types.ResolvedArrayType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType.*
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 * @author Alexander Weigl
 * @version 1 (01.07.22)
 */
open class BitVectorArithmeticTranslator(val smtLog: SmtQuery) : ArithmeticTranslator {
    override fun binary(operator: BinaryExpr.Operator, left: SExpr, right: SExpr): SExpr {
        // Java binary numeric promotion (JLS 5.6.2) / unary promotion for shifts
        // (JLS 5.6.1): byte/short/char operands are widened to int (long wins)
        // *before* the operation, so `bv8 + bv32` and `bvadd` on BV8 — which would
        // wrap where Java cannot — are impossible. float/double operands promote to
        // the FP sort (double wins over float, float wins over the integers).
        // Equality/boolean/array operands are not bit-vectors and pass through
        // unchanged.
        var (l, r) = promote(operator, left, right)
        // Shifts (JLS 15.19) mask the distance to the low log2(width) bits of the
        // (promoted) left operand — `x << 33` is `x << 1`. SMT-LIB's bvshl/bvshr/
        // bvashr instead zero/sign-fill for distances >= the width, so the mask must
        // be applied explicitly to keep the model Java-faithful.
        if (operator in SHIFT_OPS) {
            val w = (l.smtType as? SmtType.BitVec)?.width
            if (w != null && w > 1) {
                r = term.band(r, term.makeBitvector(w, (w - 1).toLong()))
            }
        }
        // Java `==`/`!=` on float/double is IEEE equality (`fp.eq`), not SMT-LIB's
        // bitwise `=`: NaN compares unequal to itself and +0.0 equals -0.0.
        val fp = term.isFp(l.smtType) && term.isFp(r.smtType)
        return when (operator) {
            IMPLICATION -> term.impl(l, r)
            SUBTYPE -> error("")
            RANGE -> error("")
            SUB_LOCK -> error("")
            SUB_LOCKE -> error("")
            RIMPLICATION -> term.impl(r, l)
            EQUIVALENCE -> term.equiv(l, r)
            ANTIVALENCE -> term.not(term.equiv(l, r))
            OR -> term.or(l, r)
            AND -> term.and(l, r)
            BINARY_OR -> term.bor(l, r)
            BINARY_AND -> term.band(l, r)
            XOR -> term.xor(l, r)
            EQUALS -> if (fp) term.fpEquals(l, r) else term.equality(l, r)
            NOT_EQUALS -> if (fp) term.not(term.fpEquals(l, r)) else term.not(term.equality(l, r))
            LESS -> term.lessThan(l, r)
            GREATER -> term.greaterThan(l, r)
            LESS_EQUALS -> term.lessOrEquals(l, r, true)
            GREATER_EQUALS -> term.greaterOrEquals(l, r, true)
            LEFT_SHIFT -> term.shiftLeft(l, r)
            SIGNED_RIGHT_SHIFT -> term.shiftRight(l, r, true)
            UNSIGNED_RIGHT_SHIFT -> term.shiftRight(l, r, false)
            BinaryExpr.Operator.PLUS -> term.add(l, r)
            BinaryExpr.Operator.MINUS -> term.subtract(l, r)
            MULTIPLY -> term.multiply(l, r)
            DIVIDE -> term.divide(l, r, true)
            REMAINDER -> term.modulo(l, r, true)
        }
    }

    override fun promote(operator: BinaryExpr.Operator, left: SExpr, right: SExpr): Pair<SExpr, SExpr> {
        // JLS 5.6.2: if either operand is floating point, both promote to the FP sort
        // (`double` wins over `float`); the integer operand converts with the IEEE
        // rounding of JLS 5.1.2.
        if (term.isFp(left.smtType) || term.isFp(right.smtType)) {
            val target =
                if (left.smtType === SmtType.FP64 || right.smtType === SmtType.FP64) SmtType.FP64 else SmtType.FP32
            return promoteToFp(left, target) to promoteToFp(right, target)
        }
        val lw = (left.smtType as? SmtType.BitVec)?.width ?: return left to right
        val rw = (right.smtType as? SmtType.BitVec)?.width ?: return left to right
        // Shifts (JLS 15.19): only the *left* operand is unary-promoted (int or
        // long); the distance is widened to the same width so the bit-vector shift
        // stays well-sorted (Z3's bvshl/bvashr/bvshr require equal sorts). This is
        // exactly SMT-LIB's masking of the shift amount.
        if (operator in SHIFT_OPS) {
            val w = if (lw >= 64) 64 else 32
            val promoted = widenTo(left, w)
            return promoted to widenTo(right, w)
        }
        // binary numeric promotion: long wins over int/narrow; otherwise int.
        val w = if (lw >= 64 || rw >= 64) 64 else 32
        return widenTo(left, w) to widenTo(right, w)
    }

    /** Converts one promoted operand of a floating-point operation to [target]. */
    private fun promoteToFp(x: SExpr, target: SmtType): SExpr =
        when {
            x.smtType === target -> x
            term.isFp(x.smtType) -> term.fpFromFp(target, x)
            x.smtType == null -> x
            else -> intToFp(x, target)
        }

    override fun makeChar(n: CharLiteralExpr): SExpr {
        // `asChar()` evaluates escapes properly — `n.value[0]` would yield the
        // backslash of a '\uFFFF' literal.
        val v = term.makeBitvector(16, n.asChar().code.toLong())
        // carry the char-ness: `char` values are unsigned, so their widening to
        // int must zero-extend (`\uFFFF` is 65535, not -1).
        v.javaType = ResolvedPrimitiveType.CHAR
        return v
    }

    override fun unary(operator: UnaryExpr.Operator, accept: SExpr): SExpr {
        val fp = term.isFp(accept.smtType)
        val operand = when (operator) {
            // JLS 15.15.1/15.15.2/15.15.4: unary plus/minus and the pre-increment/
            // decrement in expression position promote byte/short/char to int. A
            // float/double operand keeps its FP sort.
            UnaryExpr.Operator.MINUS, PREFIX_INCREMENT, PREFIX_DECREMENT ->
                if (fp) accept else widenTo(accept, 32)

            else -> accept
        }
        return when (operator) {
            UnaryExpr.Operator.PLUS, POSTFIX_INCREMENT, POSTFIX_DECREMENT -> operand

            UnaryExpr.Operator.MINUS -> if (fp) term.fpNegate(operand) else term.negate(operand)

            PREFIX_INCREMENT ->
                if (fp) {
                    term.fpAdd(operand, term.fpOne(operand.smtType!!))
                } else {
                    term.add(operand, term.makeBitvector(widthOf(operand, 32), 1))
                }

            PREFIX_DECREMENT ->
                if (fp) {
                    term.fpSubtract(operand, term.fpOne(operand.smtType!!))
                } else {
                    term.subtract(operand, term.makeBitvector(widthOf(operand, 32), 1))
                }

            LOGICAL_COMPLEMENT -> term.not(operand)

            BITWISE_COMPLEMENT -> term.not(operand)
        }
    }

    /** Widens [x] to [w] bits (no-op when already wide enough): `char` zero-extends
     *  because it is unsigned; byte/short and everything else sign-extend
     *  (JLS 5.1.2 / 5.6.2). */
    private fun widenTo(x: SExpr, w: Int): SExpr {
        val width = (x.smtType as? SmtType.BitVec)?.width ?: return x
        if (width >= w) return x
        val isChar = (x.javaType as? ResolvedPrimitiveType) === ResolvedPrimitiveType.CHAR
        return if (isChar) term.zeroExtend(x, w) else term.signExtend(x, w)
    }

    private fun widthOf(x: SExpr, fallback: Int): Int =
        (x.smtType as? SmtType.BitVec)?.width ?: fallback

    override fun makeLong(n: LongLiteralExpr): SExpr =
        // `value` keeps the `L`/`l` suffix (and any radix prefix); parse it as a
        // BigInteger with JLS 3.10.1 radix/typing rules
        term.makeBitvector(64, longLiteralValue(n))

    /** JLS 3.10.1 `long` literal → value: strips `_`, the `L`/`l` suffix and
     *  resolves the radix (decimal/hex/octal/binary); always yields the exact
     *  BigInteger (works for values ≥ 2^63, unlike `asLong()`). */
    protected fun longLiteralValue(n: LongLiteralExpr): BigInteger {
        var text = n.value.replace("_", "")
        if (text.endsWith('L') || text.endsWith('l')) text = text.dropLast(1)
        val (radix, digits) = when {
            text.startsWith("0x", ignoreCase = true) -> 16 to text.substring(2)
            text.startsWith("0b", ignoreCase = true) -> 2 to text.substring(2)
            text.length > 1 && text.startsWith("0") -> 8 to text.substring(1)
            else -> 10 to text
        }
        return BigInteger(digits, radix)
    }

    override fun makeInt(n: IntegerLiteralExpr) = term.makeBitvector(32, integerLiteralValue(n))

    /**
     * JLS 3.10.1 `int` literal → exact value: strips `_` and resolves the radix
     * (decimal/hex/octal/binary). Unlike `asInt()`/`asNumber()` this also accepts
     * decimal values at/above 2^31 such as `2147483648` that appear in JML math
     * expressions, and keeps hex/octal/binary values as their bit-pattern
     * magnitude (matching `longLiteralValue` for `long`).
     */
    protected fun integerLiteralValue(n: IntegerLiteralExpr): BigInteger {
        val text = n.value.replace("_", "")
        val (radix, digits) = when {
            text.startsWith("0x", ignoreCase = true) -> 16 to text.substring(2)
            text.startsWith("0b", ignoreCase = true) -> 2 to text.substring(2)
            text.length > 1 && text.startsWith("0") -> 8 to text.substring(1)
            else -> 10 to text
        }
        return BigInteger(digits, radix)
    }

    override fun makeInt(i: BigInteger) = term.makeBitvector(32, i)

    override fun makeIntVar(): SExpr {
        val name = smtLog.freshName("__RAND_")
        smtLog.declareConst(name, SmtType.BV32)
        return term.symbol(name)
    }

    override fun getVariable(jmlBoundVariable: VariableDeclarator): SExpr {
        val rType = jmlBoundVariable.type.resolve()
        return term.list(null, SmtType.BOOL, jmlBoundVariable.nameAsString, term.type(getType(rType)))
    }

    override fun makeBoolean(value: Boolean) = term.makeBoolean(value)

    override fun getType(asPrimitive: ResolvedType): SmtType {
        if (asPrimitive.isPrimitive) {
            val rType: ResolvedPrimitiveType = asPrimitive.asPrimitive()
            return getPrimitiveType(rType)
        }

        if (asPrimitive.isArray) {
            val aType: ResolvedArrayType = asPrimitive.asArrayType()
            val cType: SmtType = getType(aType.componentType)
            val intType: SmtType = getType(INT)
            return SmtType.Array(intType, cType)
        }

        if (asPrimitive.isReferenceType) {
            return SmtType.JAVA_OBJECT
        }

        throw RuntimeException("Unsupported type")
    }

    override fun arrayLength(obj: SExpr): SExpr {
        val arraySort = obj.smtType
        val name = lengthFunctionName("bv\$length", arraySort, SmtType.BV32, SmtType.BV32)
        if (arraySort != null) smtLog.declareFun(name, listOf(arraySort), SmtType.BV32)
        return term.list(INT, SmtType.BV32, term.symbol(name), obj)
    }

    protected fun lengthFunctionName(
        base: String,
        arraySort: SmtType?,
        indexSort: SmtType,
        canonicalElementSort: SmtType
    ): String {
        val array = arraySort as? SmtType.Array ?: return base
        if (array.from == indexSort && array.to == canonicalElementSort) return base
        val tag = arraySort.toString().replace(Regex("[^A-Za-z0-9_]"), "_")
        return "${base}_$tag"
    }

    override fun makeInt(i: Long): SExpr = makeInt(BigInteger.valueOf(i))

    override fun makeLong(i: BigInteger): SExpr = term.makeBitvector(64, i)

    override fun convert(value: SExpr, target: SmtType, explicit: Boolean): SExpr {
        val src = value.smtType ?: return value
        if (src === target) return value
        if (target is SmtType.BitVec) {
            if (term.isFp(src)) {
                // Java FP -> integer: saturate/NaN at the int (32) or long (64) width,
                // then keep the low bits for a narrower target.
                val sat = fpToInteger(value, if (target.width >= 32) target.width else 32)
                return if (target.width < 32) term.extractLow(sat, target.width) else sat
            }
            val sw = (src as? SmtType.BitVec)?.width ?: return value
            return if (sw > target.width) term.extractLow(value, target.width) else widenTo(value, target.width)
        }
        if (term.isFp(target)) {
            return when {
                term.isFp(src) -> term.fpFromFp(target, value)
                src === SmtType.INT || src is SmtType.BitVec -> intToFp(value, target)
                else -> value
            }
        }
        if (target === SmtType.INT && term.isFp(src)) return fpToInteger(value, 32)
        return value
    }

    /**
     * Explicit Java cast (JLS 5.1.2/5.1.3) to the primitive [target]. The cast is
     * the only legal narrowing; for FP → integer it saturates to the *declared*
     * integer width (so `(int)` and `(long)` differ even in UNBOUNDED mode, where
     * both share the `Int` sort).
     */
    override fun cast(value: SExpr, target: ResolvedPrimitiveType): SExpr {
        val targetSort = getType(target)
        if (term.isFp(value.smtType)) {
            if (target == FLOAT || target == DOUBLE) return convert(value, targetSort, explicit = true)
            val width = if (target == LONG) 64 else 32
            val saturating = fpToInteger(value, width)
            return when {
                target == BYTE && saturating.smtType is SmtType.BitVec -> term.extractLow(saturating, 8)

                (target == SHORT || target == CHAR) && saturating.smtType is SmtType.BitVec ->
                    term.extractLow(saturating, 16)

                else -> saturating
            }
        }
        return if (term.isFp(targetSort)) intToFp(value, targetSort) else convert(value, targetSort, explicit = true)
    }

    /**
     * Integer → IEEE-754 conversion of JLS 5.1.2 (round toward nearest even). A
     * bit-vector operand is sign-extended (`char` zero-extends) to the FP format's
     * total width, which is exactly what SMT-LIB's bit-vector `to_fp` requires; a
     * source wider than the target format (a `long` into `float`) goes through the
     * exact mathematical integer.
     */
    protected open fun intToFp(value: SExpr, target: SmtType): SExpr {
        val src = value.smtType
        if (src is SmtType.BitVec) {
            val width = if (target === SmtType.FP32) 32 else 64
            return when {
                src.width < width -> term.fpFromBitVector(target, widenTo(value, width))
                src.width == width -> term.fpFromBitVector(target, value)
                else -> term.fpFromReal(target, term.intToReal(term.signedBitVectorToInt(value)))
            }
        }
        throw RuntimeException("cannot convert ${value.smtType} to $target")
    }

    /**
     * FP → integer with Java saturation (JLS 5.1.3): `NaN` maps to `0`, values
     * `>= 2^(width-1)` saturate to `MAX_VALUE`, values `< -2^(width-1)` to
     * `MIN_VALUE`, everything else truncates toward zero. The truncating
     * `fp.to_sbv` is only evaluated inside the in-range `ite` branch (its
     * out-of-range result is unspecified).
     */
    protected open fun fpToInteger(value: SExpr, width: Int): SExpr {
        require(width == 32 || width == 64) { "unsupported FP -> integer width $width" }
        val zero = term.makeBitvector(width, 0L)
        val max = term.makeBitvector(width, if (width == 64) Long.MAX_VALUE else Int.MAX_VALUE.toLong())
        val min = term.makeBitvector(width, if (width == 64) Long.MIN_VALUE else Int.MIN_VALUE.toLong())
        return term.ite(
            term.fpIsNaN(value), zero,
            term.ite(
                term.fpGreaterOrEquals(value, fpPowerOfTwo(value, width - 1, false)), max,
                term.ite(
                    term.fpLessThan(value, fpPowerOfTwo(value, width - 1, true)), min,
                    term.fpToSignedBitVector(width, value)
                )
            )
        )
    }

    /** The exact literal `±2^[exponent]` in the FP sort of [like]. */
    protected fun fpPowerOfTwo(like: SExpr, exponent: Int, negative: Boolean): SExpr {
        val magnitude = Math.scalb(1.0, exponent)
        val signed = if (negative) -magnitude else magnitude
        return if (like.smtType === SmtType.FP32) term.fpFloatLiteral(signed.toFloat()) else term.fpDoubleLiteral(signed)
    }

    override fun makeVar(rtype: ResolvedType): SExpr {
        TODO("Not yet implemented")
    }

    open fun getPrimitiveType(rType: ResolvedPrimitiveType) =
        when (rType) {
            BOOLEAN -> SmtType.BOOL
            BYTE -> SmtType.BV8
            SHORT -> SmtType.BV16
            CHAR -> SmtType.BV16
            INT -> SmtType.BV32
            LONG -> SmtType.BV64
            FLOAT -> SmtType.FP32
            DOUBLE -> SmtType.FP64
        }

    companion object {
        private val term: SmtTermFactory = SmtTermFactory

        /** Shift operators use the *left* operand's promoted width only (JLS 15.19). */
        private val SHIFT_OPS: Set<BinaryExpr.Operator> =
            setOf(LEFT_SHIFT, SIGNED_RIGHT_SHIFT, UNSIGNED_RIGHT_SHIFT)
    }
}
