/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.expr.FieldAccessExpr
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 * The `java.lang` numeric constant fields the VCG models, as SMT terms of the
 * current mode's sorts.
 *
 * The wrapper classes have no object model, so `Integer.MAX_VALUE` and friends
 * used to atomize as an ill-sorted field read of a reference. They are compile-time
 * constants of the language (JLS 4.12.4), so they can be replaced by their value:
 * `Integer`/`Long` by the mode's integer literal (`BV32`/`BV64` in BOUNDED, `Int` in
 * UNBOUNDED), and `Float`/`Double` by the exact IEEE-754 literal (never a decimal
 * rendering, which would round a second time).
 *
 * Everything else (boxed values, `String.valueOf`, parser/formatter methods) stays
 * unmodeled and is rejected through the normal construct gate.
 */
internal object JavaConstants {
    private val term = SmtTermFactory

    private val OWNERS =
        setOf("java.lang.Integer", "java.lang.Long", "java.lang.Float", "java.lang.Double")

    /**
     * The constant value of `Owner.FIELD` when [e] is one of the modelled
     * wrapper constants, `null` otherwise (the ordinary field-read path then
     * decides, and rejects boxed values loudly as before).
     */
    fun resolve(e: FieldAccessExpr, translator: ArithmeticTranslator): SExpr? {
        val owner = ownerOf(e) ?: return null
        val name = e.nameAsString
        return when (owner) {
            "java.lang.Integer" -> when (name) {
                "MAX_VALUE" -> translator.makeInt(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
                "MIN_VALUE" -> translator.makeInt(BigInteger.valueOf(Int.MIN_VALUE.toLong()))
                else -> null
            }

            "java.lang.Long" -> when (name) {
                "MAX_VALUE" -> translator.makeLong(BigInteger.valueOf(Long.MAX_VALUE))
                "MIN_VALUE" -> translator.makeLong(BigInteger.valueOf(Long.MIN_VALUE))
                else -> null
            }

            "java.lang.Float" -> floatConstant(name)

            "java.lang.Double" -> doubleConstant(name)

            else -> null
        }
    }

    /** The qualified owner type, preferring the symbol solver; a detached AST falls
     *  back to the syntactic (possibly fully qualified) scope name. */
    private fun ownerOf(e: FieldAccessExpr): String? {
        val resolved = try {
            (e.resolve() as? com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration)
                ?.declaringType()?.qualifiedName
        } catch (ex: Exception) {
            null
        }
        // a resolved owner outside java.lang (a user type named `Integer`) is not a
        // wrapper constant: never fall back to the syntactic name then
        if (resolved != null) return resolved.takeIf { it in OWNERS }
        return when (e.scope.toString()) {
            "Integer", "java.lang.Integer" -> "java.lang.Integer"
            "Long", "java.lang.Long" -> "java.lang.Long"
            "Float", "java.lang.Float" -> "java.lang.Float"
            "Double", "java.lang.Double" -> "java.lang.Double"
            else -> null
        }
    }

    /** `Float` constants → the exact binary32 literal. */
    private fun floatConstant(name: String): SExpr? =
        when (name) {
            "NaN" -> term.fpFromRawBits(SmtType.FP32, java.lang.Float.NaN.toRawBits().toLong())
            "POSITIVE_INFINITY" -> term.fpFromRawBits(SmtType.FP32, java.lang.Float.POSITIVE_INFINITY.toRawBits().toLong())
            "NEGATIVE_INFINITY" -> term.fpFromRawBits(SmtType.FP32, java.lang.Float.NEGATIVE_INFINITY.toRawBits().toLong())
            "MAX_VALUE" -> term.fpFromRawBits(SmtType.FP32, java.lang.Float.MAX_VALUE.toRawBits().toLong())
            "MIN_VALUE" -> term.fpFromRawBits(SmtType.FP32, java.lang.Float.MIN_VALUE.toRawBits().toLong())
            "MIN_NORMAL" -> term.fpFromRawBits(SmtType.FP32, java.lang.Float.MIN_NORMAL.toRawBits().toLong())
            else -> null
        }

    /** `Double` constants → the exact binary64 literal. */
    private fun doubleConstant(name: String): SExpr? =
        when (name) {
            "NaN" -> term.fpFromRawBits(SmtType.FP64, java.lang.Double.NaN.toRawBits())
            "POSITIVE_INFINITY" -> term.fpFromRawBits(SmtType.FP64, java.lang.Double.POSITIVE_INFINITY.toRawBits())
            "NEGATIVE_INFINITY" -> term.fpFromRawBits(SmtType.FP64, java.lang.Double.NEGATIVE_INFINITY.toRawBits())
            "MAX_VALUE" -> term.fpFromRawBits(SmtType.FP64, java.lang.Double.MAX_VALUE.toRawBits())
            "MIN_VALUE" -> term.fpFromRawBits(SmtType.FP64, java.lang.Double.MIN_VALUE.toRawBits())
            "MIN_NORMAL" -> term.fpFromRawBits(SmtType.FP64, java.lang.Double.MIN_NORMAL.toRawBits())
            else -> null
        }
}
