/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.model

open class SmtType private constructor(private val name: String) {
    class BitVec internal constructor(val width: Int) : SmtType("(_ BitVec $width)")

    override fun toString(): String = name

    class Array(val from: SmtType, val to: SmtType) : SmtType("(Array " + from.name + " " + to.name + ")")

    /** A sequence over [of] (`(Seq T)`) — the native-string content view in
     *  UNBOUNDED mode. */
    class Seq(val of: SmtType) : SmtType("(Seq " + of.name + ")")

    /** An uninterpreted sort declared with `declare-sort` (arity 0), whose theory
     *  is given by axioms, e.g. the VCG's JML sequences. */
    class Uninterpreted(val sortName: String) : SmtType(sortName)

    /** A JML datatype sort, monomorphic (`jml_dt_List`) or parametric
     *  (`(jml_dt_List Int)`). */
    class Datatype(val name: String, val args: List<SmtType> = emptyList()) : SmtType(if (args.isEmpty()) name else "($name ${args.joinToString(" ") { it.toString() }})")

    companion object {
        /** IEEE-754 binary32 (Java `float`): `(_ FloatingPoint <exponent bits> <significand bits>)`. */
        val FP32: SmtType = SmtType("(_ FloatingPoint 8 24)")

        /** IEEE-754 binary64 (Java `double`). */
        val FP64: SmtType = SmtType("(_ FloatingPoint 11 53)")
        val STRING: SmtType = SmtType("String")

        private val bvCache: MutableMap<Int, BitVec> = HashMap(8)

        val COMMAND: SmtType = SmtType("_COMMAND_")
        val INT: SmtType = SmtType("Int")
        val REAL: SmtType = SmtType("Real")
        val BOOL: SmtType = SmtType("Bool")
        val BV8: SmtType = getBitVec(8)
        val BV16: SmtType = getBitVec(16)
        val BV32: SmtType = getBitVec(32)
        val BV64: SmtType = getBitVec(64)
        val SYMBOL: SmtType = SmtType("_SYMBOL_")
        val TYPE: SmtType = SmtType("_TYPE_")

        val JAVA_OBJECT: SmtType = SmtType("_TYPE_")

        fun getBitVec(width: Int): BitVec = bvCache.computeIfAbsent(width) { width: Int -> BitVec(width) }
    }
}
