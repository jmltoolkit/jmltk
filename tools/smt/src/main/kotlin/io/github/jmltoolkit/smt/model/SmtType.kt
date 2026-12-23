/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.model

/**
 * Sorts of the SMT-LIB encoding, e.g. `Int`, `Bool`, bit-vectors
 * `(_ BitVec 32)` or arrays `(Array Int Int)`.
 *
 * Example:
 * ```
 * val arraySort = SmtType.Array(SmtType.getBitVec(32), SmtType.getBitVec(32))
 * assertEquals("(Array (_ BitVec 32) (_ BitVec 32))", arraySort.toString())
 * ```
 *
 * Parametric sorts compare by value (and bit-vector sorts are interned in a
 * thread-safe cache), so sort dispatch works across translator calls.
 *
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
open class SmtType private constructor(private val name: String) {
    class BitVec internal constructor(val width: Int) : SmtType("(_ BitVec $width)") {
        override fun equals(other: Any?): Boolean = other is BitVec && other.width == width

        override fun hashCode(): Int = width.hashCode()
    }

    override fun toString(): String = name

    class Array(val from: SmtType, val to: SmtType) : SmtType("(Array " + from.name + " " + to.name + ")") {
        override fun equals(other: Any?): Boolean =
            other is Array && other.from == from && other.to == to

        override fun hashCode(): Int = 31 * from.hashCode() + to.hashCode()
    }

    /** A sequence over [of] (`(Seq T)`) — the native-string content view in
     *  UNBOUNDED mode. */
    class Seq(val of: SmtType) : SmtType("(Seq " + of.name + ")") {
        override fun equals(other: Any?): Boolean = other is Seq && other.of == of

        override fun hashCode(): Int = 31 * of.hashCode() + 1
    }

    /** An uninterpreted sort declared with `declare-sort` (arity 0), whose theory
     *  is given by axioms, e.g. the VCG's JML sequences. */
    class Uninterpreted(val sortName: String) : SmtType(sortName) {
        override fun equals(other: Any?): Boolean = other is Uninterpreted && other.sortName == sortName

        override fun hashCode(): Int = sortName.hashCode() + 17
    }

    /** A JML datatype sort, monomorphic (`jml_dt_List`) or parametric
     *  (`(jml_dt_List Int)`). */
    class Datatype(val name: String, val args: List<SmtType> = emptyList()) : SmtType(if (args.isEmpty()) name else "($name ${args.joinToString(" ") { it.toString() }})") {
        override fun equals(other: Any?): Boolean =
            other is Datatype && other.name == name && other.args == args

        override fun hashCode(): Int = 31 * name.hashCode() + args.hashCode()
    }

    companion object {
        /** IEEE-754 binary32 (Java `float`): `(_ FloatingPoint <exponent bits> <significand bits>)`. */
        val FP32: SmtType = SmtType("(_ FloatingPoint 8 24)")

        /** IEEE-754 binary64 (Java `double`). */
        val FP64: SmtType = SmtType("(_ FloatingPoint 11 53)")
        val STRING: SmtType = SmtType("String")

        private val bvCache: java.util.concurrent.ConcurrentHashMap<Int, BitVec> =
            java.util.concurrent.ConcurrentHashMap(8)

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

        /** Returns the canonical bit-vector sort of [width] bits; thread-safe and
         *  cached by width. */
        fun getBitVec(width: Int): BitVec = bvCache.computeIfAbsent(width) { BitVec(it) }
    }
}
