/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.smt.model.SAtom

/**
 * The SMT model of JML/KeY sequences (`\seq`) over integers, in the style of
 * Dafny's sequence axiomatization: an uninterpreted sort `JSeq` with a length
 * `seqLen` and an element access `seqGet`, and one axiom family per constructor.
 *
 * Extensionality is carried by the predicate `seqEq`: JML `==` on sequences is
 * translated to `seqEq(s, t)`, which holds iff both have the same length and the
 * same elements, and implies SMT equality. (Z3's native `Seq` theory does not
 * derive equality from pointwise facts within a usable time.)
 *
 * Out-of-range reads are unspecified, as in KeY. `\dl_seqSwap(s, i, j)` exchanges
 * two in-range elements and is `s` otherwise. `\dl_seqPerm(s, t)` ("`t` is a
 * permutation of `s`") is axiomatized by the facts the VCG needs, each true of
 * multiset equality: it is an equivalence, a swap of two in-range elements is a
 * permutation, and permutations have equal length. It is not a definition, so
 * a permutation that does not follow from these facts cannot be proven.
 *
 * The axioms are consistent: finite integer lists, with every out-of-range read
 * returning 0, satisfy all of them (solvers cannot build that model themselves,
 * because the quantifiers range over unbounded integers). They are emitted once
 * per query, before the first use ([ensureDeclared]).
 */
class JmlSeqState {
    private var declared = false
    private var counter = 0

    /** A fresh index for naming a `\seq_def` constant, unique within the query. */
    fun nextId(): Int = counter++

    /** Emits the sort, function declarations and axioms into [query] once. */
    fun ensureDeclared(query: SmtQuery) {
        if (declared) return
        declared = true
        for (cmd in parse(PRELUDE)) query.addCommand(cmd)
    }

    companion object {
        private val term = SmtTermFactory

        val SORT: SmtType = SmtType.Uninterpreted("JSeq")

        private val PRELUDE = """
            (declare-sort JSeq 0)
            (declare-fun seqLen (JSeq) Int)
            (declare-fun seqGet (JSeq Int) Int)
            (assert (forall ((s JSeq)) (! (>= (seqLen s) 0) :pattern ((seqLen s)))))
            (declare-fun seqEq (JSeq JSeq) Bool)
            (assert (forall ((s JSeq) (t JSeq)) (! (= (seqEq s t) (and (= (seqLen s) (seqLen t))
                (forall ((k Int)) (! (=> (and (<= 0 k) (< k (seqLen s))) (= (seqGet s k) (seqGet t k)))
                    :pattern ((seqGet s k)) :pattern ((seqGet t k)))))) :pattern ((seqEq s t)))))
            (assert (forall ((s JSeq) (t JSeq)) (! (=> (seqEq s t) (= s t)) :pattern ((seqEq s t)))))
            (declare-const seqEmpty JSeq)
            (assert (= (seqLen seqEmpty) 0))
            (declare-fun seqSingleton (Int) JSeq)
            (assert (forall ((x Int)) (! (and (= (seqLen (seqSingleton x)) 1) (= (seqGet (seqSingleton x) 0) x))
                :pattern ((seqSingleton x)))))
            (declare-fun seqConcat (JSeq JSeq) JSeq)
            (assert (forall ((a JSeq) (b JSeq)) (! (= (seqLen (seqConcat a b)) (+ (seqLen a) (seqLen b)))
                :pattern ((seqConcat a b)))))
            (assert (forall ((a JSeq) (b JSeq) (k Int)) (! (= (seqGet (seqConcat a b) k)
                (ite (< k (seqLen a)) (seqGet a k) (seqGet b (- k (seqLen a)))))
                :pattern ((seqGet (seqConcat a b) k)))))
            (declare-fun seqSwap (JSeq Int Int) JSeq)
            (assert (forall ((s JSeq) (i Int) (j Int)) (! (= (seqLen (seqSwap s i j)) (seqLen s))
                :pattern ((seqSwap s i j)))))
            (assert (forall ((s JSeq) (i Int) (j Int)) (! (=> (not (and (<= 0 i) (< i (seqLen s)) (<= 0 j) (< j (seqLen s))))
                (= (seqSwap s i j) s)) :pattern ((seqSwap s i j)))))
            (assert (forall ((s JSeq) (i Int) (j Int) (k Int)) (! (=> (and (<= 0 i) (< i (seqLen s)) (<= 0 j) (< j (seqLen s)))
                (= (seqGet (seqSwap s i j) k) (ite (= k i) (seqGet s j) (ite (= k j) (seqGet s i) (seqGet s k)))))
                :pattern ((seqGet (seqSwap s i j) k)))))
            (declare-fun seqPerm (JSeq JSeq) Bool)
            (assert (forall ((a JSeq)) (! (seqPerm a a) :pattern ((seqPerm a a)))))
            (assert (forall ((a JSeq) (b JSeq)) (! (=> (seqPerm a b) (and (seqPerm b a) (= (seqLen a) (seqLen b))))
                :pattern ((seqPerm a b)))))
            (assert (forall ((a JSeq) (b JSeq) (c JSeq)) (! (=> (and (seqPerm a b) (seqPerm b c)) (seqPerm a c))
                :pattern ((seqPerm a b) (seqPerm b c)))))
            (assert (forall ((s JSeq) (i Int) (j Int)) (! (seqPerm (seqSwap s i j) s) :pattern ((seqSwap s i j)))))
        """.trimIndent()

        /** Reads the S-expressions of [text] (parentheses and whitespace-separated
         *  atoms; the prelude has no strings or comments). */
        private fun parse(text: String): List<SExpr> {
            val tokens = Regex("[()]|[^()\\s]+").findAll(text).map { it.value }.iterator()
            fun read(first: String): SExpr =
                if (first == "(") {
                    val items = ArrayList<SExpr>()
                    while (true) {
                        val t = tokens.next()
                        if (t == ")") break
                        items.add(read(t))
                    }
                    SList(null, null, items)
                } else {
                    SAtom(null, null, first)
                }
            val out = ArrayList<SExpr>()
            while (tokens.hasNext()) out.add(read(tokens.next()))
            return out
        }

        private fun app(sort: SmtType, fn: String, vararg args: SExpr): SExpr =
            SList(sort, null, listOf(term.symbol(fn)) + args.toList())

        fun empty(): SExpr = term.variable(SORT, null, "seqEmpty")

        fun length(s: SExpr): SExpr = app(SmtType.INT, "seqLen", s)

        fun get(s: SExpr, index: SExpr): SExpr = app(SmtType.INT, "seqGet", s, index)

        fun eq(s: SExpr, t: SExpr): SExpr = app(SmtType.BOOL, "seqEq", s, t)

        fun singleton(x: SExpr): SExpr = app(SORT, "seqSingleton", x)

        fun concat(a: SExpr, b: SExpr): SExpr = app(SORT, "seqConcat", a, b)

        fun swap(s: SExpr, i: SExpr, j: SExpr): SExpr = app(SORT, "seqSwap", s, i, j)

        fun perm(s: SExpr, t: SExpr): SExpr = app(SmtType.BOOL, "seqPerm", s, t)

        /** The JML functions over sequences this model translates (see [ExprTranslator]). */
        val FUNCTIONS = setOf("\\seq_singleton", "\\seq_concat", "\\dl_seqSwap", "\\dl_seqPerm")

        /** The JML constants over sequences. */
        val CONSTANTS = setOf("\\seq_empty")
    }
}
