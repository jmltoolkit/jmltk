/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType.BOOLEAN
import com.github.javaparser.resolution.types.ResolvedPrimitiveType.INT
import com.github.javaparser.resolution.types.ResolvedType
import com.google.common.cache.Cache
import com.google.common.cache.CacheBuilder
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.smt.model.SmtType.BitVec
import java.math.BigInteger

/**
 * Factory for well-sorted SMT-LIB terms and commands.
 *
 * Example:
 * ```
 * val x = SmtTermFactory.variable(SmtType.INT, ResolvedPrimitiveType.INT, "x")
 * val term = SmtTermFactory.add(x, SmtTermFactory.makeInt("1"))
 * ```
 *
 * Negative integer literals are emitted in standard SMT-LIB syntax as `(- n)`
 * (SMT-LIB has no signed numeral token): e.g. `makeInt("-7")` prints `(- 7)`.
 *
 * The `symbol(...)` / `intValue(non-negative)` / `makeBoolean(...)` helpers
 * return cached atoms that are shared between callers; their [SExpr.javaType]
 * and [SExpr.smtType] metadata is immutable-by-convention and must not be
 * mutated. Use [retype] to obtain a re-typed copy, and prefer the typed
 * constructors (`variable`, `makeInt`, `select`, `command`, ...) over injecting
 * raw [SAtom]/[SList] instances with hand-written sort metadata.
 *
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
object SmtTermFactory {
    private val symbolAndValueCache: Cache<String, SAtom> = CacheBuilder.newBuilder().softValues().build()

    //region boolean operators
    fun and(vararg terms: SExpr): SExpr = and(terms.toList())
    fun and(seq: List<SExpr>): SExpr = fnApply(BOOLEAN, SmtType.BOOL, "and", seq)

    fun or(vararg terms: SExpr): SExpr = or(terms.toList())
    fun or(terms: List<SExpr>) = fnApply(BOOLEAN, SmtType.BOOL, "or", terms)

    fun impl(premise: SExpr, concl: SExpr): SExpr = fnApply(BOOLEAN, SmtType.BOOL, "=>", premise, concl)

    //endregion
    fun ite(cond: SExpr, then: SExpr, otherwise: SExpr): SExpr =
        fnApply(then.javaType ?: otherwise.javaType, then.smtType!!, "ite", cond, then, otherwise)

    /**
     * Returns a copy of [expr] carrying the given [javaType] and [smtType] metadata
     * (a no-op when both already match). Used by casts and promotions so the source
     * term is never mutated in place.
     */
    fun retype(expr: SExpr, javaType: ResolvedType?, smtType: SmtType? = expr.smtType): SExpr {
        if (expr.javaType === javaType && expr.smtType == smtType) return expr
        return when (expr) {
            is SAtom -> SAtom(smtType, javaType, expr.value)
            is SList -> SList(smtType, javaType, expr.elements)
            else -> expr
        }
    }

    fun fnApply(javaType: ResolvedType?, smtType: SmtType, fn: String, arg: SExpr): SExpr =
        SList(smtType, javaType, listOf(symbol(fn), arg))

    private fun fnApply(javaType: ResolvedType?, smtType: SmtType, fn: String, arg1: SExpr, arg2: SExpr): SExpr =
        SList(smtType, javaType, listOf(symbol(fn), arg1, arg2))

    private fun fnApply(
        javaType: ResolvedType?,
        smtType: SmtType,
        fn: String,
        arg1: SExpr,
        arg2: SExpr,
        arg3: SExpr
    ): SExpr = SList(smtType, javaType, listOf(symbol(fn), arg1, arg2, arg3))

    private fun fnApply(javaType: ResolvedType?, smtType: SmtType, fn: String, args: List<SExpr>): SExpr {
        val nargs = mutableListOf<SExpr>(symbol(fn))
        nargs.addAll(args)
        return SList(smtType, javaType, nargs)
    }

    /**
     * A cached symbol atom (operators/command names). Symbols are syntactic
     * building blocks, not typed terms: callers must wrap them in a typed
     * [SList] via [fnApply]/[command] and must not mutate the shared atom.
     */
    fun symbol(fn: String): SAtom = symbolAndValueCache.get(fn) { SAtom(SmtType.SYMBOL, null, fn) }

    fun forall(variables: List<SExpr>, formula: SExpr): SExpr =
        fnApply(BOOLEAN, SmtType.BOOL, "forall", list(variables), formula)

    fun exists(variables: List<SExpr>, formula: SExpr): SExpr =
        fnApply(BOOLEAN, SmtType.BOOL, "exists", list(variables), formula)

    fun list(javaType: ResolvedType, smtType: SmtType, symbol: SAtom, args: Array<SExpr>): SExpr {
        val nargs = mutableListOf<SExpr>()
        nargs.add(symbol)
        nargs.addAll(args)
        return SList(smtType, javaType, nargs)
    }

    fun list(variables: List<SExpr>): SExpr = SList(null, null, variables)

    //region polymorphic operators
    fun bor(left: SExpr, right: SExpr): SExpr {
        if (isBool(left, right)) return or(left, right)
        if (isBv(left, right)) return bvor(left, right)
        return typeException()
    }

    fun add(left: SExpr, right: SExpr): SExpr {
        if (isInt(left, right)) return iadd(left, right)
        if (isBv(left, right)) return bvadd(left, right)
        if (isFp(left, right)) return fpAdd(left, right)
        return typeException()
    }

    fun subtract(left: SExpr, right: SExpr): SExpr {
        if (isInt(left, right)) return isubstract(left, right)
        if (isBv(left, right)) return bvsubstract(left, right)
        if (isFp(left, right)) return fpSubtract(left, right)
        return typeException()
    }

    fun modulo(left: SExpr, right: SExpr, b: Boolean): SExpr {
        if (isInt(left, right)) return jremainder(left, right)
        if (isBv(left, right)) return bvmodulo(left, right)
        if (isFp(left, right)) return fpRemainder(left, right)
        return typeException()
    }

    fun shiftLeft(left: SExpr, right: SExpr): SExpr {
        if (isBv(left, right)) return bvshiftLeft(left, right)
        return typeException()
    }

    fun shiftRight(left: SExpr, right: SExpr, sign: Boolean): SExpr {
        if (isBv(left, right)) return bvshiftRight(left, right, sign)
        return typeException()
    }

    fun lessOrEquals(left: SExpr, right: SExpr, sign: Boolean): SExpr {
        if (isInt(left, right)) return ilessOrEquals(left, right)
        if (isBv(left, right)) return bvlessOrEquals(left, right)
        if (isFp(left, right)) return fpLessOrEquals(left, right)
        return typeException("Could not handle types '%s <= %s'", left.smtType, right.smtType)
    }

    fun greaterOrEquals(left: SExpr, right: SExpr, b: Boolean): SExpr {
        if (isInt(left, right)) return igreaterOrEquals(left, right)
        if (isBv(left, right)) return bvgreaterOrEquals(left, right)
        if (isFp(left, right)) return fpGreaterOrEquals(left, right)
        return typeException()
    }

    fun lessThan(left: SExpr, right: SExpr): SExpr {
        if (isInt(left, right)) return ilessThan(left, right)
        if (isBv(left, right)) return bvlessThan(left, right)
        if (isFp(left, right)) return fpLessThan(left, right)
        return typeException("Could not handle types '%s <%s'", left.smtType!!, right.smtType!!)
    }

    fun equiv(left: SExpr, right: SExpr): SExpr = fnApply(BOOLEAN, SmtType.BOOL, "=", left, right)

    fun not(expr: SExpr): SExpr {
        if (isBv(expr)) return bvnot(expr)
        if (isBool(expr)) return fnApply(BOOLEAN, SmtType.BOOL, "not", expr)
        return typeException()
    }

    fun xor(left: SExpr, right: SExpr): SExpr {
        // Java `^` applies to booleans *and* integers: Bool operands use the
        // SMT-LIB `xor`, bit-vectors use `bvxor`. Emitting the Bool `xor` for
        // bit-vectors (the old behavior) produced ill-sorted `(xor bv bv)` terms.
        if (isBool(left, right)) return fnApply(BOOLEAN, SmtType.BOOL, "xor", left, right)
        if (isBv(left, right)) return fnApplyToBV("bvxor", left, right)
        return typeException()
    }

    fun equality(left: SExpr, right: SExpr): SExpr = fnApply(BOOLEAN, SmtType.BOOL, "=", left, right)

    fun band(left: SExpr, right: SExpr): SExpr {
        if (isBool(left, right)) return and(left, right)

        if (isBv(left, right)) return bvand(left, right)

        return typeException()
    }

    private fun fnApplyToBool(symbol: String, left: SExpr, right: SExpr): SExpr =
        fnApply(BOOLEAN, SmtType.BOOL, symbol, left, right)

    fun greaterThan(left: SExpr, right: SExpr): SExpr {
        if (isInt(left, right)) return igreaterThan(left, right)
        if (isBv(left, right)) return bvgreaterThan(left, right)
        if (isFp(left, right)) return fpGreaterThan(left, right)
        return typeException("Could not handle types '%s > %s'", left.smtType, right.smtType)
    }

    fun negate(sexpr: SExpr): SExpr {
        if (isBool(sexpr)) return not(sexpr)
        if (isBv(sexpr)) return bvnegate(sexpr)
        if (isFp(sexpr)) return fpNegate(sexpr)
        return typeException()
    }

    fun multiply(left: SExpr, right: SExpr): SExpr {
        if (isInt(left, right)) return imultiply(left, right)
        if (isBv(left, right)) return bvmultiply(left, right)
        if (isFp(left, right)) return fpMultiply(left, right)
        return typeException()
    }

    fun divide(left: SExpr, right: SExpr, b: Boolean): SExpr {
        if (isInt(left, right)) return jdivide(left, right)
        if (isBv(left, right)) return bvdivide(left, right)
        if (isFp(left, right)) return fpDivide(left, right)
        return typeException()
    }

    //endregion
    //region integer operations
    /**
     * An integer literal atom for a non-negative decimal string, or the standard
     * SMT-LIB negation `(- n)` for a negative value (validated to be a decimal
     * integer).
     */
    fun intValue(svalue: String): SExpr {
        val negative = svalue.startsWith("-")
        val magnitude = if (negative) svalue.substring(1) else svalue
        require(magnitude.isNotEmpty() && magnitude.all { it.isDigit() }) {
            "Invalid integer numeral: $svalue"
        }
        if (!negative) {
            return symbolAndValueCache.get(svalue) { SAtom(SmtType.INT, INT, svalue) }
        }
        return SList(SmtType.INT, INT, listOf(symbol("-"), intValue(magnitude)))
    }

    fun intValue(value: Long): SExpr = intValue(value.toString())

    fun intValue(value: BigInteger): SExpr = intValue(value.toString())

    fun iadd(left: SExpr, right: SExpr): SExpr = fnApplyToInt("+", left, right)

    fun ilessThan(left: SExpr, right: SExpr): SExpr = fnApplyToBool("<", left, right)

    fun ilessOrEquals(left: SExpr, right: SExpr): SExpr = fnApplyToBool("<=", left, right)

    fun igreaterThan(left: SExpr, right: SExpr): SExpr = fnApplyToBool(">", left, right)

    fun igreaterOrEquals(left: SExpr, right: SExpr): SExpr = fnApplyToBool(">=", left, right)

    fun isubstract(left: SExpr, right: SExpr): SExpr = fnApplyToInt("-", left, right)

    fun imultiply(left: SExpr, right: SExpr): SExpr = fnApplyToInt("*", left, right)

    fun intType(): SExpr = symbol("Int")

    fun imodulo(left: SExpr, right: SExpr): SExpr = fnApplyToInt("mod", left, right)

    fun idivide(left: SExpr, right: SExpr): SExpr = fnApplyToInt("div", left, right)

    /**
     * Java's integer division on mathematical integers (JLS 15.17.2): the quotient
     * is truncated toward zero. SMT-LIB `div` is Euclidean (`-7 div 2 = -4`, Java
     * gives `-3`), so a negative dividend is divided by magnitude and negated:
     * `ite(a >= 0, div(a, b), -div(-a, b))` (correct for either sign of `b`).
     */
    fun jdivide(left: SExpr, right: SExpr): SExpr =
        ite(
            igreaterOrEquals(left, makeInt("0")),
            idivide(left, right),
            ineg(idivide(ineg(left), right))
        )

    /**
     * Java's integer remainder on mathematical integers (JLS 15.17.3): the result
     * takes the sign of the dividend (`-7 % 2 = -1`; SMT-LIB `mod` gives `1`):
     * `ite(a >= 0, mod(a, b), -mod(-a, b))`.
     */
    fun jremainder(left: SExpr, right: SExpr): SExpr =
        ite(
            igreaterOrEquals(left, makeInt("0")),
            imodulo(left, right),
            ineg(imodulo(ineg(left), right))
        )

    private fun ineg(e: SExpr): SExpr = isubstract(makeInt("0"), e)

    //endregion
    //region bit vectors
    fun bvor(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvor", left, right)

    fun bvnot(expr: SExpr): SExpr = fnApplyToBV("bvnot", expr)

    fun bvnegate(sexpr: SExpr): SExpr = fnApplyToBV("bvneg", sexpr)

    fun bvlessThan(left: SExpr, right: SExpr): SExpr = fnApplyToBool("bvslt", left, right)

    fun bvlessOrEquals(left: SExpr, right: SExpr): SExpr = fnApplyToBool("bvsle", left, right)

    fun bvgreaterThan(left: SExpr, right: SExpr): SExpr = fnApplyToBool("bvsgt", left, right)

    fun bvgreaterOrEquals(left: SExpr, right: SExpr): SExpr = fnApplyToBool("bvsge", left, right)

    fun bvshiftRight(left: SExpr, right: SExpr, sign: Boolean): SExpr =
        fnApplyToBV(if (sign) "bvashr" else "bvlshr", left, right)

    fun bvshiftLeft(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvshl", left, right)

    fun bvand(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvand", left, right)

    fun bvadd(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvadd", left, right)

    private fun bvsubstract(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvsub", left, right)

    private fun bvmultiply(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvmul", left, right)

    private fun bvdivide(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvsdiv", left, right)

    private fun bvmodulo(left: SExpr, right: SExpr): SExpr = fnApplyToBV("bvsrem", left, right)

    private fun fnApplyToBV(symbol: String, left: SExpr): SExpr = fnApply(null, left.smtType!!, symbol, left)

    fun makeBitvector(width: Int, value: Long): SExpr = makeBitvector(width, BigInteger.valueOf(value))

    fun makeBitvector(width: Int, value: BigInteger): SExpr {
        val type = SmtType.getBitVec(width)
        return SList(
            type, null,
            listOf(
                SList(null, null, listOf(symbol("_"), symbol("int2bv"), symbol("" + width))),
                intValue(value)
            )
        )
    }

    fun bvType(width: Int): SExpr =
        SList(SmtType.TYPE, null, listOf(symbol("_"), symbol("BitVec"), intValue(width.toLong())))

    /**
     * Sign-extends [expr] to [toWidth] bits using SMT-LIB's `(_ sign_extend k)`.
     *
     * The overflow predicates `bvsaddo`/`bvssubo`/`bvsmulo` only exist in newer
     * Z3 releases (Ubuntu noble ships Z3 4.8.12, which rejects them with
     * `unknown constant`). Overflow checks therefore compare the widened exact
     * operation against the sign-extended wrap-around result instead, which only
     * needs portable bit-vector operations.
     */
    fun signExtend(expr: SExpr, toWidth: Int): SExpr {
        val fromWidth = (expr.smtType as? BitVec)?.width
            ?: throw RuntimeException("signExtend requires a bit-vector operand, got ${expr.smtType}")
        val bits = toWidth - fromWidth
        require(bits >= 0) { "signExtend: target width $toWidth must be at least the operand width $fromWidth" }
        if (bits == 0) return expr
        val type = SmtType.getBitVec(toWidth)
        return SList(
            type, null,
            listOf(
                SList(null, null, listOf(symbol("_"), symbol("sign_extend"), intValue(bits.toLong()))),
                expr
            )
        )
    }

    /**
     * Zero-extends [expr] to [toWidth] bits using SMT-LIB's `(_ zero_extend k)`.
     * This is the Java widening conversion of a `char` (JLS 5.1.2), whose value is
     * unsigned — a sign-extension would turn `\\uFFFF` into a negative int.
     */
    fun zeroExtend(expr: SExpr, toWidth: Int): SExpr {
        val fromWidth = (expr.smtType as? BitVec)?.width
            ?: throw RuntimeException("zeroExtend requires a bit-vector operand, got ${expr.smtType}")
        val bits = toWidth - fromWidth
        require(bits >= 0) { "zeroExtend: target width $toWidth must be at least the operand width $fromWidth" }
        if (bits == 0) return expr
        val type = SmtType.getBitVec(toWidth)
        return SList(
            type, null,
            listOf(
                SList(null, null, listOf(symbol("_"), symbol("zero_extend"), intValue(bits.toLong()))),
                expr
            )
        )
    }

    /**
     * Extracts the low [width] bits of [expr] (`(_ extract width-1 0)`): the Java
     * narrowing primitive conversion (JLS 5.1.3) keeps the low-order bits, which is
     * exactly the `(byte)`/`(short)`/`(char)` wrap-around semantics.
     */
    fun extractLow(expr: SExpr, width: Int): SExpr {
        val fromWidth = (expr.smtType as? BitVec)?.width
            ?: throw RuntimeException("extractLow requires a bit-vector operand, got ${expr.smtType}")
        require(width in 1 until fromWidth) {
            "extractLow: target width $width must be in (0, $fromWidth), got ${expr.smtType}"
        }
        val type = SmtType.getBitVec(width)
        return SList(
            type, null,
            listOf(
                SList(null, null, listOf(symbol("_"), symbol("extract"), intValue((width - 1).toLong()), intValue(0L))),
                expr
            )
        )
    }

    //endregion
    //region IEEE-754 floating point (SMT-LIB FloatingPoint theory, round-to-nearest-even)

    /** True for the two modelled floating-point sorts (binary32/binary64). */
    fun isFp(type: SmtType?): Boolean = type == SmtType.FP32 || type == SmtType.FP64

    fun isFp(expr: SExpr): Boolean = isFp(expr.smtType)

    /** `(eb, sb)` of an FP sort; `sb` includes the hidden bit. */
    private fun fpFormat(type: SmtType): Pair<Int, Int> =
        when (type) {
            SmtType.FP32 -> 8 to 24
            SmtType.FP64 -> 11 to 53
            else -> throw RuntimeException("not a floating-point sort: $type")
        }

    /** A binary literal atom of exactly [width] bits (`#b0101…`). */
    private fun binaryLiteral(value: Long, width: Int): SAtom =
        SAtom(SmtType.SYMBOL, null, "#b" + java.lang.Long.toBinaryString(value).padStart(width, '0'))

    /**
     * The literal `(fp #b<sign> #b<exponent> #b<mantissa>)` of [type], built from the
     * *exact* IEEE-754 bit fields (never from a decimal rendering, which would
     * introduce a second rounding). [mantissa] has `sb - 1` bits.
     */
    fun fpLiteral(type: SmtType, sign: Boolean, exponent: Long, mantissa: Long): SExpr {
        val (eb, sb) = fpFormat(type)
        val javaType = if (type === SmtType.FP32) ResolvedPrimitiveType.FLOAT else ResolvedPrimitiveType.DOUBLE
        return SList(
            type, javaType,
            listOf(
                symbol("fp"),
                binaryLiteral(if (sign) 1L else 0L, 1),
                binaryLiteral(exponent, eb),
                binaryLiteral(mantissa, sb - 1)
            )
        )
    }

    /** Literal from the raw IEEE-754 bit pattern of the sort (as `Float`/`Double` expose it). */
    fun fpFromRawBits(type: SmtType, rawBits: Long): SExpr =
        if (type === SmtType.FP32) {
            fpLiteral(type, (rawBits ushr 31 and 1L) == 1L, rawBits ushr 23 and 0xFF, rawBits and 0x7FFFFFL)
        } else {
            fpLiteral(type, (rawBits ushr 63 and 1L) == 1L, rawBits ushr 52 and 0x7FF, rawBits and 0xFFFFFFFFFFFFFL)
        }

    /** The Java `float` literal [value] (exact bit pattern, `0.1f` is not `0.1`). */
    fun fpFloatLiteral(value: Float): SExpr = fpFromRawBits(SmtType.FP32, value.toRawBits().toLong())

    /** The Java `double` literal [value]. */
    fun fpDoubleLiteral(value: Double): SExpr = fpFromRawBits(SmtType.FP64, value.toRawBits())

    /** `+0.0` of [type] — the JLS default value of an uninitialized `float`/`double`. */
    fun fpZero(type: SmtType): SExpr = fpLiteral(type, false, 0, 0)

    /** `-0.0` of [type] (the Java result of e.g. `-4.0 % 2.0`). */
    fun fpNegativeZero(type: SmtType): SExpr = fpLiteral(type, true, 0, 0)

    /** `1.0` of [type] (sign 0, biased exponent, zero mantissa). */
    fun fpOne(type: SmtType): SExpr {
        val (eb, _) = fpFormat(type)
        return fpLiteral(type, false, ((1L shl (eb - 1)) - 1).toLong(), 0)
    }

    /** `(fp.<op> RNE a b)`: the FP arithmetic operations take the rounding mode. */
    private fun fpArithmetic(fn: String, left: SExpr, right: SExpr): SExpr =
        SList(left.smtType, null, listOf(symbol(fn), symbol("RNE"), left, right))

    /** `(fp.<cmp> a b)`: comparisons take no rounding mode. */
    private fun fpComparison(fn: String, left: SExpr, right: SExpr): SExpr =
        fnApply(BOOLEAN, SmtType.BOOL, fn, left, right)

    fun fpAdd(left: SExpr, right: SExpr): SExpr = fpArithmetic("fp.add", left, right)

    fun fpSubtract(left: SExpr, right: SExpr): SExpr = fpArithmetic("fp.sub", left, right)

    fun fpMultiply(left: SExpr, right: SExpr): SExpr = fpArithmetic("fp.mul", left, right)

    fun fpDivide(left: SExpr, right: SExpr): SExpr = fpArithmetic("fp.div", left, right)

    /**
     * Java's `%` on `float`/`double` (JLS 15.17.3): the truncated remainder
     * `x - trunc(x/y) * y`, which keeps the sign of the dividend — C's `fmod`,
     * **not** IEEE-754 `remainder`. SMT-LIB's `fp.rem` is the IEEE remainder
     * (nearest quotient), so the magnitude remainder is recovered from it and the
     * dividend's sign is applied: on `|x|, |y|` the IEEE remainder is either the
     * non-negative fmod result or that result minus `|y|`, so a negative remainder
     * is corrected by `+ |y|` (exact — the fmod result is representable). The
     * invalid cases (`NaN` operand, infinite dividend, zero divisor) fall out of
     * `fp.rem` as `NaN`; `x == ±0` returns `x` (preserving `-0.0`) and a negative
     * exact multiple yields `-0.0` (Java: `-4.0 % 2.0` is `-0.0`).
     */
    fun fpRemainder(left: SExpr, right: SExpr): SExpr {
        val type = left.smtType!!
        val zero = fpZero(type)
        val absDividend = fnApply(null, type, "fp.abs", left)
        val absDivisor = fnApply(null, type, "fp.abs", right)
        val remainder = fnApply(null, type, "fp.rem", absDividend, absDivisor)
        fun ite(condition: SExpr, then: SExpr, otherwise: SExpr): SExpr =
            SList(type, null, listOf(symbol("ite"), condition, then, otherwise))
        val magnitude = ite(fpLessThan(remainder, zero), fpAdd(remainder, absDivisor), remainder)
        val negative = ite(fpEquals(magnitude, zero), fpNegativeZero(type), fpNegate(magnitude))
        return ite(
            fpIsNaN(remainder), remainder,
            ite(fpEquals(left, zero), left, ite(fpLessThan(left, zero), negative, magnitude))
        )
    }

    fun fpNegate(expr: SExpr): SExpr = fnApply(null, expr.smtType!!, "fp.neg", expr)

    fun fpLessThan(left: SExpr, right: SExpr): SExpr = fpComparison("fp.lt", left, right)

    fun fpLessOrEquals(left: SExpr, right: SExpr): SExpr = fpComparison("fp.leq", left, right)

    fun fpGreaterThan(left: SExpr, right: SExpr): SExpr = fpComparison("fp.gt", left, right)

    fun fpGreaterOrEquals(left: SExpr, right: SExpr): SExpr = fpComparison("fp.geq", left, right)

    /**
     * IEEE-754 numeric equality (`fp.eq`): `NaN != NaN` and `+0.0 == -0.0`. Java
     * `==`/`!=` on `float`/`double` uses this; SMT-LIB's generic [equality] on FP
     * terms is *bitwise* and would wrongly separate the zeros.
     */
    fun fpEquals(left: SExpr, right: SExpr): SExpr = fpComparison("fp.eq", left, right)

    fun fpIsNaN(expr: SExpr): SExpr = fnApply(BOOLEAN, SmtType.BOOL, "fp.isNaN", expr)

    fun fpIsInfinite(expr: SExpr): SExpr = fnApply(BOOLEAN, SmtType.BOOL, "fp.isInfinite", expr)

    private fun fpConversion(type: SmtType, arg: SExpr): SExpr {
        val (eb, sb) = fpFormat(type)
        return SList(
            type, null,
            listOf(
                SList(null, null, listOf(symbol("_"), symbol("to_fp"), intValue(eb.toLong()), intValue(sb.toLong()))),
                symbol("RNE"),
                arg
            )
        )
    }

    /** `((_ to_fp eb sb) RNE x)` for a `Real`/`Int` operand (exact IEEE rounding). */
    fun fpFromReal(type: SmtType, value: SExpr): SExpr = fpConversion(type, value)

    /** `((_ to_fp eb sb) RNE bv)` — `bv` must have exactly `eb + sb` bits (signed). */
    fun fpFromBitVector(type: SmtType, value: SExpr): SExpr = fpConversion(type, value)

    /** `((_ to_fp eb' sb') RNE f)` — FP widening (`float` → `double`) or narrowing. */
    fun fpFromFp(type: SmtType, value: SExpr): SExpr = fpConversion(type, value)

    /** `((_ fp.to_sbv width) RTZ f)`: the truncated integer, unspecified out of range (guard with an `ite`). */
    fun fpToSignedBitVector(width: Int, value: SExpr): SExpr = SList(
        SmtType.getBitVec(width), null,
        listOf(
            SList(null, null, listOf(symbol("_"), symbol("fp.to_sbv"), intValue(width.toLong()))),
            symbol("RTZ"),
            value
        )
    )

    /** `(fp.to_real f)`: the represented value as a `Real`. */
    fun fpToReal(value: SExpr): SExpr = fnApply(null, SmtType.REAL, "fp.to_real", value)

    /**
     * The truncation-toward-zero of the exact FP value to an `Int`, matching the
     * first step of the Java FP → integer conversion. SMT-LIB's `to_int` is the
     * *floor*, so a negative value is truncated as `-floor(-x)`.
     */
    fun fpToInt(value: SExpr): SExpr {
        val type = value.smtType!!
        val floorMagnitude = fnApply(INT, SmtType.INT, "to_int", fpToReal(fpNegate(value)))
        val negative = SList(SmtType.INT, INT, listOf(symbol("-"), intValue(0L), floorMagnitude))
        val positive = fnApply(INT, SmtType.INT, "to_int", fpToReal(value))
        return SList(SmtType.INT, INT, listOf(symbol("ite"), fpLessThan(value, fpZero(type)), negative, positive))
    }

    /** `(to_real i)`: the mathematical integer [value] as a `Real`. */
    fun intToReal(value: SExpr): SExpr = fnApply(null, SmtType.REAL, "to_real", value)

    /**
     * `(sbv_to_int bv)`: the *signed* integer value of a bit-vector (Z3's extension,
     * used only for the `long` → `float` conversion whose source is wider than the
     * target FP sort, so no single `to_fp` applies).
     */
    fun signedBitVectorToInt(value: SExpr): SExpr = fnApply(INT, SmtType.INT, "sbv_to_int", value)

    //endregion
    private fun isBool(sexpr: SExpr): Boolean = sexpr.smtType == SmtType.BOOL

    private fun isBool(left: SExpr, right: SExpr): Boolean = left.smtType == right.smtType && isBool(left)

    private fun isBv(left: SExpr, right: SExpr): Boolean = left.smtType == right.smtType && isBv(left)

    private fun isBv(left: SExpr): Boolean = left.smtType is BitVec

    private fun isInt(left: SExpr, right: SExpr): Boolean = left.smtType == right.smtType && isInt(left)

    private fun isInt(left: SExpr): Boolean = left.smtType == SmtType.INT

    private fun isFp(left: SExpr, right: SExpr): Boolean = left.smtType == right.smtType && isFp(left)

    private fun typeException(): SExpr = throw RuntimeException("Type mismatch!")

    private fun fnApplyToInt(symbol: String, left: SExpr, right: SExpr): SExpr =
        fnApply(INT, SmtType.INT, symbol, left, right)

    private fun fnApplyToBV(symbol: String, left: SExpr, right: SExpr): SExpr =
        fnApply(null, left.smtType!!, symbol, left, right)

    /**
     * The SMT-LIB sort `(_ FloatingPoint eb sb)` — [exponentBits] and
     * [significandBits] (the latter includes the hidden bit), i.e. `8 24` for a
     * Java `float` and `11 53` for a Java `double`. The historic single-argument
     * `(_ FloatingPoint width)` was not a well-sorted SMT-LIB sort.
     */
    fun fpType(exponentBits: Int, significandBits: Int): SExpr =
        SList(
            SmtType.TYPE, null,
            listOf(symbol("_"), symbol("FloatingPoint"), intValue(exponentBits.toLong()), intValue(significandBits.toLong()))
        )

    fun arrayType(from: SExpr, to: SExpr): SExpr = SList(SmtType.TYPE, null, listOf(symbol("Array"), from, to))

    fun seqType(of: SExpr): SExpr = SList(SmtType.TYPE, null, listOf(symbol("Seq"), of))

    fun list(javaType: ResolvedType?, stype: SmtType, vararg args: Any): SExpr {
        val nargs = mutableListOf<SExpr>()
        for (i in args.indices) {
            val arg = args[i]
            nargs.add(
                when (arg) {
                    is SExpr -> arg
                    is String -> symbol(arg)
                    else -> typeException("Unhandled type %s", arg.javaClass)
                }
            )
        }
        return SList(stype, javaType, nargs)
    }

    fun makeTrue(): SExpr = makeBoolean(true)

    fun makeFalse(): SExpr = makeBoolean(false)

    fun makeBoolean(value: Boolean): SExpr {
        val v = if (value) "true" else "false"
        return symbolAndValueCache.get(v) { SAtom(SmtType.BOOL, BOOLEAN, v) }
    }

    fun makeInt(value: String): SExpr = intValue(value)

    fun makeNull(): SExpr = SAtom(SmtType.JAVA_OBJECT, null, "null")

    fun makeThis(): SExpr = SAtom(SmtType.JAVA_OBJECT, null, "this")

    fun makeSuper(): SExpr = SAtom(SmtType.JAVA_OBJECT, null, "super")

    fun boolType(): SExpr = symbol("Bool")

    // The reference universe is the `U` sort declared by the type hierarchy
    // (`declare-sort U`); the historic `Object` placeholder was never a declared
    // sort, so any query that printed it (e.g. an object-array element sort) was
    // ill-formed. See Vcg.setupTypeHierarchy.
    fun javaObjectType(): SExpr = symbol("U")

    fun type(type: SmtType): SExpr {
        if (type == SmtType.JAVA_OBJECT) return javaObjectType()
        if (type == SmtType.INT) return intType()
        if (type == SmtType.REAL) return realType()
        if (type == SmtType.STRING) return stringType()
        if (type == SmtType.FP32) return fpType(8, 24)
        if (type == SmtType.FP64) return fpType(11, 53)
        if (type == SmtType.BOOL) return boolType()
        if (type is SmtType.Array) {
            return arrayType(
            type(type.from),
            type(type.to)
        )
        }
        if (type is SmtType.Seq) {
            return seqType(
            type(type.of)
        )
        }
        if (type is SmtType.Datatype) {
            return if (type.args.isEmpty()) {
                symbol(type.name)
            } else {
                SList(SmtType.TYPE, null, listOf(symbol(type.name)) + type.args.map { type(it) })
            }
        }
        if (type is BitVec) return bvType(type.width)
        if (type is SmtType.Uninterpreted) return symbol(type.sortName)

        return typeException()
    }

    /** The SMT-LIB `Real` sort. */
    fun realType(): SExpr = symbol("Real")

    /** The SMT-LIB `String` sort (UNBOUNDED native-string model). */
    fun stringType(): SExpr = symbol("String")

    fun variable(type: SmtType, javaType: ResolvedType?, name: String): SExpr =
        // nocache, conflict in type could be created
        SAtom(type, javaType, name)

    fun command(symbol: String, vararg args: SExpr): SExpr =
        fnApply(null, SmtType.COMMAND, symbol, args.toList())

    fun select(stype: SmtType, javaType: ResolvedType?, array: SExpr, index: SExpr): SExpr =
        list(javaType, stype, symbol("select"), array, index)

    fun store(array: SExpr, index: SExpr, value: SExpr): SExpr =
        list(array.javaType, array.smtType!!, symbol("store"), array, index, value)

    fun fieldAccess(javaType: ResolvedType?, stype: SmtType, field: String, obj: SExpr): SExpr =
        fnApply(javaType, stype, field, obj)

    private fun typeException(fmt: String, vararg args: Any?): SExpr = throw RuntimeException(String.format(fmt, *args))

    fun let(vars: List<SExpr>, body: SExpr): SExpr = list(body.javaType, body.smtType!!, "let", list(vars), body)

    fun nonNull(expr: SExpr): SExpr = not(equality(expr, makeNull()))

    fun binder(type: SmtType, name: String): SExpr = list(null, SmtType.JAVA_OBJECT, name, type(type))
}
