/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.model

import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.smt.solver.AppendableTo
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Base class of SMT terms: either an [SAtom] or an [SList].
 *
 * Example:
 * ```
 * val term: SExpr = SmtTermFactory.equality(SmtTermFactory.makeInt("1"), SmtTermFactory.makeInt("1"))
 * ```
 *
 * [javaType] and [smtType] carry the Java/SMT sort metadata used by term
 * dispatch. They are mutable for legacy injectable-term compatibility (some
 * callers adjust `javaType` after construction), but mutating metadata of a
 * shared term is unsafe; use `SmtTermFactory.retype` to create a copy. Raw
 * [SAtom]/[SList] construction can bypass the type checks of [SmtTermFactory],
 * so callers outside this package should prefer the factory's typed helpers.
 *
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
abstract class SExpr(
    var javaType: ResolvedType? = null,
    var smtType: SmtType? = null
) : AppendableTo {

    /** Casts this term to an [SList], throwing [ClassCastException] when it is an atom. */
    fun asList(): SList = this as SList

    /** Returns the atom text, throwing [ClassCastException] when this term is a list. */
    fun asSymbolValue(): String = (this as SAtom).value

    override fun toString(): String {
        val sw = StringWriter()
        appendTo(PrintWriter(sw))
        return sw.toString()
    }
}
