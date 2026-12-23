/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.LongLiteralExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
class IntArithmeticTranslator(smtLog: SmtQuery) : BitVectorArithmeticTranslator((smtLog)) {
    private val term: SmtTermFactory = SmtTermFactory

    override fun unary(operator: UnaryExpr.Operator, accept: SExpr): SExpr =
        // `-x` in UNBOUNDED mode is `0 - x` for the mathematical integers; a
        // float/double operand keeps the FP negation (`fp.neg`).
        if (operator == UnaryExpr.Operator.MINUS && !term.isFp(accept)) {
            term.subtract(term.makeInt("0"), accept)
        } else {
            super.unary(operator, accept)
        }

    override fun makeChar(n: CharLiteralExpr): SExpr = term.makeInt("" + n.asChar().code)

    override fun makeLong(n: LongLiteralExpr): SExpr =
        // `value` keeps the `L`/`l` suffix; longLiteralValue strips it and
        // resolves the radix (see the sibling BitVectorArithmeticTranslator)
        term.makeInt(longLiteralValue(n).toString())

    override fun makeInt(n: IntegerLiteralExpr): SExpr =
        // `value` keeps radix prefixes and `_` separators; parse it into an exact
        // decimal value (also covering out-of-int-range decimal literals such as
        // 2147483648 in JML math expressions).
        term.makeInt(integerLiteralValue(n).toString())

    override fun makeInt(i: BigInteger): SExpr = term.makeInt(i.toString())

    override fun makeLong(i: BigInteger): SExpr = term.makeInt(i.toString())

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

    /** Integer → FP: the mathematical integer converts exactly (`to_fp` from `Real`). */
    override fun intToFp(value: SExpr, target: SmtType): SExpr =
        if (value.smtType === SmtType.INT) {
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
