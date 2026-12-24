/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.*
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 * Encoding-specific Java arithmetic operations shared by the SMT translators and
 * the VCG's expression translator.
 *
 * Example:
 * ```
 * val translator = BitVectorArithmeticTranslator(query)
 * val sum = translator.binary(BinaryExpr.Operator.PLUS, translator.makeInt(1L), translator.makeInt(2L))
 * ```
 *
 * Implementations translate literals, casts, promotions and unary/binary
 * operations for either UNBOUNDED mathematical integers ([IntArithmeticTranslator])
 * or BOUNDED bit-vectors ([BitVectorArithmeticTranslator]).
 *
 * @author Alexander Weigl
 * @version 1 (01.07.22)
 */
interface ArithmeticTranslator {
    fun binary(operator: BinaryExpr.Operator, left: SExpr, right: SExpr): SExpr

    /**
     * Applies Java's binary / unary numeric promotion (JLS 5.6.1 / 5.6.2) to the
     * two operands of [operator]. Default: identity — the UNBOUNDED `Int` encoding
     * needs no widening. The BOUNDED bit-vector translator widens byte/short/char
     * (`BV8`/`BV16`) to `BV32` (long wins over everything), char zero-extending.
     */
    fun promote(operator: BinaryExpr.Operator, left: SExpr, right: SExpr): Pair<SExpr, SExpr> = left to right

    fun makeChar(n: CharLiteralExpr): SExpr

    fun unary(operator: UnaryExpr.Operator, accept: SExpr): SExpr

    fun makeLong(n: LongLiteralExpr): SExpr

    fun makeInt(n: IntegerLiteralExpr): SExpr

    fun makeInt(i: BigInteger): SExpr

    fun makeIntVar(): SExpr

    fun getVariable(variables: NodeList<VariableDeclarator>): List<SExpr> = variables.map { getVariable(it) }
    fun getVariable(jmlBoundVariable: VariableDeclarator): SExpr

    fun makeBoolean(value: Boolean): SExpr

    fun getType(asPrimitive: ResolvedType): SmtType

    fun arrayLength(obj: SExpr): SExpr

    fun makeInt(i: Long): SExpr

    /** A `long` literal/value in the mode's encoding (`BV64` in BOUNDED, `Int` in UNBOUNDED). */
    fun makeLong(i: BigInteger): SExpr

    /**
     * Java numeric conversion of [value] to [target] (JLS 5.1.2 widening / 5.1.3
     * narrowing), including the IEEE-754 `float`/`double` conversions:
     *
     *  * `int`/`long` → `float`/`double` (rounds, JLS 5.1.2);
     *  * `float` → `double` (exact); `double` → `float` (rounds);
     *  * `float`/`double` → `int`/`long` (truncates toward zero, saturates and maps
     *    `NaN` to `0`, JLS 5.1.3) and then the narrower integer wrap-around.
     *
     * [explicit] marks an explicit Java cast, which is the only legal way to
     * narrow. Non-numeric targets/values pass through unchanged.
     */
    fun convert(value: SExpr, target: SmtType, explicit: Boolean = false): SExpr

    /**
     * Explicit Java cast to a primitive type (JLS 5.1.2/5.1.3). Unlike [convert]
     * it knows the *declared* target type, so an FP → `int` and FP → `long` cast
     * saturate at their own widths (relevant in UNBOUNDED mode, where both share
     * the `Int` sort).
     */
    fun cast(value: SExpr, target: com.github.javaparser.resolution.types.ResolvedPrimitiveType): SExpr

    /**
     * Translates a Java conditional expression `condition ? then : otherwise`,
     * applying Java's numeric/FP promotion to the selected branches so both fit
     * the result sort (e.g. `cond ? 1 : 2L` in BOUNDED mode is a BV64 `ite`,
     * `cond ? 1 : 0.5` is a floating-point `ite` in both modes).
     */
    fun conditional(condition: SExpr, then: SExpr, otherwise: SExpr): SExpr =
        SmtTermFactory.ite(condition, then, otherwise)

    fun makeVar(rtype: ResolvedType): SExpr
}
